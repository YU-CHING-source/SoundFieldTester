package com.soundfield.tester.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.random.Random

class AcousticDspTest {

    @Test
    fun fftDetects1kHzSineWaveAndWeightingAccuracy() {
        val sampleRate = 48000
        val fftSize = 4096
        val processor = FftProcessor(fftSize, sampleRate)

        val freq = 1000.0
        val samples = FloatArray(fftSize) { n ->
            sin(2.0 * PI * freq * n / sampleRate).toFloat()
        }

        val frame = processor.analyze(samples)

        // Peak frequency should be within 1 FFT bin (~11.7 Hz) of 1000 Hz
        assertEquals(1000f, frame.peakFrequencyHz, 15f)
        // Full-scale sine RMS power = 0.5 -> -3.01 dBFS; at 1 kHz, A/C/Z weightings all agree (~0 dB offset)
        assertEquals(-3.01f, frame.dbfsZ, 0.5f)
        assertEquals(frame.dbfsZ, frame.dbfsA, 0.5f)
        assertEquals(frame.dbfsZ, frame.dbfsC, 0.5f)
    }

    @Test
    fun aWeightingAttenuatesLowFrequenciesRelativeToZ() {
        val sampleRate = 48000
        val fftSize = 4096
        val processor = FftProcessor(fftSize, sampleRate)

        val samples = FloatArray(fftSize) { n ->
            sin(2.0 * PI * 100.0 * n / sampleRate).toFloat()
        }

        val frame = processor.analyze(samples)
        // At 100 Hz, IEC 61672-1 A-weighting is approx -19.1 dB relative to Z-weighting
        val diff = frame.dbfsA - frame.dbfsZ
        assertEquals(-19.1f, diff, 1.5f)
    }

    @Test
    fun rt60EstimatesSyntheticExponentialDecayAccurately() {
        val sampleRate = 48000
        val targetRt60 = 0.60 // seconds for -60 dB decay
        val totalSamples = (sampleRate * 2.2).toInt()
        val rng = Random(42)

        // Amplitude decay constant: 20 * log10(exp(-k * RT60)) = -60  =>  k = ln(1000) / RT60
        val k = ln(1000.0) / targetRt60
        val samples = FloatArray(totalSamples) { n ->
            val t = n.toDouble() / sampleRate
            val env = exp(-k * t)
            val noise = (rng.nextDouble() * 2.0 - 1.0)
            val floor = (rng.nextDouble() * 2.0 - 1.0) * 0.0005 // -66 dB floor
            (env * noise * 0.8 + floor).toFloat()
        }

        val result = Rt60Analyzer.analyzeImpulse(samples, sampleRate, -66f)
        assertNotNull(result.broadbandRt60)
        assertEquals(targetRt60.toFloat(), result.broadbandRt60!!, 0.08f)
        assertTrue("Expected high R^2 fit, got ${result.rSquared}", result.rSquared > 0.95f)
    }
}
