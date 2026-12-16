package com.qqmusictv.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

val QQGreen    = Color(0xFFF5F5F7)
val DeepBlack   = Color(0xFF0D0F14)
val SurfaceDark = Color(0xFF16181F)
val OnSurface   = Color(0xFFE5E5E7)
val SubtleGray  = Color(0xFF8E8E93)

@Composable
fun QQMusicTvTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary          = QQGreen,
            onPrimary        = Color(0xFFE6E8EC),
            primaryContainer = QQGreen.copy(alpha = 0.15f),
            secondary        = Color(0xFF1D1D1F),
            onSecondary      = OnSurface,
            background       = DeepBlack,
            surface          = SurfaceDark,
            onSurface        = OnSurface,
            onSurfaceVariant = SubtleGray,
            error            = Color(0xFFF59E0B),
        ),
        content = content,
    )
}
