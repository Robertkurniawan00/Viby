package com.viby.music.player

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Pure Kotlin acoustics, DSP, and classical mechanics primitives.
 * Zero Android dependencies so every equation is unit-testable on the JVM.
 */
object AudioDspMath {

    const val MIN_DBFS = -120f
    const val SPECTRUM_FLOOR_DB = -60f
    const val SOFT_LIMIT_THRESHOLD = 0.85f
    const val BS2B_CROSSFEED_CUTOFF_HZ = 700.0
    const val DC_BLOCK_HIGHPASS_HZ = 20.0
    const val BUTTERWORTH_Q = 0.7071067811865476 // 1 / sqrt(2)

    data class BiquadCoeffs(
        val b0: Double,
        val b1: Double,
        val b2: Double,
        val a1: Double,
        val a2: Double
    )

    /**
     * Exact Weber-Fechner logarithmic amplitude conversion: L = 20 * log10(|x|).
     */
    fun linearToDbfs(amplitude: Float): Float {
        val safe = abs(amplitude)
        if (safe <= 1e-6f) return MIN_DBFS
        return (20.0 * log10(safe.toDouble())).toFloat().coerceAtLeast(MIN_DBFS)
    }

    /**
     * Inverse dB conversion: |x| = 10^(dB / 20).
     */
    fun dbfsToLinear(db: Float): Float {
        if (db <= MIN_DBFS) return 0f
        return 10.0.pow(db.toDouble() / 20.0).toFloat()
    }

    /**
     * C^1-continuous soft-knee peak limiter using hyperbolic tangent above [threshold].
     * Strictly linear (bit-transparent) for |x| <= threshold, strictly bounded |y| < 1.0 for all finite x,
     * with matching slope dy/dx = 1.0 at |x| = threshold.
     */
    fun softLimitSample(x: Float, threshold: Float = SOFT_LIMIT_THRESHOLD): Float {
        val t = threshold.coerceIn(0.1f, 0.99f)
        val ax = abs(x)
        if (ax <= t) return x
        val headroom = 1f - t
        val compressed = (t + headroom * tanh(((ax - t) / headroom).toDouble()).toFloat())
            .coerceAtMost(0.999999f)
        return if (x >= 0f) compressed else -compressed
    }

    /**
     * Exact 1st-order RC low-pass pole for sampling rate [sampleRateHz] and cutoff [cutoffHz]:
     * alpha = exp(-2 * pi * fc / fs).
     */
    fun lowPassAlpha(cutoffHz: Double, sampleRateHz: Double): Float {
        if (cutoffHz <= 0.0 || sampleRateHz <= 0.0) return 0f
        return exp(-2.0 * PI * cutoffHz / sampleRateHz).toFloat().coerceIn(0f, 0.9999f)
    }

    /**
     * Robert Bristow-Johnson (RBJ) Audio EQ Cookbook 2nd-order High-Pass Filter coefficients,
     * normalized by a0 for Direct Form II Transposed processing.
     */
    fun computeHighPassBiquad(
        cutoffHz: Double,
        q: Double = BUTTERWORTH_Q,
        sampleRateHz: Double
    ): BiquadCoeffs {
        if (cutoffHz <= 0.0 || q <= 0.0 || sampleRateHz <= cutoffHz * 2.0) {
            return BiquadCoeffs(b0 = 1.0, b1 = 0.0, b2 = 0.0, a1 = 0.0, a2 = 0.0)
        }
        val omega = 2.0 * PI * cutoffHz / sampleRateHz
        val cosW = cos(omega)
        val sinW = sin(omega)
        val alpha = sinW / (2.0 * q)

        val a0 = 1.0 + alpha
        val b0 = ((1.0 + cosW) * 0.5) / a0
        val b1 = (-(1.0 + cosW)) / a0
        val b2 = b0
        val a1 = (-2.0 * cosW) / a0
        val a2 = (1.0 - alpha) / a0
        return BiquadCoeffs(b0 = b0, b1 = b1, b2 = b2, a1 = a1, a2 = a2)
    }

    /**
     * Precomputes a periodic-symmetric Hann window of length [size]:
     * w[n] = 0.5 * (1 - cos(2*pi*n / (N - 1))).
     */
    fun hannWindow(size: Int): FloatArray {
        if (size <= 1) return FloatArray(size.coerceAtLeast(0)) { 1f }
        val denom = (size - 1).toDouble()
        return FloatArray(size) { n ->
            (0.5 * (1.0 - cos(2.0 * PI * n / denom))).toFloat()
        }
    }

    /**
     * In-place iterative Cooley-Tukey Radix-2 FFT.
     * [real] and [imag] must have the same length which must be a power of 2 >= 2.
     */
    fun fftRadix2(real: FloatArray, imag: FloatArray) {
        val n = real.size
        require(n >= 2 && imag.size == n && (n and (n - 1)) == 0) {
            "FFT arrays must have matching power-of-two length >= 2"
        }

        // Bit-reversal permutation
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = real[i]; real[i] = real[j]; real[j] = tr
                val ti = imag[i]; imag[i] = imag[j]; imag[j] = ti
            }
        }

        // Butterfly stages
        var len = 2
        while (len <= n) {
            val half = len shr 1
            val angle = -2.0 * PI / len
            val wStepReal = cos(angle)
            val wStepImag = sin(angle)

            var start = 0
            while (start < n) {
                var wReal = 1.0
                var wImag = 0.0
                for (k in 0 until half) {
                    val evenIdx = start + k
                    val oddIdx = evenIdx + half

                    val oddR = real[oddIdx].toDouble()
                    val oddI = imag[oddIdx].toDouble()
                    val tReal = wReal * oddR - wImag * oddI
                    val tImag = wReal * oddI + wImag * oddR

                    val evenR = real[evenIdx].toDouble()
                    val evenI = imag[evenIdx].toDouble()
                    real[oddIdx] = (evenR - tReal).toFloat()
                    imag[oddIdx] = (evenI - tImag).toFloat()
                    real[evenIdx] = (evenR + tReal).toFloat()
                    imag[evenIdx] = (evenI + tImag).toFloat()

                    val nextWReal = wReal * wStepReal - wImag * wStepImag
                    wImag = wReal * wStepImag + wImag * wStepReal
                    wReal = nextWReal
                }
                start += len
            }
            len = len shl 1
        }
    }

    /**
     * Maps FFT spectrum magnitudes into perceptually spaced logarithmic frequency bands
     * between [minHz] and [maxHz], normalized to [0f, 1f] over [SPECTRUM_FLOOR_DB..0 dBFS].
     * Compensates for single-sided FFT normalization and Hann coherent gain (0.5).
     */
    fun computeLogSpectrumBands(
        real: FloatArray,
        imag: FloatArray,
        sampleRateHz: Int,
        outNormalizedBands: FloatArray,
        minHz: Float = 32f,
        maxHz: Float = 16_000f
    ) {
        val n = real.size
        val bandCount = outNormalizedBands.size
        if (n < 2 || bandCount == 0 || sampleRateHz <= 0) {
            outNormalizedBands.fill(0f)
            return
        }
        val nyquist = sampleRateHz * 0.5f
        val safeMin = minHz.coerceAtLeast(10f)
        val safeMax = maxHz.coerceAtMost(nyquist).coerceAtLeast(safeMin * 1.1f)
        val ratio = (safeMax / safeMin).toDouble()
        val halfBins = n / 2
        // Single-sided FFT peak scaling with Hann window coherent gain (0.5) => 4 / N
        val scale = 4f / n.toFloat()

        for (b in 0 until bandCount) {
            val f0 = (safeMin * ratio.pow(b.toDouble() / bandCount)).toFloat()
            val f1 = (safeMin * ratio.pow((b + 1).toDouble() / bandCount)).toFloat()
            val k0 = ((f0 / sampleRateHz) * n).toInt().coerceIn(1, halfBins - 1)
            val k1 = ((f1 / sampleRateHz) * n).toInt().coerceIn(k0, halfBins - 1)

            var peakMag = 0f
            for (k in k0..k1) {
                val mag = hypot(real[k].toDouble(), imag[k].toDouble()).toFloat() * scale
                if (mag > peakMag) peakMag = mag
            }
            val db = linearToDbfs(peakMag)
            outNormalizedBands[b] = ((db - SPECTRUM_FLOOR_DB) / (-SPECTRUM_FLOOR_DB)).coerceIn(0f, 1f)
        }
    }

    /**
     * Exact closed-form step response of a damped harmonic oscillator:
     * x'' + 2*zeta*omegaN*x' + omegaN^2*x = omegaN^2, with x(0)=0, x'(0)=0.
     */
    fun dampedSpringResponse(
        tSec: Float,
        omegaN: Float = 11.0f,
        zeta: Float = 0.62f
    ): Float {
        if (tSec <= 0f) return 0f
        val z = zeta.toDouble().coerceIn(0.05, 0.999)
        val wn = omegaN.toDouble().coerceAtLeast(0.1)
        val t = tSec.toDouble()
        val sqrtTerm = sqrt(1.0 - z * z)
        val wd = wn * sqrtTerm
        val decay = exp(-z * wn * t)
        val value = 1.0 - decay * (cos(wd * t) + (z / sqrtTerm) * sin(wd * t))
        return value.toFloat()
    }

    /**
     * Frame-rate-independent exponential attack/release ballistics for real-time audio meters:
     * alpha = 1 - exp(-dt / tau).
     */
    fun smoothMeterValue(
        current: Float,
        target: Float,
        dtSec: Float,
        attackTauSec: Float = 0.025f,
        releaseTauSec: Float = 0.180f
    ): Float {
        val dt = dtSec.coerceIn(0f, 0.25f)
        if (dt == 0f) return current
        val tau = if (target >= current) max(attackTauSec, 1e-4f) else max(releaseTauSec, 1e-4f)
        val alpha = (1.0 - exp(-dt.toDouble() / tau.toDouble())).toFloat()
        return current + (target - current) * alpha
    }
}
