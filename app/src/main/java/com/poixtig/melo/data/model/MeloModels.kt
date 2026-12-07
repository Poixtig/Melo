package com.poixtig.melo.data.model

enum class MusicSource(val id: String, val displayName: String, val shortLabel: String) {
    QQ("qq", "QQ 音乐", "QQ"),
    NETEASE("netease", "网易云音乐", "网易云"),
    APPLE("apple", "Apple Music", "Apple")
}

enum class AudioQuality(
    val id: String,
    val displayName: String,
    val badge: String,
    val neteaseLevel: String
) {
    MASTER("master", "臻品 / 杜比 / Hi-Res", "Hi-Res", "jymaster"),
    LOSSLESS("lossless", "SQ 无损 FLAC", "SQ", "lossless"),
    HIGH("high", "HQ 高品质 320k", "HQ", "exhigh"),
    STANDARD("standard", "标准 128k", "标准", "standard");

    companion object {
        fun fromId(id: String?): AudioQuality = entries.firstOrNull { it.id == id } ?: LOSSLESS
    }
}

enum class AmbientBgMode(val id: String, val displayName: String) {
    AURORA("aurora", "流光极光"),
    STATIC_GLOW("static", "静态柔光"),
    PURE_BLACK("black", "纯黑护眼");

    companion object {
        fun fromId(id: String?): AmbientBgMode = entries.firstOrNull { it.id == id } ?: AURORA
    }
}

enum class PlaylistSortOrder(val id: String, val displayName: String) {
    DEFAULT("default", "默认顺序"),
    REVERSE("reverse", "倒序（最新在前）"),
    TITLE("title", "按歌名"),
    ARTIST("artist", "按歌手");

    companion object {
        fun fromId(id: String?): PlaylistSortOrder = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

enum class PlayMode(val id: String, val displayName: String) {
    SEQUENCE("seq", "顺序循环"),
    SINGLE("single", "单曲循环"),
    SHUFFLE("shuffle", "随机播放");

    fun next(): PlayMode = when (this) {
        SEQUENCE -> SHUFFLE
        SHUFFLE -> SINGLE
        SINGLE -> SEQUENCE
    }
}

data class MeloTrack(
    val id: String,
    val mediaMid: String = "",
    val source: MusicSource,
    val title: String,
    val artist: String,
    val album: String = "",
    val coverUrl: String = "",
    val durationMs: Long = 0L,
    val mvId: String = "",
    val isVip: Boolean = false
) {
    val uniqueKey: String get() = "${source.id}:$id"
}

data class MeloPlaylist(
    val id: String,
    val source: MusicSource,
    val title: String,
    val subtitle: String = "",
    val coverUrl: String = "",
    val trackCount: Int = 0,
    val isLikedList: Boolean = false,
    val creator: String = ""
)

data class MeloMvItem(
    val id: String,
    val source: MusicSource,
    val title: String,
    val artist: String,
    val coverUrl: String = "",
    val durationMs: Long = 0L,
    val playCount: Long = 0L,
    val resolutionLabel: String = "HD"
)

data class ResolvedStream(
    val url: String,
    val qualityLabel: String,
    val isTrial: Boolean = false,
    val trialStartMs: Long = 0L,
    val trialEndMs: Long = 0L,
    val headers: Map<String, String> = emptyMap(),
    val rescuedFrom: MusicSource? = null,
    val errorHint: String? = null
)

data class LyricLine(
    val timeMs: Long,
    val text: String,
    val translation: String = ""
)

data class AccountProfile(
    val source: MusicSource,
    val loggedIn: Boolean = false,
    val expired: Boolean = false,
    val userId: String = "",
    val nickname: String = "",
    val avatarUrl: String = "",
    val vipLabel: String = "",
    val lastRefreshMs: Long = 0L,
    val statusMessage: String = ""
)

enum class QrPollStatus {
    WAITING,
    SCANNED,
    AUTHORIZED,
    EXPIRED,
    ERROR
}

data class QrPollResult(
    val status: QrPollStatus,
    val code: Int,
    val message: String,
    val cookieHeader: String = "",
    val nickname: String = "",
    val hasValidSessionToken: Boolean = false
)

data class QrSession(
    val source: MusicSource,
    val key: String,
    val qrContentUrl: String,
    val qrImageBytes: ByteArray? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
    val ttlSeconds: Int = 180
)

data class PlayerStatsSnapshot(
    val sourceLabel: String = "-",
    val qualityLabel: String = "-",
    val isTrial: Boolean = false,
    val resolution: String = "-",
    val videoCodec: String = "-",
    val audioCodec: String = "-",
    val bufferedSec: Double = 0.0,
    val cdnHost: String = "-",
    val playbackState: String = "IDLE",
    val lastError: String = ""
)
