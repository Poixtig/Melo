package com.qqmusictv.data.netease

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.qqmusictv.data.appPrefs
import com.qqmusictv.data.network.AlbumDto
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

    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    @Volatile
    private var prefsRef: SharedPreferences? = null

    fun init(context: Context) {
        if (prefsRef == null) {
            prefsRef = context.applicationContext.appPrefs()
        }
    }

    private fun prefs(): SharedPreferences? = prefsRef

    fun activeSource(): MeloSourceMode = MeloSourceMode.fromId(prefs()?.getString("melo_source_mode", "qq"))
    fun isNeteaseActive(): Boolean = activeSource() == MeloSourceMode.NETEASE
    fun setActiveSource(mode: MeloSourceMode) { prefs()?.edit { putString("melo_source_mode", mode.id) } }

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

    suspend fun home(): List<Pair<String, List<AlbumDto>>> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        homeCache?.let { (ts, cached) -> if (now - ts < CACHE_TTL_MS && cached.isNotEmpty()) return@withContext cached }
        coroutineScope {
            val refreshJob = async { refreshTokenIfNeeded() }
            val mineDef = if (isLoggedIn()) async { userPlaylists() } else null
            val recDef = async { personalizedPlaylists(30) }
            refreshJob.await()

            val sections = ArrayList<Pair<String, List<AlbumDto>>>()
            val seenIds = HashSet<String>()
            val mineRaw = mineDef?.await().orEmpty()
            if (mineRaw.isNotEmpty()) {
                val mine = mineRaw.map { pl ->
                    AlbumDto(id = pl.id, title = pl.name, artistName = pl.curatorName ?: "网易云", artworkUrl = pl.artworkUrl, artworkBgColor = null, releaseDate = null, editorialNotes = pl.description)
                }.filter { seenIds.add(it.id) }
                if (mine.isNotEmpty()) sections.add("我的网易云歌单" to mine)
            }
            val recAll = recDef.await().filter { seenIds.add(it.id) }
            if (recAll.isNotEmpty()) sections.add("网易云精选推荐" to recAll.take(15))
            if (recAll.size > 15) sections.add("猜你喜欢歌单" to recAll.drop(15))
            if (sections.isNotEmpty()) homeCache = System.currentTimeMillis() to sections
            sections
        }
    }

    suspend fun browse(): List<HomeSection> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        browseCache?.let { (ts, cached) -> if (now - ts < CACHE_TTL_MS && cached.isNotEmpty()) return@withContext cached }
        coroutineScope {
            val chartsDef = async { toplistPlaylists() }
            val recDef = async { personalizedPlaylists(30) }
            val seenIds = HashSet<String>()
            val out = ArrayList<HomeSection>()
            val charts = chartsDef.await().filter { seenIds.add(it.id) }
            if (charts.isNotEmpty()) out.add(HomeSection("网易云排行榜", charts))
            val rec = recDef.await().filter { seenIds.add(it.id) }
            if (rec.isNotEmpty()) out.add(HomeSection("推荐歌单", rec.take(15)))
            if (rec.size > 15) out.add(HomeSection("更多精选", rec.drop(15)))
            if (out.isNotEmpty()) browseCache = System.currentTimeMillis() to out
            out
        }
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
                    val u = JSONObject(r.body?.string().orEmpty()).optJSONArray("data")?.optJSONObject(0)?.optString("url").orEmpty().replace("http://", "https://")
                    if (u.isBlank() || u == "null") null else u
                }
            }.getOrNull()
            if (found != null) return@withContext found
        }
        null
    }

    suspend fun lyrics(rawSongId: String): List<LyricLine> = withContext(Dispatchers.IO) {
        val numId = rawSongId.removePrefix("ncm_")
        runCatching {
            http.newCall(get("https://music.163.com/api/song/lyric?id=$numId&lv=1&kv=1&tv=-1")).execute().use { r ->
                val j = JSONObject(r.body?.string().orEmpty())
                parseBilingual(j.optJSONObject("lrc")?.optString("lyric").orEmpty(), j.optJSONObject("tlyric")?.optString("lyric"))
            }
        }.getOrDefault(emptyList())
    }

    fun parseBilingual(mainLrc: String, transLrc: String?): List<LyricLine> {
        val tag = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
        fun parseMap(raw: String?): List<Pair<Long, String>> {
            if (raw.isNullOrBlank()) return emptyList()
            val out = ArrayList<Pair<Long, String>>()
            raw.lineSequence().forEach { line ->
                val matches = tag.findAll(line).toList(); if (matches.isEmpty()) return@forEach
                val text = line.substring(matches.last().range.last + 1).trim()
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
            val transText = transMap[t] ?: transMap.entries.minByOrNull { kotlin.math.abs(it.key - t) }?.takeIf { kotlin.math.abs(it.key - t) <= 400L }?.value
            val bg = if (!transText.isNullOrBlank()) LyricBackground(startMs = t, endMs = end, text = transText) else null
            val tokens = if (text.any { it.isWhitespace() }) text.split(Regex("""\s+""")).filter { it.isNotEmpty() } else text.map { it.toString() }
            val slice = ((end - t).coerceAtLeast(1L)) / tokens.size.coerceAtLeast(1)
            val words = tokens.mapIndexed { idx, tok ->
                val ws = t + idx * slice
                LyricWord(startMs = ws, endMs = if (idx == tokens.lastIndex) end else ws + slice, text = tok)
            }
            LyricLine(startMs = t, endMs = end, text = text, words = words, background = bg)
        }
    }

    private fun parseSong(o: JSONObject?): SongDto? {
        if (o == null) return null
        val id = o.optLong("id", 0L); if (id <= 0L) return null
        val ar = o.optJSONArray("ar") ?: o.optJSONArray("artists")
        val artist = if (ar != null && ar.length() > 0) (0 until ar.length()).mapNotNull { ar.optJSONObject(it)?.optString("name") }.filter { it.isNotBlank() }.joinToString(" / ") else "未知歌手"
        val al = o.optJSONObject("al") ?: o.optJSONObject("album")
        return SongDto("ncm_$id", "songs", o.optString("name").ifBlank { "未知曲目" }, artist, null, null, al?.optString("name").orEmpty(),
            o.optLong("dt", o.optLong("duration", 0L)), al?.optString("picUrl").orEmpty().replace("http://", "https://").takeIf { it.isNotBlank() }, null, null, null, true)
    }
}
