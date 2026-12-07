package com.qqmusictv.data.qq

import com.qqmusictv.data.netease.NeteaseEngine
import com.qqmusictv.data.network.LyricLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class QQLyricsSource @Inject constructor(private val api: QQMusicApi) {
    private val cache = HashMap<String, Pair<Long, List<LyricLine>>>()

    suspend fun getLyrics(songId: String, storefront: String, title: String = "", artist: String = "", durationSec: Long = 0): List<LyricLine> = withContext(Dispatchers.IO) {
        cached(songId)?.let { return@withContext it }
        val lines = if (songId.startsWith("ncm_")) {
            NeteaseEngine.lyrics(songId)
        } else {
            val pair = api.lyric(songId) ?: return@withContext emptyList()
            NeteaseEngine.parseBilingual(pair.first, pair.second)
        }
        if (lines.isNotEmpty()) store(songId, lines)
        lines
    }

    private fun cached(songId: String): List<LyricLine>? {
        val hit = cache[songId] ?: return null
        if (System.currentTimeMillis() - hit.first > 30 * 60 * 1000L) { cache.remove(songId); return null }
        return hit.second
    }

    private fun store(songId: String, lines: List<LyricLine>) { cache[songId] = System.currentTimeMillis() to lines }
}
