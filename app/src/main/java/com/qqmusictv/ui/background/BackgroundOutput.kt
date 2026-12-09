package com.qqmusictv.ui.background
import kotlin.math.max
import kotlin.math.roundToInt
internal data class BackgroundOutputSize(val width: Int, val height: Int)
private val isLowHeapDevice: Boolean by lazy {
    Runtime.getRuntime().maxMemory() <= 256L * 1024L * 1024L
}
internal fun backgroundOutputSize(width: Int, height: Int, quality: FluidQuality = FluidQuality.STANDARD): BackgroundOutputSize {
    val w = width.coerceAtLeast(1); val h = height.coerceAtLeast(1)
    val rawCap = quality.maxEdge.coerceAtLeast(1)
    val cap = if (isLowHeapDevice && rawCap > 540) 540 else rawCap
    val scale = minOf(1.0, cap.toDouble() / max(w, h))
    return BackgroundOutputSize((w * scale).roundToInt().coerceAtLeast(1), (h * scale).roundToInt().coerceAtLeast(1))
}
