package com.viby.music.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class VibyWidthClass {
    COMPACT,  // Phones (< 600dp)
    MEDIUM,   // Foldables / Small tablets / Landscape phones (600dp..839dp)
    EXPANDED  // Tablets / Desktop / ChromeOS (>= 840dp)
}

data class VibyLayoutInfo(
    val widthClass: VibyWidthClass = VibyWidthClass.COMPACT,
    val screenWidth: Dp = 360.dp,
    val screenHeight: Dp = 800.dp
) {
    val useNavRail: Boolean
        get() = widthClass != VibyWidthClass.COMPACT

    val quickAccessColumns: Int
        get() = when (widthClass) {
            VibyWidthClass.COMPACT -> 2
            VibyWidthClass.MEDIUM -> 3
            VibyWidthClass.EXPANDED -> 4
        }

    val contentMaxWidth: Dp
        get() = when (widthClass) {
            VibyWidthClass.COMPACT -> Dp.Unspecified
            VibyWidthClass.MEDIUM -> 820.dp
            VibyWidthClass.EXPANDED -> 1120.dp
        }
}

val LocalVibyLayout = staticCompositionLocalOf { VibyLayoutInfo() }

@Composable
fun vibyLayout(): VibyLayoutInfo = LocalVibyLayout.current

fun classifyWidth(widthDp: Dp): VibyWidthClass = when {
    widthDp >= 840.dp -> VibyWidthClass.EXPANDED
    widthDp >= 600.dp -> VibyWidthClass.MEDIUM
    else -> VibyWidthClass.COMPACT
}
