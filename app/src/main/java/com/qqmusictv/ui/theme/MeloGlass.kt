package com.qqmusictv.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * Shared zero-blur Apple Music Liquid Glass visual tokens.
 * Uses GPU-cheap translucent vertical gradients + top-lit specular rims instead of real-time blur,
 * preventing HDR white bloom on Mini LED TVs and preserving 60fps on 32-bit Mali-G52.
 */
object MeloGlass {
    fun dialogFill(): Brush = if (AppPalette.isDark) {
        Brush.verticalGradient(listOf(Color(0xEB22242B), Color(0xF214151A)))
    } else {
        Brush.verticalGradient(listOf(Color(0xF5F7F7FA), Color(0xF8ECECF0)))
    }

    fun dialogRim(): Brush = if (AppPalette.isDark) {
        Brush.verticalGradient(listOf(Color(0x4DFFFFFF), Color(0x14FFFFFF)))
    } else {
        Brush.verticalGradient(listOf(Color(0x22000000), Color(0x0D000000)))
    }

    fun cardRim(): Brush = if (AppPalette.isDark) {
        Brush.verticalGradient(listOf(Color(0x24FFFFFF), Color(0x0AFFFFFF)))
    } else {
        Brush.verticalGradient(listOf(Color(0x14000000), Color(0x08000000)))
    }

    fun buttonUnfocusedFill(): Brush = if (AppPalette.isDark) {
        Brush.verticalGradient(listOf(Color(0x20FFFFFF), Color(0x12FFFFFF)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFFEAEAEF), Color(0xFFE0E0E6)))
    }

    fun buttonUnfocusedRim(): Brush = if (AppPalette.isDark) {
        Brush.verticalGradient(listOf(Color(0x30FFFFFF), Color(0x10FFFFFF)))
    } else {
        Brush.verticalGradient(listOf(Color(0x1C000000), Color(0x0C000000)))
    }

    fun buttonFocusedFill(): Brush = if (AppPalette.isDark) {
        Brush.verticalGradient(listOf(Color(0x45FFFFFF), Color(0x24FFFFFF)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFF2C2C2E), Color(0xFF1C1C1E)))
    }

    fun buttonFocusedRim(): Brush = if (AppPalette.isDark) {
        Brush.verticalGradient(listOf(Color(0x88FFFFFF), Color(0x28FFFFFF)))
    } else {
        Brush.verticalGradient(listOf(Color(0x44FFFFFF), Color(0x18FFFFFF)))
    }

    fun dangerUnfocusedFill(): Brush = if (AppPalette.isDark) {
        Brush.verticalGradient(listOf(Color(0x2EFFFFFF), Color(0x18FFFFFF)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFF2C2C2E), Color(0xFF1C1C1E)))
    }

    fun dangerUnfocusedRim(): Brush = if (AppPalette.isDark) {
        Brush.verticalGradient(listOf(Color(0x4DFFFFFF), Color(0x18FFFFFF)))
    } else {
        Brush.verticalGradient(listOf(Color(0x33FFFFFF), Color(0x14FFFFFF)))
    }

    fun dangerFocusedFill(): Brush = if (AppPalette.isDark) {
        Brush.verticalGradient(listOf(Color(0xF2FFFFFF), Color(0xDCE5E5EA)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFF141416), Color(0xFF000000)))
    }

    fun dangerFocusedRim(): Brush = if (AppPalette.isDark) {
        Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0x70FFFFFF)))
    } else {
        Brush.verticalGradient(listOf(Color(0x66FFFFFF), Color(0x22FFFFFF)))
    }

    fun rowFocusedFill(): Brush = if (AppPalette.isDark) {
        Brush.verticalGradient(listOf(Color(0x2CFFFFFF), Color(0x16FFFFFF)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFFE8E8ED), Color(0xFFDFDFE6)))
    }

    fun rowFocusedRim(): Brush = if (AppPalette.isDark) {
        Brush.verticalGradient(listOf(Color(0x52FFFFFF), Color(0x16FFFFFF)))
    } else {
        Brush.verticalGradient(listOf(Color(0x22000000), Color(0x0E000000)))
    }

    fun sidebarSelectedFill(): Brush = if (AppPalette.isDark) {
        Brush.verticalGradient(listOf(Color(0x2CFFFFFF), Color(0x16FFFFFF)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFFE8E8ED), Color(0xFFDFDFE6)))
    }

    fun sidebarSelectedRim(): Brush = if (AppPalette.isDark) {
        Brush.verticalGradient(listOf(Color(0x52FFFFFF), Color(0x16FFFFFF)))
    } else {
        Brush.verticalGradient(listOf(Color(0x22000000), Color(0x10000000)))
    }

    fun topNavPillFill(): Brush = if (AppPalette.isDark) {
        Brush.verticalGradient(listOf(Color(0x42FFFFFF), Color(0x22FFFFFF)))
    } else {
        Brush.verticalGradient(listOf(Color(0xF5FFFFFF), Color(0xE8F2F2F7)))
    }

    fun topNavPillRim(): Brush = if (AppPalette.isDark) {
        Brush.verticalGradient(listOf(Color(0x80FFFFFF), Color(0x24FFFFFF)))
    } else {
        Brush.verticalGradient(listOf(Color(0x36000000), Color(0x12000000)))
    }

    val toastScrim: Color = Color(0x52000000)

    val toastGlassFill: Brush = Brush.verticalGradient(
        listOf(Color(0x38FFFFFF), Color(0x1AFFFFFF))
    )

    val toastGlassRim: Brush = Brush.verticalGradient(
        listOf(Color(0x66FFFFFF), Color(0x1EFFFFFF))
    )
}
