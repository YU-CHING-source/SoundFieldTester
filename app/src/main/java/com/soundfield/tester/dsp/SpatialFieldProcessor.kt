package com.soundfield.tester.dsp

import com.soundfield.tester.model.SpatialFieldSnapshot
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Spatial acoustic field processor inspired by NUGEN Halo Vision.
 *
 * Computes:
 * - True dual-mic stereo L/R, Mid/Side levels, Phase Correlation (-1..+1), Balance (-1..+1), Width (%)
 * - Inter-channel time/level direction estimate (ITD + ILD) mapped onto a 36-sector 360° Polar Haze Radar
 * - 6-band concentric Frequency Haze rings (Sub, Bass, Low-Mid, Mid, Presence, Air)
 * - Smooth haze persistence and peak-hold decay for studio-grade visual polish
 *
 * Gracefully supports mono devices by visualizing diffuse acoustic energy & frequency balance.
 */
class SpatialFieldProcessor {

    private val polarHaze = FloatArray(POLAR_SECTORS)
    private val freqRingHaze = FloatArray(BAND_COUNT)
    private val bandLevelsDb = FloatArray(BAND_COUNT) { -100f }
    private val bandPeaksDb = FloatArray(BAND_COUNT) { -100f }

    private var smoothCorrelation = 0f
    private var smoothBalance = 0f
    private var smoothWidth = 0f
    private var smoothAngleDeg = 0f
    private var smoothLeftDb = -100f
    private var smoothRightDb = -100f
    private var smoothMidDb = -100f
    private var smoothSideDb = -100f

    fun reset() {
        polarHaze.fill(0f)
        freqRingHaze.fill(0f)
        bandLevelsDb.fill(-100f)
        bandPeaksDb.fill(-100f)
        smoothCorrelation = 0f
        smoothBalance = 0f
        smoothWidth = 0f
        smoothAngleDeg = 0f
        smoothLeftDb = -100f
        smoothRightDb = -100f
        smoothMidDb = -100f
        smoothSideDb = -100f
    }

    fun process(
        left: FloatArray,
        right: FloatArray,
        frameCount: Int,
        isStereoHardware: Boolean,
        thirdOctaveDbfs: FloatArray,
        calibrationOffsetDb: Float,
        persistenceDecay: Float
    ): SpatialFieldSnapshot {
        val n = frameCount.coerceAtMost(minOf(left.size, right.size))
        if (n <= 0) return SpatialFieldSnapshot()

        // Remove DC offset per channel
        var meanL = 0.0
        var meanR = 0.0
        for (i in 0 until n) {
            meanL += left[i]
            meanR += right[i]
        }
        meanL /= n
        meanR /= n

        var sumLL = 0.0
        var sumRR = 0.0
        var sumLR = 0.0
        var sumMM = 0.0
        var sumSS = 0.0
        val invSqrt2 = 0.7071067811865476

        for (i in 0 until n) {
            val l = left[i] - meanL
            val r = right[i] - meanR
            val m = (l + r) * invSqrt2
            val s = (l - r) * invSqrt2
            sumLL += l * l
            sumRR += r * r
            sumLR += l * r
            sumMM += m * m
            sumSS += s * s
        }

        val pL = (sumLL / n).coerceAtLeast(1e-12)
        val pR = (sumRR / n).coerceAtLeast(1e-12)
        val pM = (sumMM / n).coerceAtLeast(1e-12)
        val pS = (sumSS / n).coerceAtLeast(1e-12)

        val rmsL = sqrt(pL)
        val rmsR = sqrt(pR)
        val rmsM = sqrt(pM)
        val rmsS = sqrt(pS)

        val dbfsL = (10.0 * log10(pL)).toFloat().coerceIn(-120f, 0f)
        val dbfsR = (10.0 * log10(pR)).toFloat().coerceIn(-120f, 0f)
        val dbfsM = (10.0 * log10(pM)).toFloat().coerceIn(-120f, 0f)
        val dbfsS = (10.0 * log10(pS)).toFloat().coerceIn(-120f, 0f)

        // Detect whether hardware truly delivers independent L/R channels
        val isTrueStereo = isStereoHardware && (rmsS > rmsM * 0.002)

        val corr = if (isTrueStereo) {
            (sumLR / sqrt(sumLL * sumRR).coerceAtLeast(1e-18)).toFloat().coerceIn(-1f, 1f)
        } else {
            1.0f
        }

        val balance = if (isTrueStereo) {
            ((rmsR - rmsL) / (rmsR + rmsL).coerceAtLeast(1e-9)).toFloat().coerceIn(-1f, 1f)
        } else {
            0f
        }

        val widthFrac = if (isTrueStereo) {
            (rmsS / (rmsM + rmsS).coerceAtLeast(1e-9)).toFloat().coerceIn(0f, 1f)
        } else {
            // In mono mode, approximate perceived room spaciousness from spectral spread across bands
            estimateMonoDiffuseness(thirdOctaveDbfs)
        }

        // Fast cross-correlation lag (ITD) + ILD fusion for dominant direction angle
        val angleDeg = if (isTrueStereo) {
            val itdBias = estimateItdBias(left, right, n, meanL, meanR)
            val combinedAzimuth = (balance * 0.65f + itdBias * 0.35f).coerceIn(-1f, 1f)
            // When out of phase (corr < 0), shift energy wider toward sides/surround
            val widenFactor = 1f + (1f - corr.coerceIn(-1f, 1f)) * 0.35f
            (combinedAzimuth * 75f * widenFactor).coerceIn(-135f, 135f)
        } else {
            0f
        }

        // Smooth meters & indicators
        val meterAlpha = 0.32f
        smoothCorrelation += (corr - smoothCorrelation) * 0.25f
        smoothBalance += (balance - smoothBalance) * 0.28f
        smoothWidth += (widthFrac - smoothWidth) * 0.22f
        smoothAngleDeg += (angleDeg - smoothAngleDeg) * 0.25f
        smoothLeftDb += (dbfsL - smoothLeftDb) * meterAlpha
        smoothRightDb += (dbfsR - smoothRightDb) * meterAlpha
        smoothMidDb += (dbfsM - smoothMidDb) * meterAlpha
        smoothSideDb += (dbfsS - smoothSideDb) * meterAlpha

        // Aggregate 31-band 1/3-octave into 6 musical/acoustic bands
        val bandRanges = arrayOf(
            0..5,    // Sub (20 - 63 Hz)
            6..10,   // Bass (80 - 200 Hz)
            11..15,  // Low-Mid (250 - 630 Hz)
            16..20,  // Mid (800 - 2 kHz)
            21..25,  // Presence (2.5 - 6.3 kHz)
            26..30   // Air (8 - 20 kHz)
        )
        for (b in 0 until BAND_COUNT) {
            val range = bandRanges[b]
            var energySum = 0.0
            var cnt = 0
            for (idx in range) {
                if (idx < thirdOctaveDbfs.size) {
                    energySum += Math.pow(10.0, thirdOctaveDbfs[idx] / 10.0)
                    cnt++
                }
            }
            val bandDb = if (cnt > 0 && energySum > 1e-12) {
                (10.0 * log10(energySum)).toFloat().coerceIn(-105f, 0f)
            } else {
                -105f
            }
            bandLevelsDb[b] += (bandDb - bandLevelsDb[b]) * 0.35f
            if (bandLevelsDb[b] > bandPeaksDb[b]) {
                bandPeaksDb[b] = bandLevelsDb[b]
            } else {
                // Slow graceful peak-hold falloff
                bandPeaksDb[b] = (bandPeaksDb[b] - 0.18f).coerceAtLeast(bandLevelsDb[b])
            }
            val normEnergy = ((bandLevelsDb[b] + calibrationOffsetDb - 22f) / 68f).coerceIn(0f, 1f)
            freqRingHaze[b] = maxOf(freqRingHaze[b] * persistenceDecay, normEnergy)
        }

        // Update 36-sector Polar Soundfield Haze (0° = Front Center, clockwise)
        val overallNorm = ((smoothMidDb + calibrationOffsetDb - 24f) / 64f).coerceIn(0f, 1f)
        val decay = persistenceDecay.coerceIn(0.65f, 0.96f)
        for (s in 0 until POLAR_SECTORS) {
            val sectorAngle = s * (360f / POLAR_SECTORS) // 0..350
            val signedAngle = if (sectorAngle > 180f) sectorAngle - 360f else sectorAngle

            val excitation = if (isTrueStereo) {
                // Direct/Mid lobe centered on dominantAngleDeg
                val angDiff = angularDistanceDeg(signedAngle, smoothAngleDeg)
                val sigmaDirect = 24f + smoothWidth * 42f
                val directLobe = exp(-(angDiff * angDiff) / (2f * sigmaDirect * sigmaDirect))

                // Side / surround diffuse envelopment lobe (stronger on ±90° sides & rear when width/reverb is high)
                val sideShape = (0.35f + 0.65f * abs(sin(signedAngle * PI / 180.0)).toFloat())
                val sideContribution = smoothWidth * sideShape * 0.85f

                // Front focus bias when correlation is strongly positive
                val frontFocus = (0.5f + 0.5f * cos(signedAngle * PI / 180.0).toFloat())
                val combined = (directLobe * (0.45f + 0.55f * frontFocus) + sideContribution).coerceIn(0f, 1f)
                overallNorm * combined
            } else {
                // Mono acoustic field: symmetric front-weighted room energy glow modulated by frequency bands
                val bandIdx = (abs(signedAngle) / 30f).toInt().coerceIn(0, BAND_COUNT - 1)
                val frontBias = 0.55f + 0.45f * cos(signedAngle * PI / 180.0).toFloat()
                (freqRingHaze[bandIdx] * 0.7f + overallNorm * 0.3f) * frontBias
            }

            polarHaze[s] = maxOf(polarHaze[s] * decay, excitation).coerceIn(0f, 1f)
        }

        return SpatialFieldSnapshot(
            isTrueStereo = isTrueStereo,
            correlation = smoothCorrelation,
            balance = smoothBalance,
            widthPercent = (smoothWidth * 100f).coerceIn(0f, 100f),
            dominantAngleDeg = smoothAngleDeg,
            leftSpl = (smoothLeftDb + calibrationOffsetDb).coerceIn(0f, 130f),
            rightSpl = (smoothRightDb + calibrationOffsetDb).coerceIn(0f, 130f),
            midSpl = (smoothMidDb + calibrationOffsetDb).coerceIn(0f, 130f),
            sideSpl = (smoothSideDb + calibrationOffsetDb).coerceIn(0f, 130f),
            polarHaze = polarHaze.toList(),
            freqRingHaze = freqRingHaze.toList(),
            bandMetersSpl = bandLevelsDb.map { (it + calibrationOffsetDb).coerceIn(0f, 130f) },
            bandPeaksSpl = bandPeaksDb.map { (it + calibrationOffsetDb).coerceIn(0f, 130f) }
        )
    }

    /**
     * Estimates normalized inter-channel time-delay direction bias in [-1, +1]
     * via fast coarse cross-correlation over +/- 20 samples (~0.42 ms at 48 kHz).
     */
    private fun estimateItdBias(
        left: FloatArray,
        right: FloatArray,
        n: Int,
        meanL: Double,
        meanR: Double
    ): Float {
        val maxLag = 20
        val usable = n - maxLag
        if (usable <= 64) return 0f

        var bestLag = 0
        var bestCorr = Double.NEGATIVE_INFINITY

        var lag = -maxLag
        while (lag <= maxLag) {
            var sum = 0.0
            val start = if (lag < 0) -lag else 0
            val end = if (lag > 0) n - lag else n
            var i = start
            while (i < end) {
                sum += (left[i] - meanL) * (right[i + lag] - meanR)
                i += 2 // sub-sample by 2 for ultra-low CPU overhead
            }
            if (sum > bestCorr) {
                bestCorr = sum
                bestLag = lag
            }
            lag += 2
        }
        return (bestLag.toFloat() / maxLag).coerceIn(-1f, 1f)
    }

    private fun estimateMonoDiffuseness(thirdOctaveDbfs: FloatArray): Float {
        if (thirdOctaveDbfs.size < 20) return 0.35f
        var maxDb = -120f
        var sumDb = 0f
        var count = 0
        for (i in 4..26) {
            if (i < thirdOctaveDbfs.size) {
                val v = thirdOctaveDbfs[i]
                if (v > maxDb) maxDb = v
                sumDb += v
                count++
            }
        }
        val avgDb = if (count > 0) sumDb / count else -90f
        // Flatter broadband spectrum (smaller peak-to-average gap) corresponds to more diffuse field
        val crest = (maxDb - avgDb).coerceIn(0f, 30f)
        return (1f - crest / 30f).coerceIn(0.1f, 0.9f)
    }

    private fun angularDistanceDeg(a: Float, b: Float): Float {
        var diff = (a - b) % 360f
        if (diff > 180f) diff -= 360f
        if (diff < -180f) diff += 360f
        return abs(diff)
    }

    companion object {
        const val POLAR_SECTORS = 36
        const val BAND_COUNT = 6
        val BAND_LABELS = arrayOf("SUB", "BAS", "LMD", "MID", "PRS", "AIR")
    }
}
