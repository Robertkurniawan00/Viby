package com.viby.music.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.viby.music.R
import com.viby.music.player.AudioDspMath
import com.viby.music.ui.theme.VibyColors

/**
 * Physics-driven cold-start splash overlay matching the native windowBackground (#121715):
 *  - Logo entrance obeys exact underdamped harmonic oscillator step response x(t).
 *  - Concentric acoustic rings propagate at constant wave speed r(t) = r0 + c*t
 *    with inverse-distance attenuation alpha ~ 1 / (r / r0).
 */
@Composable
fun SplashOverlay(
    onFinished: () -> Unit
) {
    val bgColor = colorResource(id = R.color.viby_logo_bg)
    val waveTint = Color(0xFF7FA692) // Sage hue matching the fox logo
    var elapsedSec by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        val startNanos = withFrameNanos { it }
        val totalDurationSec = 1.15f
        while (elapsedSec < totalDurationSec) {
            withFrameNanos { frameNanos ->
                elapsedSec = ((frameNanos - startNanos) / 1_000_000_000.0).toFloat()
            }
        }
        onFinished()
    }

    val springProgress = AudioDspMath.dampedSpringResponse(
        tSec = elapsedSec,
        omegaN = 10.5f,
        zeta = 0.62f
    )
    val logoScale = 0.78f + 0.22f * springProgress
    val logoAlpha = (elapsedSec / 0.22f).coerceIn(0f, 1f)
    val fadeOutAlpha = if (elapsedSec > 0.85f) {
        (1f - (elapsedSec - 0.85f) / 0.30f).coerceIn(0f, 1f)
    } else {
        1f
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = fadeOutAlpha }
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        // Propagating acoustic waves (constant speed c, inverse-distance amplitude falloff 1/r)
        Canvas(modifier = Modifier.size(300.dp)) {
            val baseRadius = size.minDimension * 0.24f
            val waveSpeed = size.minDimension * 0.28f
            val maxRadius = size.minDimension * 0.50f
            for (k in 0..2) {
                val tLocal = elapsedSec - k * 0.16f
                if (tLocal <= 0f) continue
                val r = baseRadius + waveSpeed * tLocal
                if (r > maxRadius) continue
                val attenuation = (baseRadius / r).coerceIn(0f, 1f)
                val edgeFade = (1f - (r - baseRadius) / (maxRadius - baseRadius)).coerceIn(0f, 1f)
                drawCircle(
                    color = waveTint.copy(alpha = 0.30f * attenuation * edgeFade),
                    radius = r,
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.graphicsLayer {
                scaleX = logoScale
                scaleY = logoScale
                alpha = logoAlpha
            }
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_logo_fox),
                contentDescription = "Viby Logo",
                modifier = Modifier.size(188.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "VIBY",
                color = VibyColors.TextPrimary.copy(alpha = 0.92f),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 4.sp
            )
        }
    }
}
