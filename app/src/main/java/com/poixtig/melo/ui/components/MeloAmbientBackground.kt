package com.poixtig.melo.ui.components

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.poixtig.melo.data.model.AmbientBgMode
import com.poixtig.melo.ui.theme.MeloColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private data class AuroraPalette(
    val primary: Color = Color(0xFF4B1D3F),
    val secondary: Color = Color(0xFF1A2A52),
    val tertiary: Color = Color(0xFF6B1E2E)
)

/**
 * 60fps ultra-lightweight flowing aurora background:
 * - Downsamples artwork to 32x32 once per track change on Dispatchers.Default.
 * - Crossfades 3 extracted colors over 1200ms.
 * - Draws a single-pass GPU Canvas with 4 slowly drifting radial gradient orbs (zero real-time blur).
 */
@Composable
fun MeloAmbientBackground(
    coverUrl: String?,
    mode: AmbientBgMode,
    modifier: Modifier = Modifier
) {
    if (mode == AmbientBgMode.PURE_BLACK) {
        Box(modifier = modifier.fillMaxSize().background(MeloColors.BgDeep))
        return
    }

    val context = LocalContext.current
    var targetPalette by remember { mutableStateOf(AuroraPalette()) }

    LaunchedEffect(coverUrl) {
        if (coverUrl.isNullOrBlank()) {
            targetPalette = AuroraPalette()
            return@LaunchedEffect
        }
        val extracted = withContext(Dispatchers.Default) {
            runCatching {
                val req = ImageRequest.Builder(context)
                    .data(coverUrl)
                    .size(32, 32)
                    .allowHardware(false)
                    .build()
                val res = context.imageLoader.execute(req) as? SuccessResult
                val bmp = (res?.drawable as? BitmapDrawable)?.bitmap
                if (bmp != null) extractAuroraColors(bmp) else AuroraPalette()
            }.getOrDefault(AuroraPalette())
        }
        targetPalette = extracted
    }

    val c1 by animateColorAsState(targetPalette.primary, tween(1200), label = "aurora1")
    val c2 by animateColorAsState(targetPalette.secondary, tween(1200), label = "aurora2")
    val c3 by animateColorAsState(targetPalette.tertiary, tween(1200), label = "aurora3")

    val phase = if (mode == AmbientBgMode.AURORA) {
        val infinite = rememberInfiniteTransition(label = "aurora_drift")
        val anim by infinite.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 22_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "aurora_phase"
        )
        anim
    } else {
        0.6f
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(color = MeloColors.BgDeep)
        val w = size.width
        val h = size.height
        val radiusBig = maxOf(w, h) * 0.68f

        val p1 = Offset(w * (0.28f + 0.14f * cos(phase)), h * (0.30f + 0.12f * sin(phase)))
        val p2 = Offset(w * (0.74f + 0.12f * sin(phase * 0.8f)), h * (0.26f + 0.14f * cos(phase * 0.9f)))
        val p3 = Offset(w * (0.55f + 0.15f * cos(phase * 1.1f + 1.4f)), h * (0.78f + 0.10f * sin(phase)))
        val p4 = Offset(w * (0.18f + 0.10f * sin(phase + 2.2f)), h * (0.74f + 0.12f * cos(phase * 0.7f)))

        drawCircle(
            brush = Brush.radialGradient(listOf(c1.copy(alpha = 0.52f), Color.Transparent), center = p1, radius = radiusBig),
            center = p1,
            radius = radiusBig
        )
        drawCircle(
            brush = Brush.radialGradient(listOf(c2.copy(alpha = 0.48f), Color.Transparent), center = p2, radius = radiusBig * 0.95f),
            center = p2,
            radius = radiusBig * 0.95f
        )
        drawCircle(
            brush = Brush.radialGradient(listOf(c3.copy(alpha = 0.42f), Color.Transparent), center = p3, radius = radiusBig * 0.9f),
            center = p3,
            radius = radiusBig * 0.9f
        )
        drawCircle(
            brush = Brush.radialGradient(listOf(c1.copy(alpha = 0.28f), Color.Transparent), center = p4, radius = radiusBig * 0.75f),
            center = p4,
            radius = radiusBig * 0.75f
        )
        // Subtle vignette to guarantee high lyric & card contrast
        drawRect(color = Color(0x5507080C))
    }
}

private fun extractAuroraColors(bitmap: Bitmap): AuroraPalette {
    val w = bitmap.width.coerceAtLeast(1)
    val h = bitmap.height.coerceAtLeast(1)
    val stepX = (w / 6).coerceAtLeast(1)
    val stepY = (h / 6).coerceAtLeast(1)
    val samples = ArrayList<Color>(36)
    for (y in 0 until h step stepY) {
        for (x in 0 until w step stepX) {
            val px = bitmap.getPixel(x, y)
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF
            val maxC = maxOf(r, g, b)
            val minC = minOf(r, g, b)
            if (maxC > 40 && (maxC - minC) > 18) {
                samples.add(Color(r / 255f, g / 255f, b / 255f, 1f))
            }
        }
    }
    if (samples.isEmpty()) return AuroraPalette()
    val c1 = darkenForAmbient(samples.first())
    val c2 = darkenForAmbient(samples[samples.size / 2])
    val c3 = darkenForAmbient(samples.last())
    return AuroraPalette(c1, c2, c3)
}

private fun darkenForAmbient(c: Color): Color {
    return Color(
        red = (c.red * 0.72f).coerceIn(0.08f, 0.78f),
        green = (c.green * 0.72f).coerceIn(0.08f, 0.78f),
        blue = (c.blue * 0.78f).coerceIn(0.10f, 0.82f),
        alpha = 1f
    )
}
