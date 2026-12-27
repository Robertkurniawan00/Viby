package com.viby.music.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

data class LiveAudioTelemetry(
    val rmsDbfs: Float = AudioDspMath.MIN_DBFS,
    val peakDbfs: Float = AudioDspMath.MIN_DBFS,
    val crestFactorDb: Float = 0f,
    val sampleRateHz: Int = 48_000,
    val channelCount: Int = 2,
    val isFloatInput: Boolean = false
)

/**
 * Real-time, allocation-free Media3 PCM AudioProcessor implementing:
 *  - 20 Hz Butterworth 2nd-order High-Pass Filter (Direct Form II Transposed) for DC/rumble removal
 *  - Bauer stereophonic-to-binaural (BS2B) RC low-pass headphone crossfeed (700 Hz shadow filter)
 *  - C^1-continuous tanh soft-knee peak limiter (linear below 0.85, strictly bounded below 1.0)
 *  - True RMS/Peak dBFS + Crest Factor metering & 512-sample circular PCM buffer for live FFT
 */
@OptIn(UnstableApi::class)
class VibyAudioProcessor : BaseAudioProcessor() {

    @Volatile
    var crossfeedEnabled: Boolean = false

    @Volatile
    var softLimiterEnabled: Boolean = true

    @Volatile
    var telemetry: LiveAudioTelemetry = LiveAudioTelemetry()
        private set

    private var biquadCoeffs = AudioDspMath.BiquadCoeffs(1.0, 0.0, 0.0, 0.0, 0.0)
    private var z1 = DoubleArray(8)
    private var z2 = DoubleArray(8)

    private var crossAlpha = 0f
    private var lpLeft = 0f
    private var lpRight = 0f

    // Metering accumulators (audio thread only)
    private var meterSumSq = 0.0
    private var meterPeak = 0f
    private var meterFrames = 0
    private var meterWindowFrames = 2400

    // Fixed 512-sample mono circular buffer for live FFT (single writer, best-effort reader)
    private val pcmRing = FloatArray(FFT_SIZE)
    @Volatile
    private var ringWriteIndex = 0
    @Volatile
    private var activeSampleRateHz = 48_000

    fun copyFftSnapshot(outBuffer: FloatArray) {
        val len = minOf(outBuffer.size, FFT_SIZE)
        val writeIdx = ringWriteIndex
        val start = (writeIdx - len + FFT_SIZE) % FFT_SIZE
        for (i in 0 until len) {
            outBuffer[i] = pcmRing[(start + i) % FFT_SIZE]
        }
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val enc = inputAudioFormat.encoding
        if (enc != C.ENCODING_PCM_16BIT && enc != C.ENCODING_PCM_FLOAT) {
            return AudioFormat.NOT_SET
        }
        if (inputAudioFormat.channelCount <= 0 || inputAudioFormat.sampleRate <= 0) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }
        updateDspCoefficients(inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val channels = inputAudioFormat.channelCount
        val isFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val bytesPerSample = if (isFloat) 4 else 2
        val frameBytes = channels * bytesPerSample
        val frameCount = remaining / frameBytes
        if (frameCount <= 0) return

        val outBytes = frameCount * frameBytes
        val out = replaceOutputBuffer(outBytes).order(ByteOrder.LITTLE_ENDIAN)
        val inp = inputBuffer.slice().order(ByteOrder.LITTLE_ENDIAN)

        val useCrossfeed = crossfeedEnabled && channels == 2
        val useLimiter = softLimiterEnabled
        val c = biquadCoeffs
        val alpha = crossAlpha
        val oneMinusAlpha = 1f - alpha

        var f = 0
        while (f < frameCount) {
            var monoSum = 0f

            if (channels == 2) {
                val rawL = readSample(inp, isFloat)
                val rawR = readSample(inp, isFloat)

                var l = applyHighPass(rawL, 0, c)
                var r = applyHighPass(rawR, 1, c)

                if (useCrossfeed) {
                    // Bauer BS2B 1st-order RC low-pass acoustic shadow filter
                    lpLeft = alpha * lpLeft + oneMinusAlpha * l
                    lpRight = alpha * lpRight + oneMinusAlpha * r
                    val fedL = CROSSFEED_DIRECT * l + CROSSFEED_CROSS * lpRight
                    val fedR = CROSSFEED_DIRECT * r + CROSSFEED_CROSS * lpLeft
                    l = fedL
                    r = fedR
                }

                if (useLimiter) {
                    l = AudioDspMath.softLimitSample(l)
                    r = AudioDspMath.softLimitSample(r)
                }

                writeSample(out, l, isFloat)
                writeSample(out, r, isFloat)
                monoSum = 0.5f * (l + r)
            } else {
                for (ch in 0 until channels) {
                    var s = readSample(inp, isFloat)
                    if (ch < z1.size) {
                        s = applyHighPass(s, ch, c)
                    }
                    if (useLimiter) {
                        s = AudioDspMath.softLimitSample(s)
                    }
                    writeSample(out, s, isFloat)
                    monoSum += s
                }
                monoSum /= channels.toFloat()
            }

            // Record sample into lock-free ring buffer for live FFT
            val wIdx = ringWriteIndex
            pcmRing[wIdx] = monoSum
            ringWriteIndex = (wIdx + 1) and FFT_MASK

            // Accumulate true RMS & Peak metering
            val absMono = abs(monoSum)
            if (absMono > meterPeak) meterPeak = absMono
            meterSumSq += monoSum.toDouble() * monoSum.toDouble()
            meterFrames += 1

            if (meterFrames >= meterWindowFrames) {
                val rms = sqrt(meterSumSq / meterFrames.toDouble()).toFloat()
                val rmsDb = AudioDspMath.linearToDbfs(rms)
                val peakDb = AudioDspMath.linearToDbfs(meterPeak)
                val crest = max(0f, peakDb - rmsDb)
                telemetry = LiveAudioTelemetry(
                    rmsDbfs = rmsDb,
                    peakDbfs = peakDb,
                    crestFactorDb = crest,
                    sampleRateHz = activeSampleRateHz,
                    channelCount = channels,
                    isFloatInput = isFloat
                )
                meterSumSq = 0.0
                meterPeak = 0f
                meterFrames = 0
            }

            f += 1
        }

        inputBuffer.position(inputBuffer.position() + outBytes)
        out.flip()
    }

    override fun onFlush() {
        resetStates()
    }

    override fun onReset() {
        resetStates()
    }

    private fun updateDspCoefficients(sampleRate: Int, channels: Int) {
        activeSampleRateHz = sampleRate
        if (channels > z1.size) {
            z1 = DoubleArray(channels)
            z2 = DoubleArray(channels)
        }
        biquadCoeffs = AudioDspMath.computeHighPassBiquad(
            cutoffHz = AudioDspMath.DC_BLOCK_HIGHPASS_HZ,
            q = AudioDspMath.BUTTERWORTH_Q,
            sampleRateHz = sampleRate.toDouble()
        )
        crossAlpha = AudioDspMath.lowPassAlpha(
            cutoffHz = AudioDspMath.BS2B_CROSSFEED_CUTOFF_HZ,
            sampleRateHz = sampleRate.toDouble()
        )
        meterWindowFrames = (sampleRate / 20).coerceIn(512, 4800) // ~50 ms window
        resetStates()
    }

    private fun resetStates() {
        z1.fill(0.0)
        z2.fill(0.0)
        lpLeft = 0f
        lpRight = 0f
        meterSumSq = 0.0
        meterPeak = 0f
        meterFrames = 0
        pcmRing.fill(0f)
        ringWriteIndex = 0
        telemetry = LiveAudioTelemetry(
            sampleRateHz = activeSampleRateHz,
            channelCount = inputAudioFormat.channelCount.takeIf { it > 0 } ?: 2,
            isFloatInput = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        )
    }

    private fun applyHighPass(sample: Float, ch: Int, c: AudioDspMath.BiquadCoeffs): Float {
        val x = sample.toDouble()
        val y = c.b0 * x + z1[ch]
        val nextZ1 = c.b1 * x - c.a1 * y + z2[ch]
        val nextZ2 = c.b2 * x - c.a2 * y
        z1[ch] = if (abs(nextZ1) < 1e-18) 0.0 else nextZ1
        z2[ch] = if (abs(nextZ2) < 1e-18) 0.0 else nextZ2
        return y.toFloat()
    }

    private fun readSample(buf: ByteBuffer, isFloat: Boolean): Float {
        return if (isFloat) {
            val v = buf.float
            if (v.isFinite()) v else 0f
        } else {
            buf.short.toFloat() / 32768f
        }
    }

    private fun writeSample(buf: ByteBuffer, sample: Float, isFloat: Boolean) {
        if (isFloat) {
            buf.putFloat(sample.coerceIn(-1f, 1f))
        } else {
            val pcm16 = (sample * 32767f).toInt().coerceIn(-32768, 32767)
            buf.putShort(pcm16.toShort())
        }
    }

    companion object {
        const val FFT_SIZE = 512
        private const val FFT_MASK = FFT_SIZE - 1
        private const val CROSSFEED_DIRECT = 0.78f
        private const val CROSSFEED_CROSS = 0.26f
    }
}
