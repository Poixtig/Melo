package com.qqmusictv.data.netease

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.qqmusictv.data.appPrefs
import com.qqmusictv.data.network.AlbumDto
import com.qqmusictv.data.network.ArtistDto
import com.qqmusictv.data.network.ArtistFullDto
import com.qqmusictv.data.network.HomeSection
import com.qqmusictv.data.network.LyricBackground
import com.qqmusictv.data.network.LyricLine
import com.qqmusictv.data.network.LyricWord
import com.qqmusictv.data.network.PlaylistDto
import com.qqmusictv.data.network.SearchResponse
import com.qqmusictv.data.network.SongDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.util.UUID
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

enum class MeloAudioQuality(val id: String, val labelZh: String, val labelEn: String, val ncmLevel: String) {
    STANDARD("standard", "标准 128k", "Standard 128k", "standard"),
    HIGH("high", "HQ 高品质 320k", "HQ 320k", "exhigh"),
    LOSSLESS("lossless", "SQ 无损 FLAC", "SQ Lossless", "lossless"),
    MASTER("master", "臻品 / Hi-Res", "Hi-Res / Master", "jymaster");

    companion object {
        fun fromId(id: String?): MeloAudioQuality = entries.firstOrNull { it.id == id } ?: LOSSLESS
    }
}

enum class MeloSourceMode(val id: String, val labelZh: String, val labelEn: String) {
    QQ("qq", "QQ 音乐", "QQ Music"),
    NETEASE("netease", "网易云音乐", "NetEase Cloud Music");

    companion object {
        fun fromId(id: String?): MeloSourceMode = entries.firstOrNull { it.id == id } ?: QQ
    }
}

data class NcmQrSession(val key: String, val qrUrl: String, val errorCode: Int = 0, val errorMessage: String = "")
data class NcmQrPoll(val code: Int, val message: String, val cookie: String = "", val nickname: String = "")
data class NcmAccount(val loggedIn: Boolean, val uid: String = "", val nickname: String = "", val vipLabel: String = "")

object NeteaseEngine {
    private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    private const val DESKTOP_UA = "NeteaseMusicDesktop/3.0.18"
    private const val CACHE_TTL_MS = 3L * 60_000L

    @Volatile private var homeCache: Pair<Long, List<Pair<String, List<AlbumDto>>>>? = null
    @Volatile private var browseCache: Pair<Long, List<HomeSection>>? = null
    private val _accountRevision = kotlinx.coroutines.flow.MutableStateFlow(0L)
    val accountRevision: kotlinx.coroutines.flow.StateFlow<Long> = _accountRevision

    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    @Volatile
    private var prefsRef: SharedPreferences? = null

    private val _activeSourceFlow = kotlinx.coroutines.flow.MutableStateFlow(MeloSourceMode.QQ)
    val activeSourceFlow: kotlinx.coroutines.flow.StateFlow<MeloSourceMode> = _activeSourceFlow

    fun init(context: Context) {
        if (prefsRef == null) {
            prefsRef = context.applicationContext.appPrefs()
            _activeSourceFlow.value = activeSource()
        }
    }

    private fun prefs(): SharedPreferences? = prefsRef

    fun activeSource(): MeloSourceMode = MeloSourceMode.fromId(prefs()?.getString("melo_source_mode", "qq"))
    fun isNeteaseActive(): Boolean = activeSource() == MeloSourceMode.NETEASE
    fun setActiveSource(mode: MeloSourceMode) {
        prefs()?.edit { putString("melo_source_mode", mode.id) }
        _activeSourceFlow.value = mode
    }

    fun audioQuality(): MeloAudioQuality = MeloAudioQuality.fromId(prefs()?.getString("melo_audio_quality", "lossless"))
    fun setAudioQuality(q: MeloAudioQuality) { prefs()?.edit { putString("melo_audio_quality", q.id) } }

    fun storedCookie(): String = prefs()?.getString("ncm_cookie", "") ?: ""
    fun storedUid(): String = prefs()?.getString("ncm_uid", "") ?: ""
    fun storedNickname(): String = prefs()?.getString("ncm_nickname", "") ?: ""
    fun isLoggedIn(): Boolean = storedCookie().contains("MUSIC_U=") && storedUid().isNotBlank()

    private fun deviceId(): String {
        val p = prefs()
        val existing = p?.getString("ncm_device_id", "")?.trim().orEmpty()
        if (existing.length >= 16) return existing
        val generated = UUID.randomUUID().toString().replace("-", "")
        p?.edit { putString("ncm_device_id", generated) }
        return generated
    }

    private fun desktopCookie(extra: String = ""): String {
        val dev = deviceId()
        val base = "os=pc; appver=3.0.18; deviceId=$dev"
        return if (extra.isBlank()) base else "$extra; $base"
    }

    fun logout() {
        homeCache = null
        browseCache = null
        prefs()?.edit {
            remove("ncm_cookie"); remove("ncm_uid"); remove("ncm_nickname"); remove("ncm_vip"); remove("ncm_refreshed_ms")
        }
        _accountRevision.value++
    }

    private fun cookieHeader(override: String? = null): String {
        val raw = override ?: storedCookie()
        return if (raw.isBlank()) desktopCookie() else if (raw.contains("os=")) raw else "$raw; ${desktopCookie()}"
    }

    private fun post(url: String, params: Map<String, String>, cookieOverride: String? = null, ua: String = UA): Request {
        val form = FormBody.Builder()
        params.forEach { (k, v) -> form.add(k, v) }
        return Request.Builder().url(url).header("User-Agent", ua).header("Referer", "https://music.163.com/")
            .header("Origin", "https://music.163.com").header("Cookie", cookieHeader(cookieOverride)).post(form.build()).build()
    }

    private fun get(url: String): Request = Request.Builder().url(url).header("User-Agent", UA)
        .header("Referer", "https://music.163.com/").header("Cookie", cookieHeader()).get().build()

    private fun extractCookieVal(cookie: String, key: String): String =
        cookie.split(";").map { it.trim() }.firstOrNull { it.startsWith("$key=", ignoreCase = true) }?.substringAfter("=")?.trim().orEmpty()

    private fun mergeCookies(existing: String, setCookies: List<String>): String {
        val map = LinkedHashMap<String, String>()
        fun absorb(s: String) {
            s.split(";").forEach { part ->
                val t = part.trim(); val eq = t.indexOf('=')
                if (eq > 0) {
                    val k = t.substring(0, eq).trim(); val v = t.substring(eq + 1).trim()
                    if (!k.equals("Path", true) && !k.equals("Domain", true) && !k.equals("Expires", true) &&
                        !k.equals("Max-Age", true) && !k.equals("SameSite", true) && v.isNotEmpty()) map[k] = v
                }
            }
        }
        if (existing.isNotBlank()) absorb(existing)
        setCookies.forEach { absorb(it.substringBefore(";")) }
        return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    suspend fun createQr(): NcmQrSession? = withContext(Dispatchers.IO) {
        runCatching {
            val ck = desktopCookie()
            http.newCall(post("https://interface.music.163.com/api/login/qrcode/unikey", mapOf("type" to "3"), ck, ua = DESKTOP_UA)).execute().use { r ->
                val j = JSONObject(r.body?.string().orEmpty())
                val code = j.optInt("code", -1)
                val key = j.optString("unikey")
                if (code == 200 && key.isNotBlank()) {
                    NcmQrSession(key, "https://music.163.com/login?codekey=$key")
                } else {
                    NcmQrSession("", "", errorCode = code, errorMessage = j.optString("message"))
                }
            }
        }.getOrNull()
    }

    suspend fun pollQr(key: String): NcmQrPoll = withContext(Dispatchers.IO) {
        runCatching {
            val ck = desktopCookie()
            http.newCall(post("https://interface.music.163.com/api/login/qrcode/client/login", mapOf("type" to "3", "key" to key), ck, ua = DESKTOP_UA)).execute().use { r ->
                val j = JSONObject(r.body?.string().orEmpty())
                val merged = mergeCookies(j.optString("cookie"), r.headers("Set-Cookie"))
                NcmQrPoll(j.optInt("code", -1), j.optString("message"), merged, j.optString("nickname"))
            }
        }.getOrElse { NcmQrPoll(-1, it.message ?: "网络异常") }
    }

    suspend fun verifyAndSaveCookie(cookie: String): NcmAccount = withContext(Dispatchers.IO) {
        if (extractCookieVal(cookie, "MUSIC_U").length < 10) return@withContext NcmAccount(false)
        runCatching {
            http.newCall(post("https://interface.music.163.com/api/nuser/account/get", emptyMap(), desktopCookie(cookie), ua = DESKTOP_UA)).execute().use { r ->
                val j = JSONObject(r.body?.string().orEmpty())
                val acc = j.optJSONObject("account"); val prof = j.optJSONObject("profile")
                val uid = acc?.optLong("id", 0L) ?: 0L; val anon = acc?.optBoolean("anonimousUser", true) ?: true
                if (uid > 0L && !anon) {
                    homeCache = null
                    browseCache = null
                    val nick = prof?.optString("nickname").orEmpty().ifBlank { "网易云用户" }
                    val vip = if ((prof?.optInt("vipType", 0) ?: 0) > 0) "黑胶 VIP" else "普通会员"
                    prefs()?.edit {
                        putString("ncm_cookie", cookie); putString("ncm_uid", uid.toString())
                        putString("ncm_nickname", nick); putString("ncm_vip", vip); putLong("ncm_refreshed_ms", System.currentTimeMillis())
                    }
                    _accountRevision.value++
                    NcmAccount(true, uid.toString(), nick, vip)
                } else NcmAccount(false)
            }
        }.getOrElse { NcmAccount(false) }
    }

    suspend fun refreshTokenIfNeeded() = withContext(Dispatchers.IO) {
        val c = storedCookie(); if (c.isBlank()) return@withContext
        val last = prefs()?.getLong("ncm_refreshed_ms", 0L) ?: 0L
        if (System.currentTimeMillis() - last < 24L * 3600L * 1000L) return@withContext
        runCatching {
            http.newCall(post("https://music.163.com/api/login/token/refresh", emptyMap(), "$c; os=pc")).execute().use { r ->
                if (JSONObject(r.body?.string().orEmpty()).optInt("code") == 200) {
                    val merged = mergeCookies(c, r.headers("Set-Cookie"))
                    prefs()?.edit { putString("ncm_cookie", merged); putLong("ncm_refreshed_ms", System.currentTimeMillis()) }
                }
            }
        }
    }

    suspend fun home(): List<Pair<String, List<AlbumDto>>> = emptyList()

    private suspend fun fetchPlaylistCard(playlistId: Long, fallbackTitle: String, subtitle: String): AlbumDto? = withContext(Dispatchers.IO) {
        runCatching {
            http.newCall(post("https://music.163.com/api/v6/playlist/detail", mapOf("id" to playlistId.toString(), "n" to "1", "s" to "0"))).execute().use { r ->
                val pl = JSONObject(r.body?.string().orEmpty()).optJSONObject("playlist") ?: return@use null
                AlbumDto(
                    id = "pl.ncm_$playlistId",
                    title = pl.optString("name").ifBlank { fallbackTitle },
                    artistName = subtitle,
                    artworkUrl = pl.optString("coverImgUrl").replace("http://", "https://").takeIf { it.isNotBlank() },
                    artworkBgColor = null,
                    releaseDate = null,
                    trackCount = pl.optInt("trackCount", 0),
                )
            }
        }.getOrNull()
    }

    suspend fun browse(): List<HomeSection> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        browseCache?.let { (ts, cached) -> if (now - ts < CACHE_TTL_MS && cached.isNotEmpty()) return@withContext cached }
        coroutineScope {
            val refreshJob = async { refreshTokenIfNeeded() }
            val dailyDef = async { dailyRecommendSongs() }
            val fmDef = async { personalFmSongs() }
            val privateRadarDef = async { fetchPlaylistCard(3136952023L, "私人雷达", "每日更新 · 网易云官方") }
            val timeRadarDef = async { fetchPlaylistCard(5320167908L, "时光雷达", "每日更新 · 网易云官方") }
            val chartsDef = async { toplistPlaylists() }
            val recDef = async { personalizedPlaylists(20) }
            refreshJob.await()

            val out = ArrayList<HomeSection>()
            val daily = dailyDef.await()
            val fm = fmDef.await()
            val forYouCards = ArrayList<AlbumDto>()
            if (daily.isNotEmpty()) {
                forYouCards.add(
                    AlbumDto(
                        id = "pl.ncm_daily",
                        title = "每日推荐",
                        artistName = "根据你的口味每日更新 · ${daily.size} 首",
                        artworkUrl = daily.firstOrNull { !it.artworkUrl.isNullOrBlank() }?.artworkUrl,
                        artworkBgColor = null,
                        releaseDate = null,
                        trackCount = daily.size,
                    )
                )
            }
            privateRadarDef.await()?.let { forYouCards.add(it) }
            timeRadarDef.await()?.let { forYouCards.add(it) }
            if (fm.isNotEmpty()) {
                forYouCards.add(
                    AlbumDto(
                        id = "pl.ncm_fm",
                        title = "私人 FM",
                        artistName = "随心漫游推荐",
                        artworkUrl = fm.firstOrNull { !it.artworkUrl.isNullOrBlank() }?.artworkUrl,
                        artworkBgColor = null,
                        releaseDate = null,
                        trackCount = fm.size,
                    )
                )
            }
            val seenIds = HashSet<String>()
            forYouCards.forEach { seenIds.add(it.id) }
            val recAll = recDef.await().filter { seenIds.add(it.id) }
            if (forYouCards.size < 6 && recAll.isNotEmpty()) {
                forYouCards.addAll(recAll.take(6 - forYouCards.size))
            }
            if (forYouCards.isNotEmpty()) out.add(HomeSection("为你推荐", forYouCards, style = "spotlight"))
            val charts = chartsDef.await().filter { seenIds.add(it.id) }
            if (charts.isNotEmpty()) out.add(HomeSection("网易云排行榜", charts))
            if (recAll.isNotEmpty()) out.add(HomeSection("精选歌单", recAll.take(18)))
            if (out.isNotEmpty()) browseCache = System.currentTimeMillis() to out
            out
        }
    }

    private suspend fun dailyRecommendSongs(): List<SongDto> = withContext(Dispatchers.IO) {
        if (isLoggedIn()) {
            val logged = runCatching {
                http.newCall(post("https://music.163.com/api/v3/discovery/recommend/songs", emptyMap())).execute().use { r ->
                    val arr = JSONObject(r.body?.string().orEmpty()).optJSONObject("data")?.optJSONArray("dailySongs") ?: return@use emptyList()
                    (0 until arr.length()).mapNotNull { parseSong(arr.optJSONObject(it)) }
                }
            }.getOrDefault(emptyList())
            if (logged.isNotEmpty()) return@withContext logged
        }
        runCatching {
            http.newCall(get("https://music.163.com/api/personalized/newsong?limit=20")).execute().use { r ->
                val arr = JSONObject(r.body?.string().orEmpty()).optJSONArray("result") ?: return@use emptyList()
                (0 until arr.length()).mapNotNull { i ->
                    val item = arr.optJSONObject(i) ?: return@mapNotNull null
                    parseSong(item.optJSONObject("song") ?: item)
                }
            }
        }.getOrDefault(emptyList())
    }

    private suspend fun personalFmSongs(): List<SongDto> = withContext(Dispatchers.IO) {
        if (!isLoggedIn()) return@withContext emptyList()
        runCatching {
            http.newCall(get("https://music.163.com/api/v1/radio/get")).execute().use { r ->
                val arr = JSONObject(r.body?.string().orEmpty()).optJSONArray("data") ?: return@use emptyList()
                (0 until arr.length()).mapNotNull { parseSong(arr.optJSONObject(it)) }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun likedSongs(limit: Int = 100): List<SongDto> = withContext(Dispatchers.IO) {
        val uid = storedUid(); if (uid.isBlank()) return@withContext emptyList()
        runCatching {
            val ids = ArrayList<Long>()
            http.newCall(post("https://music.163.com/api/v1/user/likelist", mapOf("uid" to uid))).execute().use { r ->
                val arr = JSONObject(r.body?.string().orEmpty()).optJSONArray("ids") ?: return@use
                for (i in 0 until minOf(arr.length(), limit)) {
                    val tid = arr.optLong(i, 0L); if (tid > 0L) ids.add(tid)
                }
            }
            if (ids.isEmpty()) return@runCatching emptyList()
            val cArr = JSONArray(); ids.forEach { cArr.put(JSONObject().put("id", it)) }
            http.newCall(post("https://music.163.com/api/v3/song/detail", mapOf("c" to cArr.toString()))).execute().use { r ->
                val arr = JSONObject(r.body?.string().orEmpty()).optJSONArray("songs") ?: return@use emptyList()
                (0 until arr.length()).mapNotNull { parseSong(arr.optJSONObject(it)) }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun subscribedAlbums(limit: Int = 60): List<AlbumDto> = withContext(Dispatchers.IO) {
        if (!isLoggedIn()) return@withContext emptyList()
        runCatching {
            http.newCall(post("https://music.163.com/api/album/sublist", mapOf("limit" to limit.toString(), "offset" to "0"))).execute().use { r ->
                val arr = JSONObject(r.body?.string().orEmpty()).optJSONArray("data") ?: return@use emptyList()
                (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    val id = o.optLong("id", 0L); if (id <= 0L) return@mapNotNull null
                    val ar = o.optJSONArray("artists")
                    val artist = if (ar != null && ar.length() > 0) (0 until ar.length()).mapNotNull { ar.optJSONObject(it)?.optString("name") }.filter { it.isNotBlank() }.joinToString(" / ") else "未知歌手"
                    AlbumDto(
                        id = "ncm_al_$id",
                        title = o.optString("name").ifBlank { "未知专辑" },
                        artistName = artist,
                        artworkUrl = o.optString("picUrl").replace("http://", "https://").takeIf { it.isNotBlank() },
                        artworkBgColor = null,
                        releaseDate = null,
                        trackCount = o.optInt("size", 0),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun subscribedArtists(limit: Int = 60): List<ArtistDto> = withContext(Dispatchers.IO) {
        if (!isLoggedIn()) return@withContext emptyList()
        runCatching {
            http.newCall(post("https://music.163.com/api/artist/sublist", mapOf("limit" to limit.toString(), "offset" to "0"))).execute().use { r ->
                val arr = JSONObject(r.body?.string().orEmpty()).optJSONArray("data") ?: return@use emptyList()
                (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    val id = o.optLong("id", 0L); if (id <= 0L) return@mapNotNull null
                    ArtistDto(
                        id = "ncm_ar_$id",
                        name = o.optString("name").ifBlank { "未知艺人" },
                        artworkUrl = (o.optString("picUrl").ifBlank { o.optString("img1v1Url") }).replace("http://", "https://").takeIf { it.isNotBlank() },
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun songDetail(rawId: String): SongDto? = withContext(Dispatchers.IO) {
        val sid = rawId.removePrefix("ncm_").toLongOrNull() ?: return@withContext null
        runCatching {
            val cArr = JSONArray().put(JSONObject().put("id", sid))
            http.newCall(post("https://music.163.com/api/v3/song/detail", mapOf("c" to cArr.toString()))).execute().use { r ->
                val arr = JSONObject(r.body?.string().orEmpty()).optJSONArray("songs") ?: return@use null
                parseSong(arr.optJSONObject(0))
            }
        }.getOrNull()
    }

    suspend fun albumDetail(rawId: String): Pair<AlbumDto, List<SongDto>> = withContext(Dispatchers.IO) {
        val aid = rawId.removePrefix("ncm_al_")
        val fallback = AlbumDto("ncm_al_$aid", "网易云专辑", "未知歌手", null, artworkBgColor = null, releaseDate = null)
        runCatching {
            http.newCall(get("https://music.163.com/api/v1/album/$aid")).execute().use { r ->
                val j = JSONObject(r.body?.string().orEmpty())
                val o = j.optJSONObject("album")
                val meta = if (o != null) {
                    val ar = o.optJSONArray("artists")
                    val artist = if (ar != null && ar.length() > 0) (0 until ar.length()).mapNotNull { ar.optJSONObject(it)?.optString("name") }.filter { it.isNotBlank() }.joinToString(" / ") else "未知歌手"
                    AlbumDto("ncm_al_$aid", o.optString("name").ifBlank { "网易云专辑" }, artist,
                        o.optString("picUrl").replace("http://", "https://").takeIf { it.isNotBlank() }, artworkBgColor = null, releaseDate = null,
                        trackCount = o.optInt("size", 0), editorialNotes = o.optString("description").takeIf { it.isNotBlank() })
                } else fallback
                val arr = j.optJSONArray("songs")
                val songs = if (arr != null) (0 until arr.length()).mapNotNull { parseSong(arr.optJSONObject(it)) } else emptyList()
                meta to songs
            }
        }.getOrDefault(fallback to emptyList())
    }

    suspend fun artistDetail(rawId: String): ArtistFullDto = withContext(Dispatchers.IO) {
        val aid = rawId.removePrefix("ncm_ar_")
        coroutineScope {
            val detailDef = async {
                runCatching {
                    http.newCall(get("https://music.163.com/api/v1/artist/$aid")).execute().use { r ->
                        JSONObject(r.body?.string().orEmpty())
                    }
                }.getOrNull()
            }
            val albumsDef = async {
                runCatching {
                    http.newCall(get("https://music.163.com/api/artist/albums/$aid?limit=20")).execute().use { r ->
                        val arr = JSONObject(r.body?.string().orEmpty()).optJSONArray("hotAlbums") ?: return@use emptyList()
                        (0 until arr.length()).mapNotNull { i ->
                            val o = arr.optJSONObject(i) ?: return@mapNotNull null
                            val id = o.optLong("id", 0L); if (id <= 0L) return@mapNotNull null
                            AlbumDto("ncm_al_$id", o.optString("name"), o.optJSONObject("artist")?.optString("name").orEmpty(),
                                o.optString("picUrl").replace("http://", "https://").takeIf { it.isNotBlank() }, artworkBgColor = null, releaseDate = null)
                        }
                    }
                }.getOrDefault(emptyList())
            }
            val j = detailDef.await()
            val art = j?.optJSONObject("artist")
            val hot = j?.optJSONArray("hotSongs")
            val topSongs = if (hot != null) (0 until hot.length()).mapNotNull { parseSong(hot.optJSONObject(it)) } else emptyList()
            val albums = albumsDef.await()
            ArtistFullDto(
                id = "ncm_ar_$aid",
                name = art?.optString("name").orEmpty().ifBlank { "网易云艺人" },
                artworkUrl = art?.optString("picUrl")?.replace("http://", "https://")?.takeIf { it.isNotBlank() },
                editorialNotes = art?.optString("briefDesc")?.takeIf { it.isNotBlank() },
                topSongs = topSongs,
                latestRelease = albums.firstOrNull(),
                albums = albums,
            )
        }
    }

    suspend fun likeSong(rawSongId: String, like: Boolean = true): Boolean = withContext(Dispatchers.IO) {
        if (!isLoggedIn()) return@withContext false
        val sid = rawSongId.removePrefix("ncm_")
        runCatching {
            http.newCall(post("https://music.163.com/api/song/like", mapOf("trackId" to sid, "like" to like.toString()))).execute().use { r ->
                JSONObject(r.body?.string().orEmpty()).optInt("code", -1) == 200
            }
        }.getOrDefault(false)
    }

    suspend fun userPlaylists(): List<PlaylistDto> = withContext(Dispatchers.IO) {
        val uid = storedUid(); if (uid.isBlank()) return@withContext emptyList()
        runCatching {
            http.newCall(post("https://music.163.com/api/user/playlist", mapOf("uid" to uid, "limit" to "60", "offset" to "0"))).execute().use { r ->
                val arr = JSONObject(r.body?.string().orEmpty()).optJSONArray("playlist") ?: return@use emptyList()
                (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    PlaylistDto(
                        id = "pl.ncm_${o.optLong("id")}", name = o.optString("name").ifBlank { "歌单" },
                        curatorName = o.optJSONObject("creator")?.optString("nickname").orEmpty().ifBlank { "网易云音乐" },
                        artworkUrl = o.optString("coverImgUrl").replace("http://", "https://").takeIf { it.isNotBlank() },
                        artworkBgColor = null, description = o.optString("description").takeIf { it.isNotBlank() }
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private suspend fun personalizedPlaylists(limit: Int): List<AlbumDto> = withContext(Dispatchers.IO) {
        runCatching {
            http.newCall(get("https://music.163.com/api/personalized/playlist?limit=$limit")).execute().use { r ->
                val arr = JSONObject(r.body?.string().orEmpty()).optJSONArray("result") ?: return@use emptyList()
                (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    AlbumDto(id = "pl.ncm_${o.optLong("id")}", title = o.optString("name"), artistName = "网易云推荐", artworkUrl = o.optString("picUrl").replace("http://", "https://").takeIf { it.isNotBlank() }, artworkBgColor = null, releaseDate = null)
                }
            }
        }.getOrDefault(emptyList())
    }

    private suspend fun toplistPlaylists(): List<AlbumDto> = withContext(Dispatchers.IO) {
        runCatching {
            http.newCall(get("https://music.163.com/api/toplist")).execute().use { r ->
                val arr = JSONObject(r.body?.string().orEmpty()).optJSONArray("list") ?: return@use emptyList()
                (0 until minOf(arr.length(), 12)).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    AlbumDto(id = "pl.ncm_${o.optLong("id")}", title = o.optString("name"), artistName = o.optString("updateFrequency").ifBlank { "网易云榜单" }, artworkUrl = o.optString("coverImgUrl").replace("http://", "https://").takeIf { it.isNotBlank() }, artworkBgColor = null, releaseDate = null)
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun playlistDetail(rawId: String): Pair<PlaylistDto, List<SongDto>> = withContext(Dispatchers.IO) {
        val pid = rawId.removePrefix("pl.").removePrefix("ncm_")
        if (pid == "daily") {
            val songs = dailyRecommendSongs()
            val cover = songs.firstOrNull { !it.artworkUrl.isNullOrBlank() }?.artworkUrl
            return@withContext PlaylistDto("pl.ncm_daily", "每日推荐", "网易云音乐 · 每日更新", cover, null, "根据你的音乐品味每天生成 30 首精选歌曲") to songs
        }
        if (pid == "fm") {
            val songs = personalFmSongs()
            val cover = songs.firstOrNull { !it.artworkUrl.isNullOrBlank() }?.artworkUrl
            return@withContext PlaylistDto("pl.ncm_fm", "私人 FM", "网易云音乐 · 随心推荐", cover, null, "为你实时生成的私人 FM 曲库") to songs
        }
        val fallbackMeta = PlaylistDto("pl.ncm_$pid", "网易云歌单", "网易云音乐", null, null, null)
        runCatching {
            val ids = ArrayList<Long>(); val initial = ArrayList<SongDto>(); var meta = fallbackMeta
            http.newCall(post("https://music.163.com/api/v6/playlist/detail", mapOf("id" to pid, "n" to "1000", "s" to "0"))).execute().use { r ->
                val pl = JSONObject(r.body?.string().orEmpty()).optJSONObject("playlist") ?: return@use
                meta = PlaylistDto("pl.ncm_$pid", pl.optString("name").ifBlank { "网易云歌单" },
                    pl.optJSONObject("creator")?.optString("nickname").orEmpty().ifBlank { "网易云音乐" },
                    pl.optString("coverImgUrl").replace("http://", "https://").takeIf { it.isNotBlank() }, null,
                    pl.optString("description").takeIf { it.isNotBlank() })
                pl.optJSONArray("trackIds")?.let { arr ->
                    for (i in 0 until arr.length()) { val tid = arr.optJSONObject(i)?.optLong("id", 0L) ?: 0L; if (tid > 0L) ids.add(tid) }
                }
                pl.optJSONArray("tracks")?.let { arr ->
                    for (i in 0 until arr.length()) parseSong(arr.optJSONObject(i))?.let { initial.add(it) }
                }
            }
            if (ids.isEmpty() || initial.size >= ids.size) return@runCatching meta to initial
            val full = ArrayList<SongDto>(ids.size); val seen = HashSet<String>()
            for (start in 0 until ids.size step 200) {
                val cArr = JSONArray(); ids.subList(start, minOf(start + 200, ids.size)).forEach { cArr.put(JSONObject().put("id", it)) }
                http.newCall(post("https://music.163.com/api/v3/song/detail", mapOf("c" to cArr.toString()))).execute().use { r ->
                    val arr = JSONObject(r.body?.string().orEmpty()).optJSONArray("songs") ?: return@use
                    for (i in 0 until arr.length()) { val s = parseSong(arr.optJSONObject(i)); if (s != null && seen.add(s.id)) full.add(s) }
                }
            }
            meta to full
        }.getOrDefault(fallbackMeta to emptyList())
    }

    suspend fun search(term: String, limit: Int = 25): SearchResponse = withContext(Dispatchers.IO) {
        if (term.isBlank()) return@withContext SearchResponse()
        runCatching {
            http.newCall(post("https://music.163.com/api/cloudsearch/pc", mapOf("s" to term, "type" to "1", "limit" to limit.toString(), "offset" to "0"))).execute().use { r ->
                val arr = JSONObject(r.body?.string().orEmpty()).optJSONObject("result")?.optJSONArray("songs") ?: return@use SearchResponse()
                SearchResponse(songs = (0 until arr.length()).mapNotNull { parseSong(arr.optJSONObject(it)) })
            }
        }.getOrDefault(SearchResponse())
    }

    suspend fun streamUrl(rawSongId: String): String? = withContext(Dispatchers.IO) {
        val numId = rawSongId.removePrefix("ncm_")
        val levels = when (audioQuality()) {
            MeloAudioQuality.MASTER -> listOf("jymaster", "sky", "lossless", "exhigh", "standard")
            MeloAudioQuality.LOSSLESS -> listOf("lossless", "exhigh", "standard")
            MeloAudioQuality.HIGH -> listOf("exhigh", "standard")
            MeloAudioQuality.STANDARD -> listOf("standard")
        }
        for (lvl in levels) {
            val found = runCatching {
                http.newCall(post("https://music.163.com/api/song/enhance/player/url/v1", mapOf("ids" to "[$numId]", "level" to lvl, "encodeType" to "flac"))).execute().use { r ->
                    val obj = JSONObject(r.body?.string().orEmpty()).optJSONArray("data")?.optJSONObject(0)
                    val u = obj?.optString("url").orEmpty().replace("http://", "https://")
                    if (u.isBlank() || u == "null") null else {
                        val actualLvl = obj?.optString("level").orEmpty().ifBlank { lvl }
                        val badge = when (actualLvl.lowercase()) {
                            "jymaster", "sky", "hires" -> "Hi-Res"
                            "lossless" -> "SQ"
                            "exhigh" -> "HQ"
                            else -> "128k"
                        }
                        AudioQualityTracker.record(rawSongId, badge)
                        u
                    }
                }
            }.getOrNull()
            if (found != null) return@withContext found
        }
        null
    }

    suspend fun lyrics(rawSongId: String): List<LyricLine> = withContext(Dispatchers.IO) {
        val numId = rawSongId.removePrefix("ncm_")
        runCatching {
            http.newCall(get("https://music.163.com/api/song/lyric?id=$numId&lv=-1&kv=-1&tv=-1")).execute().use { r ->
                val j = JSONObject(r.body?.string().orEmpty())
                parseBilingual(j.optJSONObject("lrc")?.optString("lyric").orEmpty(), j.optJSONObject("tlyric")?.optString("lyric"))
            }
        }.getOrDefault(emptyList())
    }

    private fun normalizeLyricText(raw: String): String {
        if (raw.isEmpty()) return raw
        var s = raw
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&#x27;", "'")
            .replace("&quot;", "\"")
            .replace("&amp;", "&")
            // 统一中英文弯单引号/全角撇号为半角 ASCII 撇号，防止 Android 中文系统按全角字宽渲染导致 Can't 裂开
            .replace('‘', '\'')
            .replace('’', '\'')
            .replace('′', '\'')
            .replace('＇', '\'')
            .replace('ʼ', '\'')
        val hasCjk = s.any { it in '一'..'鿿' || it in '぀'..'ヿ' || it in '가'..'힯' }
        if (!hasCjk) {
            s = s.replace('“', '"')
                .replace('”', '"')
                .replace('＂', '"')
                .replace("，", ", ")
                .replace('？', '?')
                .replace('！', '!')
                .replace("：", ": ")
                .replace("；", "; ")
                .replace(Regex(" {2,}"), " ")
                .trim()
        }
        return s
    }

    fun parseBilingual(mainLrc: String, transLrc: String?): List<LyricLine> {
        val tag = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
        fun parseMap(raw: String?): List<Pair<Long, String>> {
            if (raw.isNullOrBlank()) return emptyList()
            val out = ArrayList<Pair<Long, String>>()
            raw.lineSequence().forEach { line ->
                val matches = tag.findAll(line).toList(); if (matches.isEmpty()) return@forEach
                val rawText = line.substring(matches.last().range.last + 1).trim()
                val text = normalizeLyricText(rawText)
                if (text.isEmpty() || text == "//" || (text.startsWith("[") && text.endsWith("]"))) return@forEach
                for (m in matches) {
                    val min = m.groupValues[1].toLongOrNull() ?: continue
                    val sec = m.groupValues[2].toLongOrNull() ?: continue
                    val frac = m.groupValues[3]
                    val fms = when (frac.length) {
                        0 -> 0L; 1 -> (frac.toLongOrNull() ?: 0L) * 100L; 2 -> (frac.toLongOrNull() ?: 0L) * 10L
                        else -> frac.take(3).toLongOrNull() ?: 0L
                    }
                    out.add((min * 60_000L + sec * 1_000L + fms) to text)
                }
            }
            return out.sortedBy { it.first }
        }
        val mainList = parseMap(mainLrc); if (mainList.isEmpty()) return emptyList()
        val transMap = parseMap(transLrc).toMap()
        return mainList.mapIndexed { i, (t, text) ->
            val end = mainList.getOrNull(i + 1)?.first ?: (t + 5_000L)
            val transText = transMap[t] ?: transMap.entries.minByOrNull { kotlin.math.abs(it.key - t) }?.takeIf { kotlin.math.abs(it.key - t) <= 800L }?.value
            val bg = if (!transText.isNullOrBlank()) LyricBackground(startMs = t, endMs = end, text = transText) else null
            // 普通 LRC 无真实逐字时间戳，保留行级高亮避免 60fps 伪逐字重绘卡顿
            LyricLine(startMs = t, endMs = end, text = text, words = emptyList(), background = bg)
        }
    }

    private fun parseSong(o: JSONObject?): SongDto? {
        if (o == null) return null
        val id = o.optLong("id", 0L); if (id <= 0L) return null
        val ar = o.optJSONArray("ar") ?: o.optJSONArray("artists")
        val artist = if (ar != null && ar.length() > 0) (0 until ar.length()).mapNotNull { ar.optJSONObject(it)?.optString("name") }.filter { it.isNotBlank() }.joinToString(" / ") else "未知歌手"
        val artistId = ar?.optJSONObject(0)?.optLong("id", 0L)?.takeIf { it > 0L }?.let { "ncm_ar_$it" }
        val al = o.optJSONObject("al") ?: o.optJSONObject("album")
        val albumId = al?.optLong("id", 0L)?.takeIf { it > 0L }?.let { "ncm_al_$it" }
        return SongDto("ncm_$id", "songs", o.optString("name").ifBlank { "未知曲目" }, artist, artistId, albumId, al?.optString("name").orEmpty(),
            o.optLong("dt", o.optLong("duration", 0L)), al?.optString("picUrl").orEmpty().replace("http://", "https://").takeIf { it.isNotBlank() }, null, null, null, true)
    }
}
