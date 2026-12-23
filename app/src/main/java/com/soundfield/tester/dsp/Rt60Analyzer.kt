package com.soundfield.tester.dsp

import com.soundfield.tester.model.Rt60BandResult
import com.soundfield.tester.model.Rt60MeasurementResult
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Impulse-response RT60 reverberation time analyzer.
 *
 * Uses Schroeder backward energy integration with noise-floor truncation
 * and linear regression (T30 when SNR >= 40 dB, otherwise T20).
 * Also computes per-octave-band RT60 (125 Hz - 4 kHz) via cascaded 4th-order bandpass biquads.
 */
object Rt60Analyzer {

    private val OCTAVE_BANDS = listOf(
        125 to "125 Hz",
        250 to "250 Hz",
        500 to "500 Hz",
        1000 to "1 kHz",
        2000 to "2 kHz",
        4000 to "4 kHz"
    )

    fun analyzeImpulse(
        samples: FloatArray,
        sampleRate: Int,
        estimatedNoiseFloorDbfs: Float
    ): Rt60MeasurementResult {
        if (samples.isEmpty()) {
            return emptyResult("音訊資料不足，請重新量測。")
        }

        // Remove DC offset
        var mean = 0.0
        for (s in samples) mean += s.toDouble()
        mean /= samples.size
        val signal = DoubleArray(samples.size) { samples[it].toDouble() - mean }

        // Find peak amplitude index
        var peakIdx = 0
        var peakAbs = 0.0
        for (i in signal.indices) {
            val a = kotlin.math.abs(signal[i])
            if (a > peakAbs) {
                peakAbs = a
                peakIdx = i
            }
        }
        val peakDbfs = if (peakAbs > 1e-9) (20.0 * log10(peakAbs)).toFloat() else -120f

        // Slice from peak onwards
        val decaySignal = signal.copyOfRange(peakIdx, signal.size)
        if (decaySignal.size < sampleRate / 4) {
            return emptyResult("脈衝後的衰減時間過短，請在倒數就緒後再拍手。")
        }

        // Broadband Schroeder decay analysis
        val broadband = computeDecayStats(decaySignal, sampleRate, estimatedNoiseFloorDbfs)

        // Downsample EDC curve to ~120 points for smooth UI plotting
        val plotPoints = downsampleCurve(broadband.edcDb, 120)
        val plotDurationSec = broadband.truncationSamples.toFloat() / sampleRate.toFloat()

        // Per-octave band RT60
        val bandResults = OCTAVE_BANDS.map { (fc, label) ->
            if (fc >= sampleRate * 0.42) {
                Rt60BandResult(fc, label, null, 0f)
            } else {
                val filtered = applyOctaveBandpass(signal, sampleRate, fc.toDouble())
                val bandDecay = filtered.copyOfRange(peakIdx, filtered.size)
                val bandStats = computeDecayStats(bandDecay, sampleRate, null)
                Rt60BandResult(
                    centerFreqHz = fc,
                    label = label,
                    rt60Seconds = bandStats.rt60Seconds,
                    snrDb = bandStats.snrDb
                )
            }
        }

        val qualityNote = buildQualityNote(broadband.rt60Seconds, broadband.snrDb, broadband.rSquared)

        return Rt60MeasurementResult(
            broadbandRt60 = broadband.rt60Seconds,
            methodLabel = broadband.methodLabel,
            snrDb = broadband.snrDb,
            rSquared = broadband.rSquared,
            noiseFloorDbfs = broadband.tailNoiseDbfs,
            peakDbfs = peakDbfs,
            edcCurveDb = plotPoints,
            edcDurationSeconds = plotDurationSec.coerceAtLeast(0.1f),
            bandResults = bandResults,
            qualityNote = qualityNote
        )
    }

    private data class DecayStats(
        val rt60Seconds: Float?,
        val methodLabel: String,
        val snrDb: Float,
        val rSquared: Float,
        val tailNoiseDbfs: Float,
        val edcDb: DoubleArray,
        val truncationSamples: Int
    )

    private fun computeDecayStats(
        decay: DoubleArray,
        sampleRate: Int,
        externalNoiseFloorDbfs: Float?
    ): DecayStats {
        val n = decay.size
        // Compute 10 ms RMS envelope to locate where decay reaches the noise floor
        val frameSize = (sampleRate / 100).coerceAtLeast(64)
        val numFrames = (n / frameSize).coerceAtLeast(1)
        val frameEnergy = DoubleArray(numFrames)
        for (f in 0 until numFrames) {
            var sum = 0.0
            val offset = f * frameSize
            for (i in 0 until frameSize) {
                val v = decay[offset + i]
                sum += v * v
            }
            frameEnergy[f] = sum / frameSize
        }

        // Estimate noise floor power from the last 15% of the recording
        val tailStart = (numFrames * 0.85).toInt().coerceAtMost(numFrames - 1)
        var tailSum = 0.0
        var tailCount = 0
        for (f in tailStart until numFrames) {
            tailSum += frameEnergy[f]
            tailCount++
        }
        val tailPower = (tailSum / tailCount.coerceAtLeast(1)).coerceAtLeast(1e-12)
        val tailDbfs = (10.0 * log10(tailPower)).toFloat()

        val noisePower = if (externalNoiseFloorDbfs != null) {
            minOf(tailPower, Math.pow(10.0, externalNoiseFloorDbfs / 10.0) * 1.5)
        } else {
            tailPower
        }

        val peakFramePower = frameEnergy.maxOrNull()?.coerceAtLeast(1e-12) ?: 1e-12
        val snrDb = (10.0 * log10(peakFramePower / tailPower)).toFloat().coerceAtLeast(0f)

        // Find truncation index where smoothed envelope stays within +4 dB of noise floor
        val noiseThreshold = tailPower * 2.5 // +4 dB above noise floor
        var truncFrame = numFrames - 1
        var consecutiveQuiet = 0
        for (f in 2 until numFrames) {
            if (frameEnergy[f] <= noiseThreshold) {
                consecutiveQuiet++
                if (consecutiveQuiet >= 5) {
                    truncFrame = (f - 3).coerceAtLeast(3)
                    break
                }
            } else {
                consecutiveQuiet = 0
            }
        }
        val truncSamples = (truncFrame * frameSize).coerceIn(frameSize * 3, n)

        // Schroeder backward integration (subtracting estimated noise floor energy)
        val edc = DoubleArray(truncSamples)
        var runningSum = 0.0
        for (i in truncSamples - 1 downTo 0) {
            val e = (decay[i] * decay[i] - noisePower * 0.85).coerceAtLeast(0.0)
            runningSum += e
            edc[i] = runningSum
        }

        val maxEdc = edc[0].coerceAtLeast(1e-18)
        val edcDb = DoubleArray(truncSamples) { i ->
            val ratio = (edc[i] / maxEdc).coerceAtLeast(1e-8)
            10.0 * log10(ratio)
        }

        // Choose T30 (-5 to -35 dB) when SNR >= 42 dB, else T20 (-5 to -25 dB) when SNR >= 28 dB, else T15
        val (lowDb, methodLabel) = when {
            snrDb >= 42f -> -35.0 to "T30 (-5 → -35 dB)"
            snrDb >= 26f -> -25.0 to "T20 (-5 → -25 dB)"
            snrDb >= 18f -> -20.0 to "T15 (-5 → -20 dB，建議拍手再大聲些)"
            else -> return DecayStats(
                rt60Seconds = null,
                methodLabel = "SNR 不足 (${"%.1f".format(snrDb)} dB)",
                snrDb = snrDb,
                rSquared = 0f,
                tailNoiseDbfs = tailDbfs,
                edcDb = edcDb,
                truncationSamples = truncSamples
            )
        }

        val startIdx = edcDb.indexOfFirst { it <= -5.0 }
        val endIdx = edcDb.indexOfFirst { it <= lowDb }

        if (startIdx < 0 || endIdx <= startIdx + 10) {
            return DecayStats(
                rt60Seconds = null,
                methodLabel = "衰減區間不足",
                snrDb = snrDb,
                rSquared = 0f,
                tailNoiseDbfs = tailDbfs,
                edcDb = edcDb,
                truncationSamples = truncSamples
            )
        }

        // Linear least-squares fit: y = a + b * t (where t is in seconds, y in dB)
        var sumT = 0.0
        var sumY = 0.0
        var sumTT = 0.0
        var sumTY = 0.0
        val count = endIdx - startIdx + 1
        for (i in startIdx..endIdx) {
            val t = i.toDouble() / sampleRate
            val y = edcDb[i]
            sumT += t
            sumY += y
            sumTT += t * t
            sumTY += t * y
        }
        val denom = count * sumTT - sumT * sumT
        if (kotlin.math.abs(denom) < 1e-15) {
            return DecayStats(null, methodLabel, snrDb, 0f, tailDbfs, edcDb, truncSamples)
        }

        val slope = (count * sumTY - sumT * sumY) / denom // dB per second (negative)
        val intercept = (sumY - slope * sumT) / count

        // R-squared goodness of fit
        val meanY = sumY / count
        var ssTot = 0.0
        var ssRes = 0.0
        for (i in startIdx..endIdx) {
            val t = i.toDouble() / sampleRate
            val y = edcDb[i]
            val yPred = intercept + slope * t
            ssTot += (y - meanY) * (y - meanY)
            ssRes += (y - yPred) * (y - yPred)
        }
        val rSquared = if (ssTot > 1e-12) (1.0 - ssRes / ssTot).coerceIn(0.0, 1.0).toFloat() else 0f

        val rt60 = if (slope < -1.0) {
            (-60.0 / slope).toFloat().coerceIn(0.05f, 10.0f)
        } else {
            null
        }

        return DecayStats(
            rt60Seconds = rt60,
            methodLabel = methodLabel,
            snrDb = snrDb,
            rSquared = rSquared,
            tailNoiseDbfs = tailDbfs,
            edcDb = edcDb,
            truncationSamples = truncSamples
        )
    }

    /**
     * Applies a cascaded 4th-order Butterworth-like octave bandpass biquad filter (Q = 1.414 per stage).
     */
    private fun applyOctaveBandpass(
        input: DoubleArray,
        sampleRate: Int,
        centerFreq: Double
    ): DoubleArray {
        val omega = 2.0 * PI * centerFreq / sampleRate
        val sinW = sin(omega)
        val cosW = cos(omega)
        val q = sqrt(2.0) // 1-octave bandwidth ~ Q = 1.414
        val alpha = sinW / (2.0 * q)

        val a0 = 1.0 + alpha
        val b0 = (alpha) / a0
        val b1 = 0.0
        val b2 = (-alpha) / a0
        val a1 = (-2.0 * cosW) / a0
        val a2 = (1.0 - alpha) / a0

        val pass1 = biquadFilter(input, b0, b1, b2, a1, a2)
        return biquadFilter(pass1, b0, b1, b2, a1, a2)
    }

    private fun biquadFilter(
        x: DoubleArray,
        b0: Double,
        b1: Double,
        b2: Double,
        a1: Double,
        a2: Double
    ): DoubleArray {
        val y = DoubleArray(x.size)
        var x1 = 0.0
        var x2 = 0.0
        var y1 = 0.0
        var y2 = 0.0
        for (i in x.indices) {
            val xi = x[i]
            val yi = b0 * xi + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            y[i] = yi
            x2 = x1
            x1 = xi
            y2 = y1
            y1 = yi
        }
        return y
    }

    private fun downsampleCurve(edcDb: DoubleArray, targetPoints: Int): List<Float> {
        if (edcDb.isEmpty()) return emptyList()
        if (edcDb.size <= targetPoints) return edcDb.map { it.toFloat().coerceIn(-65f, 0f) }
        val result = ArrayList<Float>(targetPoints)
        val step = (edcDb.size - 1).toDouble() / (targetPoints - 1)
        for (i in 0 until targetPoints) {
            val idx = (i * step).toInt().coerceIn(0, edcDb.lastIndex)
            result.add(edcDb[idx].toFloat().coerceIn(-65f, 0f))
        }
        return result
    }

    private fun buildQualityNote(rt60: Float?, snrDb: Float, r2: Float): String {
        if (rt60 == null) {
            return "無法算出有效 RT60（訊噪比 ${"%.1f".format(snrDb)} dB）。請保持環境安靜，並用力拍手或戳破氣球。"
        }
        val acousticDesc = when {
            rt60 < 0.22f -> "極乾聲 / 強吸音空間（適合人聲錄音、配音室）"
            rt60 < 0.45f -> "理想聽音 / 居家視聽與混音空間（清晰度佳）"
            rt60 < 0.70f -> "一般居家客廳（略有殘響，可適度增加地毯、窗簾或吸音棉）"
            else -> "殘響明顯偏長（空間回音較重，建議加強第一反射點與牆角吸音）"
        }
        val confidence = when {
            snrDb >= 35f && r2 >= 0.94f -> "可信度：高"
            snrDb >= 25f && r2 >= 0.85f -> "可信度：中"
            else -> "可信度：低（建議在更安靜環境下重測）"
        }
        return "$acousticDesc｜$confidence (R²=${"%.2f".format(r2)})"
    }

    private fun emptyResult(note: String) = Rt60MeasurementResult(
        broadbandRt60 = null,
        methodLabel = "量測失敗",
        snrDb = 0f,
        rSquared = 0f,
        noiseFloorDbfs = -120f,
        peakDbfs = -120f,
        edcCurveDb = emptyList(),
        edcDurationSeconds = 0f,
        bandResults = emptyList(),
        qualityNote = note
    )
}
