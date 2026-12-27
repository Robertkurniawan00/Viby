package com.viby.music.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.viby.music.data.model.AccentPreset

object VibyColors {
    val PitchBlack = Color(0xFF000000)      // Pure AMOLED pixel-off black
    val ElevatedSurface = Color(0xFF0A0B0A) // Subtle charcoal-sage layer
    val CardSurface = Color(0xFF131614)     // Matched to fox logo dark surface
    val Hairline = Color(0xFF202522)        // Crisp muted divider
    val TextPrimary = Color(0xFFF2F4F2)     // Soft bone white (reduces OLED halation)
    val TextSecondary = Color(0xFF8E9691)   // Editorial sage-gray
    val TextMuted = Color(0xFF565E59)
    val Danger = Color(0xFFC95B55)          // Muted terracotta red
}

val LocalVibyAccent = staticCompositionLocalOf { Color(AccentPreset.SAGE.argb) }

@Composable
fun vibyAccent(): Color = LocalVibyAccent.current

private val VibyTypography = Typography(
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        letterSpacing = (-0.5).sp,
        color = VibyColors.TextPrimary
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        letterSpacing = (-0.3).sp,
        color = VibyColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        color = VibyColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        color = VibyColors.TextSecondary
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 0.6.sp,
        color = VibyColors.TextSecondary
    )
)

@Composable
fun VibyAmoledTheme(
    accentPreset: AccentPreset = AccentPreset.SAGE,
    content: @Composable () -> Unit
) {
    val accent = Color(accentPreset.argb)
    val colorScheme = darkColorScheme(
        primary = accent,
        onPrimary = VibyColors.PitchBlack,
        secondary = VibyColors.TextPrimary,
        onSecondary = VibyColors.PitchBlack,
        background = VibyColors.PitchBlack,
        onBackground = VibyColors.TextPrimary,
        surface = VibyColors.ElevatedSurface,
        onSurface = VibyColors.TextPrimary,
        surfaceVariant = VibyColors.CardSurface,
        onSurfaceVariant = VibyColors.TextSecondary,
        outline = VibyColors.Hairline,
        error = VibyColors.Danger
    )

    CompositionLocalProvider(LocalVibyAccent provides accent) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = VibyTypography,
            content = content
        )
    }
}
