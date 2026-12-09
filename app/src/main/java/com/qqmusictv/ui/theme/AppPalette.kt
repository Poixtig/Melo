package com.qqmusictv.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * Browsing surfaces follow the selected appearance and HIG Accessibility settings;
 * artwork and player retain their own colors.
 */
object AppPalette {
    var isDark by mutableStateOf(false)
        private set
    var reduceTransparency by mutableStateOf(false)
        private set

    fun load(context: Context) {
        val sp = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)
        isDark = sp.getBoolean("dark", false)
        reduceTransparency = sp.getBoolean("reduce_transparency", false)
    }

    fun setDark(context: Context, enabled: Boolean) {
        isDark = enabled
        context.getSharedPreferences("appearance", Context.MODE_PRIVATE).edit().putBoolean("dark", enabled).apply()
    }

    fun setReduceTransparency(context: Context, enabled: Boolean) {
        reduceTransparency = enabled
        context.getSharedPreferences("appearance", Context.MODE_PRIVATE).edit().putBoolean("reduce_transparency", enabled).apply()
    }

    fun adaptive(light: Color, dark: Color): Color = if (isDark) dark else light
    val background get() = adaptive(Color.White, Color(0xFF000000))
    val primary get() = adaptive(Color(0xFF1D1D1F), Color(0xFFF5F5F7))
    // WCAG AA (>= 5.6:1 on light surface/selected, >= 8.5:1 on dark surface)
    val secondary get() = adaptive(Color(0xFF5A5A60), Color(0xFFB5B5BC))
    val surface get() = adaptive(Color(0xFFF5F5F7), Color(0xFF161618))
    val selected get() = adaptive(Color(0xFFE8E8ED), Color(0xFF28282C))
    val accent get() = adaptive(Color(0xFF1D1D1F), Color.White)
    fun contentOn(background: Color): Color = if (background.luminance() < 0.4f) Color.White else Color(0xFF1D1D1F)
}
