package com.soundfield.tester.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.soundfield.tester.audio.AudioCaptureEngine
import com.soundfield.tester.audio.SignalGeneratorEngine
import com.soundfield.tester.dsp.FftProcessor
import com.soundfield.tester.dsp.Rt60Analyzer
import com.soundfield.tester.dsp.SpatialFieldProcessor
import com.soundfield.tester.model.AudioSourceOption
import com.soundfield.tester.model.FrequencyWeighting
import com.soundfield.tester.model.HazePersistence
import com.soundfield.tester.model.RoomModePeak
import com.soundfield.tester.model.RtaViewStyle
import com.soundfield.tester.model.Rt60MeasurementResult
import com.soundfield.tester.model.Rt60Phase
import com.soundfield.tester.model.SignalType
import com.soundfield.tester.model.SmoothingSpeed
import com.soundfield.tester.model.SpatialFieldSnapshot
import com.soundfield.tester.model.TestMode
import com.soundfield.tester.model.TimeWeighting
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow

data class SoundFieldUiState(
    val selectedMode: TestMode = TestMode.SOUND_FIELD,
    val hasRecordPermission: Boolean = false,
    val isCapturing: Boolean = false,
    val isDisplayFrozen: Boolean = false,
    val statusMessage: String? = null,

    // Audio hardware & calibration settings
    val preferredAudioSource: AudioSourceOption = AudioSourceOption.UNPROCESSED,
    val activeAudioSource: AudioSourceOption = AudioSourceOption.UNPROCESSED,
    val preferStereoCapture: Boolean = true,
    val activeChannelCount: Int = 1,
    val supportsUnprocessedHardware: Boolean = false,
    val activeSampleRate: Int = 48000,
    val fftSize: Int = 4096,
    val calibrationOffsetDb: Float = 94.0f,

    // Spatial Sound Field (Halo Vision style) state
    val hazePersistence: HazePersistence = HazePersistence.MEDIUM,
    val spatialField: SpatialFieldSnapshot = SpatialFieldSnapshot(),

    // SPL Meter state
    val frequencyWeighting: FrequencyWeighting = FrequencyWeighting.A,
    val timeWeighting: TimeWeighting = TimeWeighting.FAST,
    val currentSplDb: Float = 0f,
    val currentDbfs: Float = -90f,
    val splMinDb: Float = 0f,
    val splMaxDb: Float = 0f,
    val splLeqDb: Float = 0f,
    val splHistory: List<Float> = emptyList(),

    // RTA Spectrum state
    val rtaViewStyle: RtaViewStyle = RtaViewStyle.THIRD_OCTAVE,
    val smoothingSpeed: SmoothingSpeed = SmoothingSpeed.MEDIUM,
    val showPeakHold: Boolean = true,
    val thirdOctaveSpl: List<Float> = List(FftProcessor.THIRD_OCTAVE_CENTERS.size) { 0f },
    val thirdOctavePeakSpl: List<Float> = List(FftProcessor.THIRD_OCTAVE_CENTERS.size) { 0f },
    val logSpectrumSpl: List<Float> = List(FftProcessor.LOG_SPECTRUM_POINTS) { 0f },
    val logSpectrumPeakSpl: List<Float> = List(FftProcessor.LOG_SPECTRUM_POINTS) { 0f },
    val waterfallRows: List<FloatArray> = emptyList(),
    val peakFrequencyHz: Float = 0f,
    val peakLevelSpl: Float = 0f,
    val roomModePeaks: List<RoomModePeak> = emptyList(),

    // RT60 state
    val rt60Phase: Rt60Phase = Rt60Phase.IDLE,
    val rt60TriggerMarginDb: Float = 18f,
    val rt60AmbientDbfs: Float = -65f,
    val rt60LiveLevelDbfs: Float = -80f,
    val rt60CaptureProgress: Float = 0f,
    val rt60Result: Rt60MeasurementResult? = null,

    // Signal Generator state
    val isSignalPlaying: Boolean = false,
    val signalType: SignalType = SignalType.PINK_NOISE,
    val sineFrequencyHz: Float = 1000f,
    val sweepDurationSec: Float = 10f,
    val signalGainDbfs: Float = -18f,
    val currentSweepFreqHz: Float = 20f,
    val sweepProgress: Float = 0f
)

class SoundFieldViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("soundfield_prefs", Context.MODE_PRIVATE)
    private val captureEngine = AudioCaptureEngine(viewModelScope)
    private val signalEngine = SignalGeneratorEngine(viewModelScope)

    private val _uiState = MutableStateFlow(loadInitialState(application))
    val uiState: StateFlow<SoundFieldUiState> = _uiState.asStateFlow()

    // DSP working state (mutated on audio/DSP thread under dspLock)
    private val dspLock = Any()
    private var fftProcessor = FftProcessor(fftSize = _uiState.value.fftSize, sampleRate = 48000)
    private val spatialProcessor = SpatialFieldProcessor()
    private var ringBuffer = FloatArray(_uiState.value.fftSize)
    private var ringWritePos = 0
    private var samplesFilled = 0
    private var orderedFftInput = FloatArray(_uiState.value.fftSize)

    // Smoothed spectrum buffers (in dBFS)
    private var smoothThirdOctave = FloatArray(FftProcessor.THIRD_OCTAVE_CENTERS.size) { -100f }
    private var peakThirdOctave = FloatArray(FftProcessor.THIRD_OCTAVE_CENTERS.size) { -100f }
    private var smoothLogSpectrum = FloatArray(FftProcessor.LOG_SPECTRUM_POINTS) { -100f }
    private var peakLogSpectrum = FloatArray(FftProcessor.LOG_SPECTRUM_POINTS) { -100f }
    private val waterfallDeque = ArrayDeque<FloatArray>(WATERFALL_MAX_ROWS)

    // SPL accumulator state (linear power domain)
    private var smoothedPower = 1e-9
    private var leqPowerSum = 0.0
    private var leqCount = 0L
    private var splMin = Float.POSITIVE_INFINITY
    private var splMax = Float.NEGATIVE_INFINITY
    private val splHistoryDeque = ArrayDeque<Float>(SPL_HISTORY_POINTS)
    private var lastHistoryEmitMs = 0L
    private var lastUiEmitMs = 0L

    // RT60 impulse recorder state
    @Volatile
    private var rt60PhaseInternal = Rt60Phase.IDLE
    private var rt60CalibPowers = mutableListOf<Double>()
    private var rt60AmbientDbfsInternal = -65f
    private var rt60PreTriggerBuf = FloatArray(4096)
    private var rt60PreTriggerPos = 0
    private var rt60CapturedSamples = FloatArray(0)
    private var rt60CapturedCount = 0

    private fun loadInitialState(app: Application): SoundFieldUiState {
        val savedSourceName = prefs.getString(KEY_AUDIO_SOURCE, AudioSourceOption.UNPROCESSED.name)
        val savedSource = AudioSourceOption.entries.firstOrNull { it.name == savedSourceName }
            ?: AudioSourceOption.UNPROCESSED
        val savedFft = prefs.getInt(KEY_FFT_SIZE, 4096).takeIf { it in listOf(2048, 4096, 8192) } ?: 4096
        val savedCalib = prefs.getFloat(KEY_CALIB_OFFSET, 94.0f).coerceIn(60f, 120f)
        val savedStereo = prefs.getBoolean(KEY_PREFER_STEREO, true)
        val supportsUnprocessed = captureEngine.isUnprocessedSupported(app)

        return SoundFieldUiState(
            preferredAudioSource = savedSource,
            activeAudioSource = savedSource,
            preferStereoCapture = savedStereo,
            supportsUnprocessedHardware = supportsUnprocessed,
            fftSize = savedFft,
            calibrationOffsetDb = savedCalib
        )
    }

    fun onPermissionResult(granted: Boolean) {
        _uiState.update { it.copy(hasRecordPermission = granted) }
        if (granted) {
            startCapture()
        } else {
            stopCapture()
            _uiState.update {
                it.copy(statusMessage = "需要麥克風錄音權限才能進行音場量測。")
            }
        }
    }

    fun selectMode(mode: TestMode) {
        _uiState.update { it.copy(selectedMode = mode) }
    }

    fun toggleFreeze() {
        _uiState.update { it.copy(isDisplayFrozen = !it.isDisplayFrozen) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    // --- Audio Capture Lifecycle ---

    fun startCapture() {
        if (!_uiState.value.hasRecordPermission) return
        val preferred = _uiState.value.preferredAudioSource
        val preferStereo = _uiState.value.preferStereoCapture
        captureEngine.start(
            preferredSource = preferred,
            preferStereo = preferStereo,
            onStarted = { activeSource, sampleRate, channelCount, fallbackMsg ->
                synchronized(dspLock) {
                    reinitDspBuffersLocked(_uiState.value.fftSize, sampleRate)
                }
                _uiState.update {
                    it.copy(
                        isCapturing = true,
                        activeAudioSource = activeSource,
                        activeSampleRate = sampleRate,
                        activeChannelCount = channelCount,
                        statusMessage = fallbackMsg
                    )
                }
            },
            onSamples = { monoMix, left, right, frameCount, sampleRate, isStereo ->
                processIncomingAudio(monoMix, left, right, frameCount, sampleRate, isStereo)
            },
            onError = { err ->
                _uiState.update {
                    it.copy(isCapturing = false, statusMessage = err)
                }
            }
        )
    }

    fun stopCapture() {
        captureEngine.stop()
        _uiState.update { it.copy(isCapturing = false) }
    }

    // --- Spatial Sound Field Options ---

    fun selectHazePersistence(persistence: HazePersistence) {
        _uiState.update { it.copy(hazePersistence = persistence) }
    }

    fun resetSpatialHaze() {
        synchronized(dspLock) {
            spatialProcessor.reset()
        }
        _uiState.update { it.copy(spatialField = SpatialFieldSnapshot()) }
    }

    fun togglePreferStereo() {
        val next = !_uiState.value.preferStereoCapture
        prefs.edit().putBoolean(KEY_PREFER_STEREO, next).apply()
        _uiState.update { it.copy(preferStereoCapture = next) }
        if (_uiState.value.hasRecordPermission) {
            startCapture()
        }
    }

    // --- SPL Meter Options ---

    fun selectFrequencyWeighting(weighting: FrequencyWeighting) {
        _uiState.update { it.copy(frequencyWeighting = weighting) }
        resetSplStats()
    }

    fun selectTimeWeighting(timeWeighting: TimeWeighting) {
        _uiState.update { it.copy(timeWeighting = timeWeighting) }
    }

    fun resetSplStats() {
        synchronized(dspLock) {
            leqPowerSum = 0.0
            leqCount = 0L
            splMin = Float.POSITIVE_INFINITY
            splMax = Float.NEGATIVE_INFINITY
            splHistoryDeque.clear()
        }
        _uiState.update {
            it.copy(
                splMinDb = 0f,
                splMaxDb = 0f,
                splLeqDb = 0f,
                splHistory = emptyList()
            )
        }
    }

    // --- RTA Options ---

    fun selectRtaViewStyle(style: RtaViewStyle) {
        _uiState.update { it.copy(rtaViewStyle = style) }
    }

    fun selectSmoothingSpeed(speed: SmoothingSpeed) {
        _uiState.update { it.copy(smoothingSpeed = speed) }
    }

    fun togglePeakHold() {
        _uiState.update { it.copy(showPeakHold = !it.showPeakHold) }
    }

    fun resetRtaPeakHold() {
        synchronized(dspLock) {
            peakThirdOctave.fill(-100f)
            peakLogSpectrum.fill(-100f)
        }
        _uiState.update {
            it.copy(
                thirdOctavePeakSpl = List(FftProcessor.THIRD_OCTAVE_CENTERS.size) { 0f },
                logSpectrumPeakSpl = List(FftProcessor.LOG_SPECTRUM_POINTS) { 0f }
            )
        }
    }

    // --- RT60 Controls ---

    fun setRt60TriggerMargin(marginDb: Float) {
        _uiState.update { it.copy(rt60TriggerMarginDb = marginDb.coerceIn(10f, 32f)) }
    }

    fun armRt60Measurement() {
        if (!_uiState.value.isCapturing) {
            startCapture()
        }
        if (signalEngine.isPlaying) {
            stopSignalGenerator()
        }
        synchronized(dspLock) {
            rt60CalibPowers.clear()
            rt60PreTriggerBuf.fill(0f)
            rt60PreTriggerPos = 0
            rt60CapturedCount = 0
            rt60PhaseInternal = Rt60Phase.CALIBRATING_NOISE
        }
        _uiState.update {
            it.copy(
                rt60Phase = Rt60Phase.CALIBRATING_NOISE,
                rt60CaptureProgress = 0f
            )
        }
    }

    fun cancelRt60Measurement() {
        synchronized(dspLock) {
            rt60PhaseInternal = Rt60Phase.IDLE
        }
        _uiState.update {
            it.copy(
                rt60Phase = Rt60Phase.IDLE,
                rt60CaptureProgress = 0f
            )
        }
    }

    // --- Signal Generator Controls ---

    fun selectSignalType(type: SignalType) {
        signalEngine.signalType = type
        _uiState.update { it.copy(signalType = type) }
    }

    fun setSineFrequency(freqHz: Float) {
        val clamped = freqHz.coerceIn(20f, 20000f)
        signalEngine.sineFrequencyHz = clamped
        _uiState.update { it.copy(sineFrequencyHz = clamped) }
    }

    fun setSweepDuration(seconds: Float) {
        val clamped = seconds.coerceIn(3f, 30f)
        signalEngine.sweepDurationSec = clamped
        _uiState.update { it.copy(sweepDurationSec = clamped) }
    }

    fun setSignalGain(gainDbfs: Float) {
        val clamped = gainDbfs.coerceIn(-45f, -3f)
        signalEngine.gainDbfs = clamped
        _uiState.update { it.copy(signalGainDbfs = clamped) }
    }

    fun toggleSignalGenerator() {
        if (signalEngine.isPlaying) {
            stopSignalGenerator()
        } else {
            startSignalGenerator()
        }
    }

    private fun startSignalGenerator() {
        val state = _uiState.value
        signalEngine.signalType = state.signalType
        signalEngine.sineFrequencyHz = state.sineFrequencyHz
        signalEngine.sweepDurationSec = state.sweepDurationSec
        signalEngine.gainDbfs = state.signalGainDbfs

        signalEngine.start(
            onSweepProgress = { freq, prog ->
                _uiState.update {
                    it.copy(currentSweepFreqHz = freq, sweepProgress = prog)
                }
            },
            onError = { err ->
                _uiState.update {
                    it.copy(isSignalPlaying = false, statusMessage = err)
                }
            }
        )
        _uiState.update { it.copy(isSignalPlaying = signalEngine.isPlaying) }
    }

    fun stopSignalGenerator() {
        signalEngine.stop()
        _uiState.update { it.copy(isSignalPlaying = false) }
    }

    // --- Hardware & Calibration Settings ---

    fun selectAudioSource(source: AudioSourceOption) {
        prefs.edit().putString(KEY_AUDIO_SOURCE, source.name).apply()
        _uiState.update { it.copy(preferredAudioSource = source) }
        if (_uiState.value.hasRecordPermission) {
            startCapture()
        }
    }

    fun selectFftSize(newSize: Int) {
        if (newSize !in listOf(2048, 4096, 8192)) return
        prefs.edit().putInt(KEY_FFT_SIZE, newSize).apply()
        synchronized(dspLock) {
            reinitDspBuffersLocked(newSize, _uiState.value.activeSampleRate)
        }
        _uiState.update { it.copy(fftSize = newSize) }
    }

    fun setCalibrationOffset(offsetDb: Float) {
        val clamped = offsetDb.coerceIn(60f, 120f)
        prefs.edit().putFloat(KEY_CALIB_OFFSET, clamped).apply()
        _uiState.update { it.copy(calibrationOffsetDb = clamped) }
        resetSplStats()
    }

    // --- Real-Time Audio Processing Pipeline ---

    private fun reinitDspBuffersLocked(fftSize: Int, sampleRate: Int) {
        fftProcessor = FftProcessor(fftSize, sampleRate)
        spatialProcessor.reset()
        ringBuffer = FloatArray(fftSize)
        orderedFftInput = FloatArray(fftSize)
        ringWritePos = 0
        samplesFilled = 0
        smoothThirdOctave.fill(-100f)
        peakThirdOctave.fill(-100f)
        smoothLogSpectrum.fill(-100f)
        peakLogSpectrum.fill(-100f)
        waterfallDeque.clear()
        rt60PreTriggerBuf = FloatArray((sampleRate * 0.08f).toInt().coerceAtLeast(2048))
        rt60PreTriggerPos = 0
    }

    private fun processIncomingAudio(
        monoMix: FloatArray,
        left: FloatArray,
        right: FloatArray,
        count: Int,
        sampleRate: Int,
        isStereo: Boolean
    ) {
        // 1. Feed RT60 state machine first (never frozen while armed/capturing)
        handleRt60Chunk(monoMix, count, sampleRate)

        val currentState = _uiState.value
        if (currentState.isDisplayFrozen) return

        val nowMs = System.currentTimeMillis()
        var frameReady = false

        synchronized(dspLock) {
            val n = ringBuffer.size
            for (i in 0 until count) {
                ringBuffer[ringWritePos] = monoMix[i]
                ringWritePos = (ringWritePos + 1) % n
            }
            samplesFilled = (samplesFilled + count).coerceAtMost(n)
            if (samplesFilled >= n) {
                val tailLen = n - ringWritePos
                System.arraycopy(ringBuffer, ringWritePos, orderedFftInput, 0, tailLen)
                System.arraycopy(ringBuffer, 0, orderedFftInput, tailLen, ringWritePos)
                frameReady = true
            }
        }

        if (!frameReady) return

        val analysis = synchronized(dspLock) {
            fftProcessor.analyze(orderedFftInput)
        }

        val calib = currentState.calibrationOffsetDb
        val rawDbfs = when (currentState.frequencyWeighting) {
            FrequencyWeighting.A -> analysis.dbfsA
            FrequencyWeighting.C -> analysis.dbfsC
            FrequencyWeighting.Z -> analysis.dbfsZ
        }

        val instPower = 10.0.pow(rawDbfs / 10.0)
        val hopSeconds = count.toDouble() / sampleRate.toDouble()
        val tau = currentState.timeWeighting.tauSeconds
        val timeAlpha = 1.0 - exp(-hopSeconds / tau)

        var splValue = 0f
        var minVal = 0f
        var maxVal = 0f
        var leqVal = 0f
        var historySnapshot: List<Float> = emptyList()
        var thirdOctaveOut: List<Float> = emptyList()
        var thirdOctavePeakOut: List<Float> = emptyList()
        var logSpecOut: List<Float> = emptyList()
        var logSpecPeakOut: List<Float> = emptyList()
        var waterfallSnapshot: List<FloatArray> = emptyList()
        var spatialSnapshot = currentState.spatialField

        val shouldEmitUi: Boolean

        synchronized(dspLock) {
            smoothedPower = (1.0 - timeAlpha) * smoothedPower + timeAlpha * instPower
            val smoothedDbfs = (10.0 * log10(smoothedPower.coerceAtLeast(1e-12))).toFloat()
            splValue = (smoothedDbfs + calib).coerceIn(0f, 140f)

            leqPowerSum += instPower
            leqCount++
            val leqDbfs = (10.0 * log10((leqPowerSum / leqCount).coerceAtLeast(1e-12))).toFloat()
            leqVal = (leqDbfs + calib).coerceIn(0f, 140f)

            if (splValue < splMin) splMin = splValue
            if (splValue > splMax) splMax = splValue
            minVal = if (splMin.isFinite()) splMin else splValue
            maxVal = if (splMax.isFinite()) splMax else splValue

            if (nowMs - lastHistoryEmitMs >= 250L) {
                lastHistoryEmitMs = nowMs
                if (splHistoryDeque.size >= SPL_HISTORY_POINTS) {
                    splHistoryDeque.removeFirst()
                }
                splHistoryDeque.addLast(splValue)
            }

            // RTA smoothing & peak hold
            val specAlpha = currentState.smoothingSpeed.alpha
            for (i in smoothThirdOctave.indices) {
                val target = analysis.thirdOctaveDb[i]
                smoothThirdOctave[i] = smoothThirdOctave[i] + specAlpha * (target - smoothThirdOctave[i])
                if (smoothThirdOctave[i] > peakThirdOctave[i]) {
                    peakThirdOctave[i] = smoothThirdOctave[i]
                }
            }
            for (i in smoothLogSpectrum.indices) {
                val target = analysis.logSpectrumDb[i]
                smoothLogSpectrum[i] = smoothLogSpectrum[i] + specAlpha * (target - smoothLogSpectrum[i])
                if (smoothLogSpectrum[i] > peakLogSpectrum[i]) {
                    peakLogSpectrum[i] = smoothLogSpectrum[i]
                }
            }

            // Spatial Sound Field (Halo Vision) update on every chunk for fluid animation
            spatialSnapshot = spatialProcessor.process(
                left = left,
                right = right,
                frameCount = count,
                isStereoHardware = isStereo,
                thirdOctaveDbfs = smoothThirdOctave,
                calibrationOffsetDb = calib,
                persistenceDecay = currentState.hazePersistence.decay
            )

            shouldEmitUi = (nowMs - lastUiEmitMs) >= 36L // ~27 fps smooth UI updates
            if (shouldEmitUi) {
                lastUiEmitMs = nowMs

                val row = FloatArray(smoothLogSpectrum.size) { idx ->
                    (smoothLogSpectrum[idx] + calib).coerceIn(0f, 130f)
                }
                if (waterfallDeque.size >= WATERFALL_MAX_ROWS) {
                    waterfallDeque.removeLast()
                }
                waterfallDeque.addFirst(row)

                historySnapshot = splHistoryDeque.toList()
                thirdOctaveOut = smoothThirdOctave.map { (it + calib).coerceIn(0f, 130f) }
                thirdOctavePeakOut = peakThirdOctave.map { (it + calib).coerceIn(0f, 130f) }
                logSpecOut = smoothLogSpectrum.map { (it + calib).coerceIn(0f, 130f) }
                logSpecPeakOut = peakLogSpectrum.map { (it + calib).coerceIn(0f, 130f) }
                waterfallSnapshot = waterfallDeque.toList()
            }
        }

        if (shouldEmitUi) {
            val modePeaksSpl = analysis.roomModePeaks.map {
                RoomModePeak(it.frequencyHz, (it.levelDb + calib).coerceIn(0f, 130f))
            }
            _uiState.update { state ->
                state.copy(
                    spatialField = spatialSnapshot,
                    currentSplDb = splValue,
                    currentDbfs = rawDbfs,
                    splMinDb = minVal,
                    splMaxDb = maxVal,
                    splLeqDb = leqVal,
                    splHistory = historySnapshot,
                    thirdOctaveSpl = thirdOctaveOut,
                    thirdOctavePeakSpl = thirdOctavePeakOut,
                    logSpectrumSpl = logSpecOut,
                    logSpectrumPeakSpl = logSpecPeakOut,
                    waterfallRows = waterfallSnapshot,
                    peakFrequencyHz = analysis.peakFrequencyHz,
                    peakLevelSpl = (analysis.peakLevelDb + calib).coerceIn(0f, 130f),
                    roomModePeaks = modePeaksSpl
                )
            }
        }
    }

    private fun handleRt60Chunk(samples: FloatArray, count: Int, sampleRate: Int) {
        val phase = rt60PhaseInternal
        if (phase == Rt60Phase.IDLE || phase == Rt60Phase.ANALYZED) return

        var sumSq = 0.0
        var peakAbs = 0f
        for (i in 0 until count) {
            val v = samples[i]
            sumSq += (v * v).toDouble()
            val a = kotlin.math.abs(v)
            if (a > peakAbs) peakAbs = a
        }
        val chunkPower = (sumSq / count.coerceAtLeast(1)).coerceAtLeast(1e-12)
        val chunkRmsDbfs = (10.0 * log10(chunkPower)).toFloat()
        val chunkPeakDbfs = if (peakAbs > 1e-6f) (20.0 * log10(peakAbs.toDouble())).toFloat() else -120f

        var captureCompletedBuffer: FloatArray? = null
        var progressUpdate: Float? = null
        var newPhaseUpdate: Rt60Phase? = null
        var ambientUpdate: Float? = null

        synchronized(dspLock) {
            when (rt60PhaseInternal) {
                Rt60Phase.CALIBRATING_NOISE -> {
                    rt60CalibPowers.add(chunkPower)
                    val neededChunks = (sampleRate / count.coerceAtLeast(1)).coerceAtLeast(20)
                    progressUpdate = (rt60CalibPowers.size.toFloat() / neededChunks).coerceIn(0f, 1f)
                    if (rt60CalibPowers.size >= neededChunks) {
                        val sorted = rt60CalibPowers.sorted()
                        val medianPower = sorted[sorted.size / 2].coerceAtLeast(1e-12)
                        rt60AmbientDbfsInternal = (10.0 * log10(medianPower)).toFloat()
                        ambientUpdate = rt60AmbientDbfsInternal
                        rt60PhaseInternal = Rt60Phase.ARMED
                        newPhaseUpdate = Rt60Phase.ARMED
                    }
                }

                Rt60Phase.ARMED -> {
                    val preLen = rt60PreTriggerBuf.size
                    for (i in 0 until count) {
                        rt60PreTriggerBuf[rt60PreTriggerPos] = samples[i]
                        rt60PreTriggerPos = (rt60PreTriggerPos + 1) % preLen
                    }

                    val margin = _uiState.value.rt60TriggerMarginDb
                    val triggerLevel = (rt60AmbientDbfsInternal + margin).coerceAtLeast(-42f)
                    if (chunkRmsDbfs >= triggerLevel || chunkPeakDbfs >= (triggerLevel + 6f)) {
                        val totalSamples = (sampleRate * 2.4f).toInt() + preLen
                        rt60CapturedSamples = FloatArray(totalSamples)
                        val tailLen = preLen - rt60PreTriggerPos
                        System.arraycopy(rt60PreTriggerBuf, rt60PreTriggerPos, rt60CapturedSamples, 0, tailLen)
                        System.arraycopy(rt60PreTriggerBuf, 0, rt60CapturedSamples, tailLen, rt60PreTriggerPos)
                        rt60CapturedCount = preLen

                        rt60PhaseInternal = Rt60Phase.CAPTURING
                        newPhaseUpdate = Rt60Phase.CAPTURING
                        progressUpdate = 0f
                    }
                }

                Rt60Phase.CAPTURING -> {
                    val remaining = rt60CapturedSamples.size - rt60CapturedCount
                    val toCopy = minOf(count, remaining)
                    if (toCopy > 0) {
                        System.arraycopy(samples, 0, rt60CapturedSamples, rt60CapturedCount, toCopy)
                        rt60CapturedCount += toCopy
                    }
                    progressUpdate = (rt60CapturedCount.toFloat() / rt60CapturedSamples.size).coerceIn(0f, 1f)
                    if (rt60CapturedCount >= rt60CapturedSamples.size) {
                        captureCompletedBuffer = rt60CapturedSamples
                        rt60PhaseInternal = Rt60Phase.ANALYZED
                    }
                }

                else -> Unit
            }
        }

        _uiState.update { state ->
            state.copy(
                rt60LiveLevelDbfs = chunkRmsDbfs,
                rt60AmbientDbfs = ambientUpdate ?: state.rt60AmbientDbfs,
                rt60Phase = newPhaseUpdate ?: state.rt60Phase,
                rt60CaptureProgress = progressUpdate ?: state.rt60CaptureProgress
            )
        }

        val captured = captureCompletedBuffer
        if (captured != null) {
            val ambientSnapshot = rt60AmbientDbfsInternal
            viewModelScope.launch(Dispatchers.Default) {
                val result = Rt60Analyzer.analyzeImpulse(captured, sampleRate, ambientSnapshot)
                _uiState.update {
                    it.copy(
                        rt60Phase = Rt60Phase.ANALYZED,
                        rt60Result = result,
                        rt60CaptureProgress = 1f
                    )
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        captureEngine.stop()
        signalEngine.stop()
    }

    companion object {
        private const val WATERFALL_MAX_ROWS = 48
        private const val SPL_HISTORY_POINTS = 120
        private const val KEY_AUDIO_SOURCE = "audio_source"
        private const val KEY_FFT_SIZE = "fft_size"
        private const val KEY_CALIB_OFFSET = "calib_offset"
        private const val KEY_PREFER_STEREO = "prefer_stereo"
    }
}
