package com.poixtig.melo.data.source

import com.poixtig.melo.data.model.LyricLine

object MeloLyricParser {
    private val tagRegex = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?\\]")

    fun parseBilingualLrc(mainLrc: String?, transLrc: String? = null): List<LyricLine> {
        val mainMap = parseSingle(mainLrc)
        if (mainMap.isEmpty()) return emptyList()
        val transMap = parseSingle(transLrc)
        val sortedTimes = mainMap.keys.sorted()
        return sortedTimes.map { timeMs ->
            val mainText = mainMap[timeMs].orEmpty()
            val transText = findNearestTranslation(timeMs, transMap)
            LyricLine(timeMs = timeMs, text = mainText, translation = transText)
        }
    }

    private fun parseSingle(raw: String?): Map<Long, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        val out = LinkedHashMap<Long, String>()
        raw.lineSequence().forEach { line ->
            val matches = tagRegex.findAll(line).toList()
            if (matches.isEmpty()) return@forEach
            val text = line.replace(tagRegex, "").trim()
            if (text.isEmpty() || text == "//") return@forEach
            for (m in matches) {
                val min = m.groupValues[1].toLongOrNull() ?: 0L
                val sec = m.groupValues[2].toLongOrNull() ?: 0L
                val fracRaw = m.groupValues[3]
                val ms = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fracRaw.take(3).toLongOrNull() ?: 0L
                }
                val ts = min * 60_000L + sec * 1_000L + ms
                out[ts] = text
            }
        }
        return out
    }

    private fun findNearestTranslation(timeMs: Long, transMap: Map<Long, String>): String {
        if (transMap.isEmpty()) return ""
        transMap[timeMs]?.let { return it }
        var bestKey: Long? = null
        var bestDiff = 350L
        for (k in transMap.keys) {
            val diff = kotlin.math.abs(k - timeMs)
            if (diff <= bestDiff) {
                bestDiff = diff
                bestKey = k
            }
        }
        return bestKey?.let { transMap[it].orEmpty() }.orEmpty()
    }

    fun findActiveIndex(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        if (positionMs < lines.first().timeMs) return 0
        var low = 0
        var high = lines.lastIndex
        var ans = 0
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].timeMs <= positionMs) {
                ans = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return ans
    }
}
