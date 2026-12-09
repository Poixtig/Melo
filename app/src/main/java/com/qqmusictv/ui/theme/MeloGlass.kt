package com.qqmusictv.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor

/**
 * Apple HIG Liquid Glass & Accessibility visual tokens:
 * - Floating Functional Layer (dialogs, toasts, top nav capsule) uses Liquid Glass when
 *   Reduce Transparency is off, and degrades to high-opacity solid surfaces when enabled.
 * - Inner controls (buttons, focused rows, sidebar items, active nav pills) use solid matte
 *   fills instead of secondary translucent glass gradients, preventing Glass-on-Glass stacking
 *   and guaranteeing WCAG AA (>= 4.5:1) text contrast on Mini LED TVs.
 */
object MeloGlass {
    fun dialogFill(): Brush = if (AppPalette.reduceTransparency) {
        SolidColor(if (AppPalette.isDark) Color(0xFF16171C) else Color(0xFFF6F6F9))
    } else if (AppPalette.isDark) {
        Brush.verticalGradient(listOf(Color(0xEB22242B), Color(0xF214151A)))
    } else {
        Brush.verticalGradient(listOf(Color(0xF5F7F7FA), Color(0xF8ECECF0)))
    }

    fun dialogRim(): Brush = if (AppPalette.reduceTransparency) {
        SolidColor(if (AppPalette.isDark) Color(0x38FFFFFF) else Color(0x28000000))
    } else if (AppPalette.isDark) {
        Brush.verticalGradient(listOf(Color(0x4DFFFFFF), Color(0x14FFFFFF)))
    } else {
        Brush.verticalGradient(listOf(Color(0x22000000), Color(0x0D000000)))
    }

    fun cardRim(): Brush = if (AppPalette.isDark) {
        SolidColor(Color(0x1EFFFFFF))
    } else {
        SolidColor(Color(0x14000000))
    }

    // Inner controls inside dialogs/content: solid matte fills (zero glass-on-glass)
    fun buttonUnfocusedFill(): Brush = if (AppPalette.isDark) {
        SolidColor(Color(0xFF262832))
    } else {
        SolidColor(Color(0xFFE5E5EC))
    }

    fun buttonUnfocusedRim(): Brush = if (AppPalette.isDark) {
        SolidColor(Color(0x26FFFFFF))
    } else {
        SolidColor(Color(0x1A000000))
    }

    fun buttonFocusedFill(): Brush = if (AppPalette.isDark) {
        SolidColor(Color(0xFF3C404E))
    } else {
        SolidColor(Color(0xFF1C1C1E))
    }

    fun buttonFocusedRim(): Brush = if (AppPalette.isDark) {
        SolidColor(Color(0x99FFFFFF))
    } else {
        SolidColor(Color(0x33FFFFFF))
    }

    fun dangerUnfocusedFill(): Brush = if (AppPalette.isDark) {
        SolidColor(Color(0xFF2F323E))
    } else {
        SolidColor(Color(0xFF2C2C2E))
    }

    fun dangerUnfocusedRim(): Brush = if (AppPalette.isDark) {
        SolidColor(Color(0x3DFFFFFF))
    } else {
        SolidColor(Color(0x26FFFFFF))
    }

    fun dangerFocusedFill(): Brush = if (AppPalette.isDark) {
        SolidColor(Color(0xFFF2F2F7))
    } else {
        SolidColor(Color(0xFF0A0A0C))
    }

    fun dangerFocusedRim(): Brush = if (AppPalette.isDark) {
        SolidColor(Color(0xFFFFFFFF))
    } else {
        SolidColor(Color(0x55FFFFFF))
    }

    fun rowFocusedFill(): Brush = if (AppPalette.isDark) {
        SolidColor(Color(0xFF262832))
    } else {
        SolidColor(Color(0xFFE4E4EB))
    }

    fun rowFocusedRim(): Brush = if (AppPalette.isDark) {
        SolidColor(Color(0x52FFFFFF))
    } else {
        SolidColor(Color(0x22000000))
    }

    fun sidebarSelectedFill(): Brush = if (AppPalette.isDark) {
        SolidColor(Color(0xFF262832))
    } else {
        SolidColor(Color(0xFFE4E4EB))
    }

    fun sidebarSelectedRim(): Brush = if (AppPalette.isDark) {
        SolidColor(Color(0x52FFFFFF))
    } else {
        SolidColor(Color(0x22000000))
    }

    // Active tab pill inside TopNavBar glass capsule: crisp solid fill (zero glass-on-glass)
    fun topNavPillFill(): Brush = if (AppPalette.isDark) {
        SolidColor(Color(0xFF3A3D4A))
    } else {
        SolidColor(Color(0xFFFFFFFF))
    }

    fun topNavPillRim(): Brush = if (AppPalette.isDark) {
        SolidColor(Color(0x40FFFFFF))
    } else {
        SolidColor(Color(0x1F000000))
    }

    // High-contrast toast scrim & surface over dynamic album art (>= 4.5:1 WCAG AA)
    val toastScrim: Color
        get() = if (AppPalette.reduceTransparency) Color(0xE6000000) else Color(0xB8000000)

    val toastGlassFill: Brush
        get() = if (AppPalette.reduceTransparency) {
            SolidColor(Color(0xFF1A1C24))
        } else {
            Brush.verticalGradient(listOf(Color(0xE0242733), Color(0xEC161822)))
        }

    val toastGlassRim: Brush
        get() = if (AppPalette.reduceTransparency) {
            SolidColor(Color(0x38FFFFFF))
        } else {
            Brush.verticalGradient(listOf(Color(0x66FFFFFF), Color(0x1EFFFFFF)))
        }
}
