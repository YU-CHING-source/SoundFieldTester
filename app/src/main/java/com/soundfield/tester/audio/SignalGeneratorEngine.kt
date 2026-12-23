package com.soundfield.tester.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.soundfield.tester.model.SignalType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Real-time acoustic test signal generator backed by Android's AudioTrack.
 * Generates Pink Noise (Paul Kellet -3 dB/oct filter), White Noise,
 * phase-continuous Sine Wave, and Logarithmic Frequency Sweep (20 Hz -> 20 kHz).
 */
class SignalGeneratorEngine(
    private val scope: CoroutineScope
) {
    private var playJob: Job? = null
    private var audioTrack: AudioTrack? = null

    @Volatile
    var isPlaying: Boolean = false
        private set

    @Volatile
    var signalType: SignalType = SignalType.PINK_NOISE

    @Volatile
    var sineFrequencyHz: Float = 1000f

    @Volatile
    var sweepDurationSec: Float = 10f

    @Volatile
    var gainDbfs: Float = -18f

    @Volatile
    var currentSweepFreqHz: Float = 20f
        private set

    fun start(
        onSweepProgress: (freqHz: Float, progress: Float) -> Unit = { _, _ -> },
        onError: (String) -> Unit = {}
    ) {
        if (isPlaying) return

        val sampleRate = 48000
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val bufferBytes = maxOf(minBuf * 2, 4096 * 2)

        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(bufferBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (e: Exception) {
            onError("無法初始化音訊輸出：${e.localizedMessage ?: "未知錯誤"}")
            return
        }

        if (track.state != AudioTrack.STATE_INITIALIZED) {
            track.release()
            onError("無法啟動測試訊號播放器。")
            return
        }

        audioTrack = track
        isPlaying = true

        playJob = scope.launch(Dispatchers.IO) {
            val chunkSize = 1024
            val outBuf = ShortArray(chunkSize)
            val rng = Random(System.nanoTime())

            // Paul Kellet pink noise state variables
            var b0 = 0.0
            var b1 = 0.0
            var b2 = 0.0
            var b3 = 0.0
            var b4 = 0.0
            var b5 = 0.0
            var b6 = 0.0

            // Phase accumulator for sine & sweep
            var phase = 0.0
            var smoothedGain = 0.0
            var sweepSampleIdx = 0L

            val fStart = 20.0
            val fEnd = 20000.0
            val lnRatio = ln(fEnd / fStart)

            try {
                track.play()
                while (isActive && isPlaying) {
                    val targetGain = 10.0.pow(gainDbfs.coerceIn(-60f, -1f) / 20.0)
                    val mode = signalType
                    val targetSineFreq = sineFrequencyHz.coerceIn(20f, 20000f).toDouble()
                    val sweepTotalSamples = (sweepDurationSec.coerceIn(3f, 30f) * sampleRate).toLong()

                    for (i in 0 until chunkSize) {
                        // Click-free gain smoothing
                        smoothedGain += (targetGain - smoothedGain) * 0.004

                        val rawSample: Double = when (mode) {
                            SignalType.WHITE_NOISE -> {
                                (rng.nextDouble() * 2.0 - 1.0) * 0.75
                            }
                            SignalType.PINK_NOISE -> {
                                val white = rng.nextDouble() * 2.0 - 1.0
                                b0 = 0.99886 * b0 + white * 0.0555179
                                b1 = 0.99332 * b1 + white * 0.0750759
                                b2 = 0.96900 * b2 + white * 0.1538520
                                b3 = 0.86650 * b3 + white * 0.3104856
                                b4 = 0.55000 * b4 + white * 0.5329522
                                b5 = -0.7616 * b5 - white * 0.0168980
                                val pink = b0 + b1 + b2 + b3 + b4 + b5 + b6 + white * 0.5362
                                b6 = white * 0.115926
                                (pink * 0.11).coerceIn(-1.0, 1.0)
                            }
                            SignalType.SINE_WAVE -> {
                                val s = sin(phase)
                                phase += 2.0 * PI * targetSineFreq / sampleRate
                                if (phase >= 2.0 * PI) phase -= 2.0 * PI
                                s
                            }
                            SignalType.LOG_SWEEP -> {
                                val progress = (sweepSampleIdx % sweepTotalSamples).toDouble() / sweepTotalSamples
                                val instFreq = fStart * exp(lnRatio * progress)
                                currentSweepFreqHz = instFreq.toFloat()
                                val s = sin(phase)
                                phase += 2.0 * PI * instFreq / sampleRate
                                if (phase >= 2.0 * PI) phase -= 2.0 * PI
                                sweepSampleIdx++
                                s
                            }
                        }

                        val scaled = (rawSample * smoothedGain * 32767.0).toInt().coerceIn(-32767, 32767)
                        outBuf[i] = scaled.toShort()
                    }

                    if (mode == SignalType.LOG_SWEEP) {
                        val prog = ((sweepSampleIdx % sweepTotalSamples).toFloat() / sweepTotalSamples)
                        onSweepProgress(currentSweepFreqHz, prog)
                    }

                    track.write(outBuf, 0, chunkSize)
                }
            } catch (e: Exception) {
                if (isPlaying) {
                    onError("測試訊號播放中斷：${e.localizedMessage ?: "未知錯誤"}")
                }
            } finally {
                try {
                    track.pause()
                    track.flush()
                    track.stop()
                } catch (_: Exception) {
                }
                try {
                    track.release()
                } catch (_: Exception) {
                }
                if (audioTrack === track) {
                    audioTrack = null
                }
                isPlaying = false
            }
        }
    }

    fun stop() {
        isPlaying = false
        playJob?.cancel()
        playJob = null
        val t = audioTrack
        audioTrack = null
        if (t != null) {
            try {
                t.pause()
                t.flush()
                t.stop()
            } catch (_: Exception) {
            }
            try {
                t.release()
            } catch (_: Exception) {
            }
        }
    }
}
