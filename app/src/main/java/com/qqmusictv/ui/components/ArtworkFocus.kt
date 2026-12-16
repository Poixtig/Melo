package com.qqmusictv.ui.components

import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ExperimentalTvMaterial3Api

/** A card scales on focus; explicitly marked artwork draws a hardware-accelerated native focus rim. */
internal val LocalArtworkFocused = compositionLocalOf { false }
internal val LocalArtworkBorderHost = compositionLocalOf<ArtworkBorderHost?> { null }

/**
 * Retained for source compatibility with TouchComponents; border rendering moved directly into
 * [focusedArtworkBorder] using Compose's native RRect/Circle border path to avoid per-frame
 * Outline.Generic(Path) tessellation on Mali-G52 MC1.
 */
internal class ArtworkBorderHost {
    fun surfacePlaced(coordinates: LayoutCoordinates) = Unit
    fun artworkPlaced(shape: Shape, coordinates: LayoutCoordinates) = Unit
}

@OptIn(ExperimentalTvMaterial3Api::class)
internal fun ArtworkBorderHost.border(focused: Boolean): Border? = null

@Composable
internal fun Modifier.focusedArtworkBorder(shape: Shape): Modifier {
    if (!LocalArtworkFocused.current) return this
    val rimColor = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFF2C2C32), Color(0xFFDCE0E8))
    return this.border(2.5.dp, rimColor, shape)
}
