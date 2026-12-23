package com.soundfield.tester.dsp

import com.soundfield.tester.model.AcousticAnalysisFrame
import com.soundfield.tester.model.RoomModePeak
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin real-time acoustic DSP processor:
 * - Radix-2 Cooley-Tukey FFT with Hann windowing and Parseval power normalization
 * - IEC 61672-1 A / C / Z frequency weighting in frequency domain
 * - ISO 31-band 1/3-octave RTA (20 Hz to 20 kHz)
 * - 128-point log-spaced spectrum curve (20 Hz to 20 kHz) for FFT curve & Waterfall display
 * - Low-frequency room-mode peak finder (35 Hz to 300 Hz)
 */
class FftProcessor(
    val fftSize: Int,
    val sampleRate: Int
) {
    init {
        require(fftSize > 0 && (fftSize and (fftSize - 1)) == 0) {
            "FFT size must be a power of 2, got $fftSize"
        }
    }

    private val halfSize = fftSize / 2
    private val real = DoubleArray(fftSize)
    private val imag = DoubleArray(fftSize)
    private val window = DoubleArray(fftSize)
    private val bitReverse = IntArray(fftSize)
    private val powerSpectrum = DoubleArray(halfSize + 1)

    // Precomputed linear power weighting factors per FFT bin
    private val weightA = DoubleArray(halfSize + 1)
    private val weightC = DoubleArray(halfSize + 1)

    // Precomputed Parseval normalization denominator: N * sum(w[n]^2)
    private val parsevalDenom: Double

    // Precomputed log-spaced bin indices for 128-point display spectrum
    private val logFreqTargets = DoubleArray(LOG_SPECTRUM_POINTS)

    init {
        // Hann window & energy sum S2
        var s2 = 0.0
        for (n in 0 until fftSize) {
            val w = 0.5 * (1.0 - cos(2.0 * PI * n / (fftSize - 1)))
            window[n] = w
            s2 += w * w
        }
        parsevalDenom = fftSize.toDouble() * s2

        // Bit-reversal lookup table
        val bits = Integer.numberOfTrailingZeros(fftSize)
        for (i in 0 until fftSize) {
            bitReverse[i] = Integer.reverse(i) ushr (32 - bits)
        }

        // Precompute IEC 61672-1 A & C power weights per bin
        val freqPerBin = sampleRate.toDouble() / fftSize.toDouble()
        for (k in 1..halfSize) {
            val f = k * freqPerBin
            val dbA = aWeightingDb(f)
            val dbC = cWeightingDb(f)
            weightA[k] = 10.0.pow(dbA / 10.0)
            weightC[k] = 10.0.pow(dbC / 10.0)
        }

        // Precompute log-spaced frequency points from 20 Hz to 20,000 Hz
        val logMin = ln(20.0)
        val logMax = ln(20000.0)
        for (i in 0 until LOG_SPECTRUM_POINTS) {
            val frac = i.toDouble() / (LOG_SPECTRUM_POINTS - 1)
            logFreqTargets[i] = kotlin.math.exp(logMin + frac * (logMax - logMin))
        }
    }

    /**
     * Analyzes a buffer of normalized PCM samples in [-1.0f, 1.0f] of length >= fftSize.
     */
    fun analyze(samples: FloatArray): AcousticAnalysisFrame {
        // Remove DC offset so low-frequency bins are not polluted by microphone bias
        var dcSum = 0.0
        for (i in 0 until fftSize) {
            dcSum += samples[i].toDouble()
        }
        val dcMean = dcSum / fftSize

        // Apply Hann window and bit-reversed copy
        for (i in 0 until fftSize) {
            val j = bitReverse[i]
            real[j] = (samples[i].toDouble() - dcMean) * window[i]
            imag[j] = 0.0
        }

        // Iterative Cooley-Tukey Radix-2 FFT
        var len = 2
        while (len <= fftSize) {
            val halfLen = len ushr 1
            val angleStep = -2.0 * PI / len
            val wStepReal = cos(angleStep)
            val wStepImag = sin(angleStep)

            var start = 0
            while (start < fftSize) {
                var wReal = 1.0
                var wImag = 0.0
                for (k in 0 until halfLen) {
                    val evenIdx = start + k
                    val oddIdx = evenIdx + halfLen
                    val oReal = real[oddIdx]
                    val oImag = imag[oddIdx]

                    val tReal = wReal * oReal - wImag * oImag
                    val tImag = wReal * oImag + wImag * oReal

                    real[oddIdx] = real[evenIdx] - tReal
                    imag[oddIdx] = imag[evenIdx] - tImag
                    real[evenIdx] += tReal
                    imag[evenIdx] += tImag

                    val nextWReal = wReal * wStepReal - wImag * wStepImag
                    val nextWImag = wReal * wStepImag + wImag * wStepReal
                    wReal = nextWReal
                    wImag = nextWImag
                }
                start += len
            }
            len = len shl 1
        }

        // Compute single-sided Parseval-normalized power spectrum & weighted broadband sums
        var powerZ = 0.0
        var powerA = 0.0
        var powerC = 0.0
        var maxBinPower = 0.0
        var maxBinIndex = 1

        val freqPerBin = sampleRate.toDouble() / fftSize.toDouble()
        val minPeakBin = (20.0 / freqPerBin).toInt().coerceAtLeast(1)
        val maxPeakBin = (20000.0 / freqPerBin).toInt().coerceAtMost(halfSize)

        powerSpectrum[0] = (real[0] * real[0] + imag[0] * imag[0]) / parsevalDenom
        for (k in 1..halfSize) {
            val magSq = real[k] * real[k] + imag[k] * imag[k]
            val factor = if (k == halfSize) 1.0 else 2.0
            val p = (factor * magSq) / parsevalDenom
            powerSpectrum[k] = p

            powerZ += p
            powerA += p * weightA[k]
            powerC += p * weightC[k]

            if (k in minPeakBin..maxPeakBin && p > maxBinPower) {
                maxBinPower = p
                maxBinIndex = k
            }
        }

        val dbfsZ = powerToDbfs(powerZ)
        val dbfsA = powerToDbfs(powerA)
        val dbfsC = powerToDbfs(powerC)

        // Compute ISO 31-band 1/3-octave spectrum
        val thirdOctaveDb = FloatArray(THIRD_OCTAVE_CENTERS.size)
        val bandFactor = 2.0.pow(1.0 / 6.0)
        for (b in THIRD_OCTAVE_CENTERS.indices) {
            val fc = THIRD_OCTAVE_CENTERS[b].toDouble()
            val fLow = fc / bandFactor
            val fHigh = fc * bandFactor
            val binLow = kotlin.math.ceil(fLow / freqPerBin).toInt().coerceAtLeast(1)
            val binHigh = kotlin.math.floor(fHigh / freqPerBin).toInt().coerceAtMost(halfSize)

            val bandPower = if (binLow <= binHigh) {
                var sum = 0.0
                for (k in binLow..binHigh) {
                    sum += powerSpectrum[k]
                }
                sum
            } else {
                // Narrow low-frequency band between FFT bins: interpolate neighboring bins
                val exactBin = fc / freqPerBin
                val lower = exactBin.toInt().coerceIn(1, halfSize - 1)
                val frac = exactBin - lower
                val interp = powerSpectrum[lower] * (1.0 - frac) + powerSpectrum[lower + 1] * frac
                interp * ((fHigh - fLow) / freqPerBin).coerceAtLeast(0.25)
            }
            thirdOctaveDb[b] = powerToDbfs(bandPower)
        }

        // Compute 128-point logarithmic spectrum for smooth FFT curve & Waterfall
        val logSpectrumDb = FloatArray(LOG_SPECTRUM_POINTS)
        for (i in 0 until LOG_SPECTRUM_POINTS) {
            val fCenter = logFreqTargets[i]
            val fPrev = if (i == 0) fCenter * 0.94 else (logFreqTargets[i - 1] + fCenter) * 0.5
            val fNext = if (i == LOG_SPECTRUM_POINTS - 1) fCenter * 1.06 else (fCenter + logFreqTargets[i + 1]) * 0.5

            val bStart = (fPrev / freqPerBin).toInt().coerceIn(1, halfSize)
            val bEnd = (fNext / freqPerBin).toInt().coerceIn(bStart, halfSize)
            var peakP = 0.0
            for (k in bStart..bEnd) {
                if (powerSpectrum[k] > peakP) peakP = powerSpectrum[k]
            }
            if (bStart == bEnd) {
                val exactBin = (fCenter / freqPerBin).coerceIn(1.0, (halfSize - 1).toDouble())
                val lo = exactBin.toInt()
                val frac = exactBin - lo
                peakP = powerSpectrum[lo] * (1.0 - frac) + powerSpectrum[lo + 1] * frac
            }
            logSpectrumDb[i] = powerToDbfs(peakP)
        }

        // Detect top prominent room-mode peaks between 35 Hz and 300 Hz
        val roomModePeaks = detectRoomModePeaks(freqPerBin)

        return AcousticAnalysisFrame(
            dbfsZ = dbfsZ,
            dbfsA = dbfsA,
            dbfsC = dbfsC,
            thirdOctaveDb = thirdOctaveDb,
            logSpectrumDb = logSpectrumDb,
            peakFrequencyHz = (maxBinIndex * freqPerBin).toFloat(),
            peakLevelDb = powerToDbfs(maxBinPower),
            roomModePeaks = roomModePeaks
        )
    }

    private fun detectRoomModePeaks(freqPerBin: Double): List<RoomModePeak> {
        val startBin = (35.0 / freqPerBin).toInt().coerceAtLeast(2)
        val endBin = (300.0 / freqPerBin).toInt().coerceAtMost(halfSize - 2)
        if (endBin <= startBin) return emptyList()

        // Compute local average in low-frequency band to only flag real peaks
        var sumDb = 0.0
        var count = 0
        for (k in startBin..endBin) {
            sumDb += powerToDbfs(powerSpectrum[k])
            count++
        }
        val avgDb = if (count > 0) (sumDb / count).toFloat() else -100f

        val candidates = mutableListOf<RoomModePeak>()
        for (k in startBin..endBin) {
            val p = powerSpectrum[k]
            if (p > powerSpectrum[k - 1] && p >= powerSpectrum[k + 1]) {
                val db = powerToDbfs(p)
                if (db > avgDb + 4.5f && db > -85f) {
                    // Parabolic interpolation around peak bin for refined Hz estimate
                    val pL = ln(powerSpectrum[k - 1].coerceAtLeast(1e-20))
                    val pC = ln(p.coerceAtLeast(1e-20))
                    val pR = ln(powerSpectrum[k + 1].coerceAtLeast(1e-20))
                    val denom = (pL - 2.0 * pC + pR)
                    val delta = if (kotlin.math.abs(denom) > 1e-12) {
                        (0.5 * (pL - pR) / denom).coerceIn(-0.5, 0.5)
                    } else 0.0
                    val refinedFreq = ((k + delta) * freqPerBin).toFloat()
                    candidates.add(RoomModePeak(refinedFreq, db))
                }
            }
        }
        return candidates
            .sortedByDescending { it.levelDb }
            .take(3)
            .sortedBy { it.frequencyHz }
    }

    private fun powerToDbfs(power: Double): Float {
        if (power <= 1e-12) return -120f
        return (10.0 * log10(power)).toFloat().coerceIn(-120f, 0f)
    }

    companion object {
        const val LOG_SPECTRUM_POINTS = 128

        // ISO 266 standard 31-band 1/3-octave center frequencies (Hz)
        val THIRD_OCTAVE_CENTERS = floatArrayOf(
            20f, 25f, 31.5f, 40f, 50f, 63f, 80f, 100f, 125f, 160f,
            200f, 250f, 315f, 400f, 500f, 630f, 800f, 1000f, 1250f, 1600f,
            2000f, 2500f, 3150f, 4000f, 5000f, 6300f, 8000f, 10000f, 12500f, 16000f, 20000f
        )

        val THIRD_OCTAVE_LABELS = arrayOf(
            "20", "25", "31.5", "40", "50", "63", "80", "100", "125", "160",
            "200", "250", "315", "400", "500", "630", "800", "1k", "1.25k", "1.6k",
            "2k", "2.5k", "3.15k", "4k", "5k", "6.3k", "8k", "10k", "12.5k", "16k", "20k"
        )

        /**
         * IEC 61672-1 A-weighting gain in dB at frequency f (Hz).
         */
        fun aWeightingDb(f: Double): Double {
            if (f <= 0.0) return -120.0
            val f2 = f * f
            val c1 = 20.6 * 20.6
            val c2 = 107.7 * 107.7
            val c3 = 737.9 * 737.9
            val c4 = 12194.0 * 12194.0
            val ra = (c4 * f2 * f2) / (
                (f2 + c1) *
                    sqrt((f2 + c2) * (f2 + c3)) *
                    (f2 + c4)
                )
            return 20.0 * log10(ra.coerceAtLeast(1e-12)) + 2.00
        }

        /**
         * IEC 61672-1 C-weighting gain in dB at frequency f (Hz).
         */
        fun cWeightingDb(f: Double): Double {
            if (f <= 0.0) return -120.0
            val f2 = f * f
            val c1 = 20.6 * 20.6
            val c4 = 12194.0 * 12194.0
            val rc = (c4 * f2) / ((f2 + c1) * (f2 + c4))
            return 20.0 * log10(rc.coerceAtLeast(1e-12)) + 0.06
        }
    }
}
