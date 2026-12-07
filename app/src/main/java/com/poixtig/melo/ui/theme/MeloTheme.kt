package com.poixtig.melo.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object MeloColors {
    val BgDeep = Color(0xFF090A0E)
    val SurfaceCard = Color(0xFF151822)
    val SurfaceGlass = Color(0xCC1B1E2B)
    val SurfaceElevated = Color(0xFF232838)
    val Accent = Color(0xFFFA2D48)
    val AccentSoft = Color(0x33FA2D48)
    val TextPrimary = Color(0xFFF7F8FC)
    val TextSecondary = Color(0xFFA7AEC2)
    val TextMuted = Color(0xFF6D748A)
    val FocusBorder = Color(0xF2FFFFFF)
    val Success = Color(0xFF34D399)
    val Warning = Color(0xFFFBBF24)
    val Danger = Color(0xFFF87171)
}

private val MeloDarkScheme = darkColorScheme(
    primary = MeloColors.Accent,
    onPrimary = Color.White,
    background = MeloColors.BgDeep,
    onBackground = MeloColors.TextPrimary,
    surface = MeloColors.SurfaceCard,
    onSurface = MeloColors.TextPrimary,
    surfaceVariant = MeloColors.SurfaceElevated,
    onSurfaceVariant = MeloColors.TextSecondary
)

@Composable
fun MeloTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MeloDarkScheme,
        content = content
    )
}
