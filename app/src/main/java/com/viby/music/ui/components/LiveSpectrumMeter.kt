package com.viby.music.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.viby.music.player.AudioDspMath
import com.viby.music.player.LiveAudioTelemetry
import com.viby.music.player.VibyAudioProcessor
import com.viby.music.ui.theme.VibyColors
import com.viby.music.ui.theme.vibyAccent
import com.viby.music.ui.util.formatDbfs
import kotlinx.coroutines.delay

/**
 * Minimal borderless real-time Cooley-Tukey Radix-2 FFT spectrum strip
 * driven exclusively by decoded PCM samples from [VibyAudioProcessor].
 * Suspends completely when paused.
 */
@Composable
fun LiveSpectrumMeter(
    audioProcessor: VibyAudioProcessor,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    bandCount: Int = 28
) {
    val accent = vibyAccent()
    val hannWindow = remember { AudioDspMath.hannWindow(VibyAudioProcessor.FFT_SIZE) }
    val pcmBuffer = remember { FloatArray(VibyAudioProcessor.FFT_SIZE) }
    val imagBuffer = remember { FloatArray(VibyAudioProcessor.FFT_SIZE) }
    val rawBands = remember(bandCount) { FloatArray(bandCount) }
    val smoothedBands = remember(bandCount) { FloatArray(bandCount) }
    var telemetry by remember { mutableStateOf(LiveAudioTelemetry()) }
    var frameTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(isPlaying, audioProcessor, bandCount) {
        if (!isPlaying) {
            smoothedBands.fill(0f)
            telemetry = audioProcessor.telemetry
            frameTick += 1
            return@LaunchedEffect
        }
        var lastNs = System.nanoTime()
        while (true) {
            val nowNs = System.nanoTime()
            val dtSec = ((nowNs - lastNs) / 1_000_000_000.0).toFloat().coerceIn(0.008f, 0.1f)
            lastNs = nowNs

            val snap = audioProcessor.telemetry
            audioProcessor.copyFftSnapshot(pcmBuffer)
            for (i in 0 until VibyAudioProcessor.FFT_SIZE) {
                pcmBuffer[i] *= hannWindow[i]
                imagBuffer[i] = 0f
            }
            AudioDspMath.fftRadix2(pcmBuffer, imagBuffer)
            AudioDspMath.computeLogSpectrumBands(
                real = pcmBuffer,
                imag = imagBuffer,
                sampleRateHz = snap.sampleRateHz,
                outNormalizedBands = rawBands,
                minHz = 32f,
                maxHz = 16_000f
            )
            for (b in 0 until bandCount) {
                smoothedBands[b] = AudioDspMath.smoothMeterValue(
                    current = smoothedBands[b],
                    target = rawBands[b],
                    dtSec = dtSec,
                    attackTauSec = 0.022f,
                    releaseTauSec = 0.165f
                )
            }
            telemetry = snap
            frameTick += 1
            delay(33L)
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
        ) {
            @Suppress("UNUSED_EXPRESSION")
            frameTick
            val gapPx = 3.5.dp.toPx()
            val barWidth = ((size.width - gapPx * (bandCount - 1)) / bandCount).coerceAtLeast(1.5f)
            val radius = CornerRadius(2.dp.toPx(), 2.dp.toPx())

            for (i in 0 until bandCount) {
                val level = smoothedBands[i].coerceIn(0f, 1f)
                val barHeight = (size.height * level).coerceAtLeast(1.5.dp.toPx())
                val left = i * (barWidth + gapPx)
                val top = size.height - barHeight
                val alpha = if (isPlaying) 0.22f + 0.68f * level else 0.18f
                drawRoundRect(
                    color = accent.copy(alpha = alpha),
                    topLeft = Offset(left, top),
                    size = Size(barWidth, barHeight),
                    cornerRadius = radius
                )
            }
        }
        if (isPlaying && telemetry.rmsDbfs > -90f) {
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "RMS ${formatDbfs(telemetry.rmsDbfs)}  ·  Peak ${formatDbfs(telemetry.peakDbfs)}  ·  DR ${formatDbfs(telemetry.crestFactorDb)}",
                    color = VibyColors.TextMuted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.3.sp
                )
            }
        }
    }
}
