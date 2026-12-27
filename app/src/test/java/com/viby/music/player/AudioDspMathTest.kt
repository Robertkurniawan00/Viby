package com.viby.music.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class AudioDspMathTest {

    @Test
    fun dbfsAndLinear_areExactInverses() {
        assertEquals(0f, AudioDspMath.linearToDbfs(1f), 1e-4f)
        assertEquals(-6.0206f, AudioDspMath.linearToDbfs(0.5f), 1e-3f)
        assertEquals(-20f, AudioDspMath.linearToDbfs(0.1f), 1e-3f)
        assertEquals(AudioDspMath.MIN_DBFS, AudioDspMath.linearToDbfs(0f), 1e-4f)
        assertEquals(0.5f, AudioDspMath.dbfsToLinear(-6.0206f), 1e-3f)
        assertEquals(1f, AudioDspMath.dbfsToLinear(0f), 1e-4f)
    }

    @Test
    fun softLimitSample_isLinearBelowThresholdC1ContinuousAndBoundedBelowOne() {
        val t = AudioDspMath.SOFT_LIMIT_THRESHOLD
        assertEquals(0.0f, AudioDspMath.softLimitSample(0.0f), 1e-6f)
        assertEquals(0.5f, AudioDspMath.softLimitSample(0.5f), 1e-6f)
        assertEquals(-0.85f, AudioDspMath.softLimitSample(-0.85f), 1e-6f)

        // Numerical right-derivative at threshold must equal 1.0 (C1 continuity)
        val eps = 1e-4f
        val slope = (AudioDspMath.softLimitSample(t + eps, t) - AudioDspMath.softLimitSample(t, t)) / eps
        assertEquals(1.0f, slope, 0.01f)

        // Extreme overload stays strictly bounded inside (-1, 1)
        val pos = AudioDspMath.softLimitSample(12.0f)
        val neg = AudioDspMath.softLimitSample(-12.0f)
        assertTrue(pos in t..0.999999f)
        assertTrue(neg in -0.999999f..-t)
    }

    @Test
    fun highPassBiquad_matchesButterworthDcAndCutoffResponse() {
        val fc = 100.0
        val fs = 48_000.0
        val c = AudioDspMath.computeHighPassBiquad(fc, AudioDspMath.BUTTERWORTH_Q, fs)

        // DC gain (omega = 0) == 0
        val dcGain = abs((c.b0 + c.b1 + c.b2) / (1.0 + c.a1 + c.a2))
        assertEquals(0.0, dcGain, 1e-6)

        // Magnitude at cutoff fc should equal -3 dB (~0.7071)
        val w = 2.0 * PI * fc / fs
        val cosW = cos(w); val sinW = sin(w)
        val cos2W = cos(2 * w); val sin2W = sin(2 * w)
        val numR = c.b0 + c.b1 * cosW + c.b2 * cos2W
        val numI = -(c.b1 * sinW + c.b2 * sin2W)
        val denR = 1.0 + c.a1 * cosW + c.a2 * cos2W
        val denI = -(c.a1 * sinW + c.a2 * sin2W)
        val magAtFc = sqrt((numR * numR + numI * numI) / (denR * denR + denI * denI))
        assertEquals(0.7071, magAtFc, 0.01)
    }

    @Test
    fun fftRadix2_detectsPureSinePeakBinAndAmplitudeWithHannWindow() {
        val n = 512
        val sampleRate = 48_000
        val targetBin = 16 // 1500 Hz
        val window = AudioDspMath.hannWindow(n)
        val real = FloatArray(n) { i ->
            (sin(2.0 * PI * targetBin * i / n) * window[i]).toFloat()
        }
        val imag = FloatArray(n)

        AudioDspMath.fftRadix2(real, imag)

        var maxBin = 0
        var maxMag = 0f
        for (k in 0 until n / 2) {
            val mag = sqrt(real[k] * real[k] + imag[k] * imag[k])
            if (mag > maxMag) {
                maxMag = mag
                maxBin = k
            }
        }
        assertEquals(targetBin, maxBin)

        // Single-sided amplitude compensated for Hann coherent gain (0.5) => ~1.0
        val recoveredAmp = maxMag * (4f / n)
        assertEquals(1.0f, recoveredAmp, 0.02f)

        // Logarithmic band containing 1500 Hz must stand cleanly above floor
        val bands = FloatArray(16)
        AudioDspMath.computeLogSpectrumBands(real, imag, sampleRate, bands)
        assertTrue(bands.maxOrNull()!! > 0.90f)
        assertTrue(bands.first() < 0.15f)
    }

    @Test
    fun dampedSpringResponse_startsAtZeroOvershootsAndSettlesAtOne() {
        assertEquals(0f, AudioDspMath.dampedSpringResponse(0f), 1e-6f)
        val peak = (0..100).maxOf { i ->
            AudioDspMath.dampedSpringResponse(i * 0.01f, omegaN = 11f, zeta = 0.62f)
        }
        // Underdamped spring must physically overshoot 1.0 slightly
        assertTrue("Expected overshoot > 1.0, got $peak", peak > 1.03f && peak < 1.15f)
        // Settles cleanly to 1.0 as t -> infinity
        assertEquals(1.0f, AudioDspMath.dampedSpringResponse(2.5f, omegaN = 11f, zeta = 0.62f), 1e-3f)
    }

    @Test
    fun lowPassAlpha_andSmoothMeterValue_behaveAsExpected() {
        val alpha = AudioDspMath.lowPassAlpha(700.0, 48_000.0)
        assertTrue(alpha in 0.90f..0.93f)

        val fastRise = AudioDspMath.smoothMeterValue(0f, 1f, dtSec = 0.016f, attackTauSec = 0.02f, releaseTauSec = 0.2f)
        val slowFall = AudioDspMath.smoothMeterValue(1f, 0f, dtSec = 0.016f, attackTauSec = 0.02f, releaseTauSec = 0.2f)
        assertTrue(fastRise > 0.50f)
        assertTrue(slowFall > 0.90f)
    }
}
