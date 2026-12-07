package com.poixtig.melo.data.source

import com.poixtig.melo.data.model.AudioQuality
import com.poixtig.melo.data.model.MeloTrack
import com.poixtig.melo.data.model.PlaylistSortOrder
import com.poixtig.melo.data.model.QrPollResult
import com.poixtig.melo.data.model.QrPollStatus

data class QqQualityCandidate(
    val prefix: String,
    val ext: String,
    val label: String
)

data class TrialDetection(
    val isTrial: Boolean,
    val startMs: Long = 0L,
    val endMs: Long = 0L
)

object MeloCoreAlgorithms {

    /**
     * Standard QQ Music DJB2 hash for g_tk (replaces hardcoded 5381).
     * Prefers qm_keyst / qqmusic_key / p_skey / skey from cookie string.
     */
    fun computeGtk(cookieOrKey: String): Long {
        val token = extractCookieValue(cookieOrKey, "qm_keyst")
            .ifEmpty { extractCookieValue(cookieOrKey, "qqmusic_key") }
            .ifEmpty { extractCookieValue(cookieOrKey, "p_skey") }
            .ifEmpty { extractCookieValue(cookieOrKey, "skey") }
            .ifEmpty {
                if (cookieOrKey.contains("=")) "" else cookieOrKey.trim()
            }
        var hash = 5381L
        for (ch in token) {
            hash += (hash shl 5) + ch.code.toLong()
        }
        return hash and 0x7fffffffL
    }

    fun extractCookieValue(cookieHeader: String, key: String): String {
        if (cookieHeader.isBlank()) return ""
        val parts = cookieHeader.split(";")
        for (raw in parts) {
            val trimmed = raw.trim()
            val eq = trimmed.indexOf('=')
            if (eq <= 0) continue
            val k = trimmed.substring(0, eq).trim()
            if (k.equals(key, ignoreCase = true)) {
                return trimmed.substring(eq + 1).trim()
            }
        }
        return ""
    }

    fun mergeCookieHeaders(existing: String, incomingSetCookies: List<String>): String {
        val map = LinkedHashMap<String, String>()
        fun absorb(raw: String) {
            raw.split(";").forEach { part ->
                val t = part.trim()
                val eq = t.indexOf('=')
                if (eq > 0) {
                    val k = t.substring(0, eq).trim()
                    val v = t.substring(eq + 1).trim()
                    if (!k.equals("Path", true) &&
                        !k.equals("Domain", true) &&
                        !k.equals("Expires", true) &&
                        !k.equals("Max-Age", true) &&
                        !k.equals("SameSite", true) &&
                        !k.equals("HttpOnly", true) &&
                        !k.equals("Secure", true) &&
                        v.isNotEmpty()
                    ) {
                        map[k] = v
                    }
                }
            }
        }
        if (existing.isNotBlank()) absorb(existing)
        incomingSetCookies.forEach { setCookie ->
            val firstPair = setCookie.substringBefore(";").trim()
            if (firstPair.contains("=")) absorb(firstPair)
        }
        return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    /**
     * Strict NetEase QR state machine:
     * 800 = expired, 801 = waiting, 802 = scanned, 803 = authorized ONLY IF MUSIC_U is non-empty.
     * Never misclassify NMTID-only or unknown codes as logged in.
     */
    fun evaluateNeteaseQrPoll(
        code: Int,
        message: String,
        cookieHeader: String,
        nickname: String = ""
    ): QrPollResult {
        val musicU = extractCookieValue(cookieHeader, "MUSIC_U")
        val hasMusicU = musicU.length >= 10
        return when (code) {
            800 -> QrPollResult(
                status = QrPollStatus.EXPIRED,
                code = code,
                message = message.ifBlank { "二维码已过期，请按确认键刷新" },
                hasValidSessionToken = false
            )
            801 -> QrPollResult(
                status = QrPollStatus.WAITING,
                code = code,
                message = message.ifBlank { "请使用网易云音乐 App 扫码" },
                hasValidSessionToken = false
            )
            802 -> QrPollResult(
                status = QrPollStatus.SCANNED,
                code = code,
                message = if (nickname.isNotBlank()) "已扫码（$nickname），请在手机上确认登录" else "已扫码，请在手机上确认登录",
                nickname = nickname,
                hasValidSessionToken = false
            )
            803 -> {
                if (hasMusicU) {
                    QrPollResult(
                        status = QrPollStatus.AUTHORIZED,
                        code = code,
                        message = "授权成功，正在校验账号信息…",
                        cookieHeader = cookieHeader,
                        nickname = nickname,
                        hasValidSessionToken = true
                    )
                } else {
                    QrPollResult(
                        status = QrPollStatus.ERROR,
                        code = code,
                        message = "返回 803 但缺少有效 MUSIC_U，拒绝写入游客态，请刷新重试",
                        hasValidSessionToken = false
                    )
                }
            }
            else -> QrPollResult(
                status = QrPollStatus.ERROR,
                code = code,
                message = "未知扫码状态（$code）：${message.ifBlank { "请刷新重试" }}",
                hasValidSessionToken = false
            )
        }
    }

    /**
     * Detects NetEase 30s/45s freeTrialInfo so trial clips are never treated as full tracks.
     */
    fun detectTrial(trialStartSec: Long?, trialEndSec: Long?): TrialDetection {
        val s = trialStartSec ?: 0L
        val e = trialEndSec ?: 0L
        return if (e > s && e > 0L) {
            TrialDetection(isTrial = true, startMs = s * 1000L, endMs = e * 1000L)
        } else {
            TrialDetection(isTrial = false)
        }
    }

    /**
     * Fixes XTune's broken M800.flac mapping:
     * Uses proper QQ Music filename prefixes & extensions with graceful fallback chain.
     */
    fun buildQqQualityCandidates(preferred: AudioQuality): List<QqQualityCandidate> {
        val all = listOf(
            QqQualityCandidate("RS01", ".flac", "Hi-Res"),
            QqQualityCandidate("Q000", ".flac", "臻品母带"),
            QqQualityCandidate("AI00", ".flac", "臻品音质"),
            QqQualityCandidate("F000", ".flac", "SQ 无损"),
            QqQualityCandidate("M800", ".mp3", "HQ 320k"),
            QqQualityCandidate("M500", ".mp3", "标准 128k")
        )
        return when (preferred) {
            AudioQuality.MASTER -> all
            AudioQuality.LOSSLESS -> all.drop(3)
            AudioQuality.HIGH -> all.drop(4)
            AudioQuality.STANDARD -> all.drop(5)
        }
    }

    fun mergeDeduplicatedTracks(pages: List<List<MeloTrack>>): List<MeloTrack> {
        val seen = LinkedHashSet<String>()
        val result = ArrayList<MeloTrack>()
        for (page in pages) {
            for (track in page) {
                if (seen.add(track.uniqueKey)) {
                    result.add(track)
                }
            }
        }
        return result
    }

    fun sortTracks(tracks: List<MeloTrack>, order: PlaylistSortOrder): List<MeloTrack> = when (order) {
        PlaylistSortOrder.DEFAULT -> tracks
        PlaylistSortOrder.REVERSE -> tracks.asReversed()
        PlaylistSortOrder.TITLE -> tracks.sortedBy { it.title.lowercase() }
        PlaylistSortOrder.ARTIST -> tracks.sortedBy { it.artist.lowercase() }
    }
}
