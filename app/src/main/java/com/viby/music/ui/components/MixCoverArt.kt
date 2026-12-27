package com.viby.music.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.viby.music.R
import com.viby.music.data.model.GeneratedMix
import com.viby.music.data.model.MixStyle
import kotlin.math.PI
import kotlin.math.sin

/**
 * Editorial procedural cover art renderer matching real streaming design patterns:
 *  - Release Radar: dark topographic wave field + sweeping diagonal ribbons masking duotone artwork
 *  - Daily Mix: full-bleed artwork framed by smooth top & bottom organic pastel waves
 *  - Discover Weekly: editorial tilted duotone split + minimal line work + bold typography
 *  - Genre Mix: full-bleed artwork with concentric groove arcs & solid bottom color wave
 */
@Composable
fun MixCoverArt(
    mix: GeneratedMix,
    modifier: Modifier = Modifier,
    showTypography: Boolean = true
) {
    val primary = Color(mix.primaryColorHex)
    val secondary = Color(mix.secondaryColorHex)
    val heroArt = mix.tracks.firstOrNull { it.thumbnailUrl.isNotBlank() }?.thumbnailUrl

    BoxWithConstraints(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(secondary)
    ) {
        val compact = maxWidth < 110.dp
        val brandSize = if (compact) 14.dp else 22.dp
        val pad = if (compact) 7.dp else 11.dp

        when (mix.style) {
            MixStyle.RELEASE_RADAR -> {
                // 1. Dark slate backdrop with dense flowing topographic wave lines
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawRect(color = secondary)
                    val lineCount = if (compact) 18 else 30
                    val waveAmp = size.height * 0.028f
                    val stepX = size.width / 24f
                    val lineColor = Color.White.copy(alpha = 0.08f)
                    for (i in 0 until lineCount) {
                        val baseY = (i.toFloat() / lineCount) * size.height * 1.15f - size.height * 0.05f
                        val path = Path()
                        var x = -stepX
                        var started = false
                        while (x <= size.width + stepX) {
                            val phase = (x / size.width) * 2.4 * PI + i * 0.32
                            val y = baseY + (sin(phase) * waveAmp).toFloat() + (x / size.width) * (size.height * 0.16f)
                            if (!started) {
                                path.moveTo(x, y)
                                started = true
                            } else {
                                path.lineTo(x, y)
                            }
                            x += stepX
                        }
                        drawPath(path, color = lineColor, style = Stroke(width = if (compact) 0.7f else 1.1f))
                    }
                }

                // 2. Hero artwork sliced cleanly inside sweeping diagonal curved bands with warm duotone
                if (heroArt != null) {
                    AsyncImage(
                        model = heroArt,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        colorFilter = ColorFilter.tint(primary, BlendMode.Multiply),
                        modifier = Modifier
                            .fillMaxSize()
                            .drawWithContent {
                                val bands = Path()
                                val w = size.width
                                val h = size.height
                                val ribbons = listOf(
                                    Triple(0.18f, 0.42f, 0.095f),
                                    Triple(0.36f, 0.62f, 0.11f),
                                    Triple(0.56f, 0.80f, 0.105f),
                                    Triple(0.75f, 0.96f, 0.085f)
                                )
                                for ((startX, endY, thickness) in ribbons) {
                                    val t = w * thickness
                                    bands.moveTo(w * startX, -h * 0.08f)
                                    bands.quadraticTo(w * (startX + 0.06f), h * 0.40f, w * 1.06f, h * endY)
                                    bands.lineTo(w * 1.06f, h * endY + t)
                                    bands.quadraticTo(w * (startX + 0.06f) - t * 0.7f, h * 0.40f + t * 0.6f, w * startX - t, -h * 0.08f)
                                    bands.close()
                                }
                                clipPath(bands) {
                                    this@drawWithContent.drawContent()
                                    // Warm screen lift so dark art still glows richly
                                    drawRect(primary.copy(alpha = 0.28f), blendMode = BlendMode.Screen)
                                }
                            }
                    )
                }

                // 3. Bold sweeping accent stripes (top-left & bottom-right)
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val strokeW = w * 0.052f
                    val ribbonBrush = Brush.linearGradient(
                        colors = listOf(primary, Color(0xFFF0983E)),
                        start = Offset(0f, 0f),
                        end = Offset(w, h)
                    )
                    val topLeft1 = Path().apply {
                        moveTo(-w * 0.04f, h * 0.17f)
                        quadraticTo(w * 0.09f, h * 0.28f, w * 0.13f, h * 0.40f)
                    }
                    val topLeft2 = Path().apply {
                        moveTo(w * 0.10f, h * 0.11f)
                        quadraticTo(w * 0.22f, h * 0.24f, w * 0.28f, h * 0.42f)
                    }
                    val bottomRight1 = Path().apply {
                        moveTo(w * 0.62f, h * 0.80f)
                        quadraticTo(w * 0.80f, h * 0.90f, w * 1.04f, h * 0.92f)
                    }
                    val bottomRight2 = Path().apply {
                        moveTo(w * 0.64f, h * 0.95f)
                        quadraticTo(w * 0.78f, h * 1.02f, w * 0.96f, h * 1.05f)
                    }
                    listOf(topLeft1, topLeft2, bottomRight1, bottomRight2).forEach { p ->
                        drawPath(
                            path = p,
                            brush = ribbonBrush,
                            style = Stroke(width = strokeW, cap = StrokeCap.Round)
                        )
                    }
                }

                // Subtle bottom readability gradient for clean typography
                if (showTypography) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colorStops = arrayOf(
                                        0.48f to Color.Transparent,
                                        1.0f to secondary.copy(alpha = 0.88f)
                                    )
                                )
                            )
                    )
                    Text(
                        text = mix.title.replace(" ", "\n"),
                        color = primary,
                        fontSize = if (compact) 11.sp else 20.sp,
                        fontWeight = FontWeight.Black,
                        lineHeight = if (compact) 12.sp else 21.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(pad)
                    )
                }

                // Circular brand mark in top-left accent circle
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(pad)
                        .size(brandSize)
                        .clip(CircleShape)
                        .background(primary),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_logo_fox),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(brandSize * 0.78f).clip(CircleShape)
                    )
                }
            }

            MixStyle.ARTIST_MIX -> {
                // Full-bleed edge-to-edge artwork framed by smooth top & bottom organic waves (Screenshot 4 style!)
                if (heroArt != null) {
                    AsyncImage(
                        model = heroArt,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height

                    // Top sweeping organic pastel blob
                    val topWave = Path().apply {
                        moveTo(0f, 0f)
                        lineTo(w * 0.74f, 0f)
                        cubicTo(
                            w * 0.62f, h * 0.16f,
                            w * 0.34f, h * 0.17f,
                            w * 0.18f, h * 0.08f
                        )
                        cubicTo(
                            w * 0.08f, h * 0.03f,
                            w * 0.02f, h * 0.24f,
                            0f, h * 0.36f
                        )
                        close()
                    }
                    drawPath(topWave, color = primary)

                    // Bottom sweeping organic pastel horizon
                    val bottomWave = Path().apply {
                        moveTo(0f, h * 0.74f)
                        cubicTo(
                            w * 0.28f, h * 0.56f,
                            w * 0.58f, h * 0.68f,
                            w * 0.78f, h * 0.85f
                        )
                        cubicTo(
                            w * 0.88f, h * 0.91f,
                            w * 0.96f, h * 0.86f,
                            w, h * 0.81f
                        )
                        lineTo(w, h)
                        lineTo(0f, h)
                        close()
                    }
                    drawPath(bottomWave, color = primary.copy(alpha = 0.96f))
                }

                // Small dark circular brand mark in top-left wave
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(pad)
                        .size(brandSize)
                        .clip(CircleShape)
                        .background(Color(0xFF0E1211)),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_logo_fox),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(brandSize * 0.78f).clip(CircleShape)
                    )
                }

                if (showTypography) {
                    Text(
                        text = mix.title,
                        color = Color(0xFF0C100F),
                        fontSize = if (compact) 11.sp else 18.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = (-0.4).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = pad, end = pad, bottom = if (compact) 6.dp else 10.dp)
                    )
                }
            }

            MixStyle.DISCOVER_WEEKLY -> {
                // Editorial dark slate canvas + diagonal split artwork + minimal concentric arc
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawRect(color = secondary)
                    val w = size.width
                    val h = size.height
                    val lines = Path().apply {
                        moveTo(0f, h * 0.25f)
                        quadraticTo(w * 0.4f, h * 0.08f, w, h * 0.35f)
                    }
                    drawPath(
                        lines,
                        color = primary.copy(alpha = 0.24f),
                        style = Stroke(width = 1.4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
                    )
                }

                if (heroArt != null) {
                    AsyncImage(
                        model = heroArt,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .drawWithContent {
                                val w = size.width
                                val h = size.height
                                val shape = Path().apply {
                                    moveTo(w * 0.22f, h * 0.14f)
                                    lineTo(w * 0.96f, 0f)
                                    lineTo(w, h * 0.68f)
                                    lineTo(w * 0.28f, h * 0.80f)
                                    close()
                                }
                                clipPath(shape) {
                                    this@drawWithContent.drawContent()
                                }
                            }
                    )
                }

                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val footBar = Path().apply {
                        moveTo(0f, h * 0.72f)
                        quadraticTo(w * 0.42f, h * 0.60f, w, h * 0.78f)
                        lineTo(w, h)
                        lineTo(0f, h)
                        close()
                    }
                    drawPath(footBar, color = primary)
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(pad)
                        .size(brandSize)
                        .clip(CircleShape)
                        .background(primary),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_logo_fox),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(brandSize * 0.78f).clip(CircleShape)
                    )
                }

                if (showTypography) {
                    Text(
                        text = mix.title,
                        color = Color(0xFF101216),
                        fontSize = if (compact) 10.sp else 16.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = (-0.4).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = pad, end = pad, bottom = if (compact) 5.dp else 9.dp)
                    )
                }
            }

            MixStyle.GENRE_MIX -> {
                // Full-bleed artwork with concentric groove arcs + soft muted horizon strip
                if (heroArt != null) {
                    AsyncImage(
                        model = heroArt,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(secondary.copy(alpha = 0.34f))
                )
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val c = Offset(size.width * 0.5f, size.height * 0.42f)
                    listOf(0.24f, 0.36f, 0.48f).forEach { f ->
                        drawCircle(
                            color = primary.copy(alpha = 0.34f),
                            radius = size.minDimension * f,
                            center = c,
                            style = Stroke(width = if (compact) 1f else 1.5f)
                        )
                    }
                    val horizon = Path().apply {
                        moveTo(0f, size.height * 0.76f)
                        quadraticTo(size.width * 0.5f, size.height * 0.64f, size.width, size.height * 0.76f)
                        lineTo(size.width, size.height)
                        lineTo(0f, size.height)
                        close()
                    }
                    drawPath(horizon, color = primary)
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(pad)
                        .size(brandSize)
                        .clip(CircleShape)
                        .background(Color(0xFF0E1211)),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_logo_fox),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(brandSize * 0.78f).clip(CircleShape)
                    )
                }

                if (showTypography) {
                    Text(
                        text = mix.title,
                        color = Color(0xFF0D100F),
                        fontSize = if (compact) 10.sp else 15.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = (-0.3).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = pad, end = pad, bottom = if (compact) 5.dp else 9.dp)
                    )
                }
            }
        }
    }
}
