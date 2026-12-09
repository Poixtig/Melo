package com.qqmusictv.data.netease

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

/**
 * Lightweight, thread-safe registry of the actual audio quality resolved per songId
 * (e.g., "Hi-Res", "SQ", "HQ", "128k"), used for the minimal monochrome badge on PlayerScreen.
 */
object AudioQualityTracker {
    private val map = ConcurrentHashMap<String, String>()
    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    fun record(songId: String, badge: String) {
        if (songId.isBlank() || badge.isBlank()) return
        if (map.size > 120) map.clear()
        val prev = map.put(songId, badge)
        if (prev != badge) _revision.value = _revision.value + 1
    }

    fun get(songId: String): String? {
        if (songId.isBlank()) return null
        return map[songId] ?: map[songId.removePrefix("ncm_")] ?: map["ncm_$songId"]
    }
}
