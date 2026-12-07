package com.poixtig.melo.data.source

import android.util.Base64
import com.poixtig.melo.auth.MeloVault
import com.poixtig.melo.auth.StoredCredentials
import com.poixtig.melo.data.model.AccountProfile
import com.poixtig.melo.data.model.AudioQuality
import com.poixtig.melo.data.model.LyricLine
import com.poixtig.melo.data.model.MeloMvItem
import com.poixtig.melo.data.model.MeloPlaylist
import com.poixtig.melo.data.model.MeloTrack
import com.poixtig.melo.data.model.MusicSource
import com.poixtig.melo.data.model.ResolvedStream
import com.poixtig.melo.diag.MeloDiagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

class QQMusicSource(
    private val http: OkHttpClient,
    private val vault: MeloVault
) {
    private val ua = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private fun stored(): StoredCredentials = vault.load(MusicSource.QQ)

    private fun extractUin(cookie: String): String {
        val raw = MeloCoreAlgorithms.extractCookieValue(cookie, "uin")
            .ifEmpty { MeloCoreAlgorithms.extractCookieValue(cookie, "wxuin") }
            .ifEmpty { MeloCoreAlgorithms.extractCookieValue(cookie, "p_uin") }
            .ifEmpty { MeloCoreAlgorithms.extractCookieValue(cookie, "euin") }
        return raw.removePrefix("o").removePrefix("O").trimStart('0').ifEmpty { raw }
    }

    private fun musicuRequest(payload: JSONObject, cookieOverride: String? = null): Request {
        val cookie = cookieOverride ?: stored().cookie
        val gtk = MeloCoreAlgorithms.computeGtk(cookie)
        return Request.Builder()
            .url("https://u.y.qq.com/cgi-bin/musicu.fcg?g_tk=$gtk")
            .header("User-Agent", ua)
            .header("Referer", "https://y.qq.com/")
            .header("Origin", "https://y.qq.com")
            .apply { if (cookie.isNotBlank()) header("Cookie", cookie) }
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()
    }

    suspend fun verifyAndPersistCookie(cookieHeader: String, refreshToken: String = ""): AccountProfile =
        withContext(Dispatchers.IO) {
            val uin = extractUin(cookieHeader)
            val keyst = MeloCoreAlgorithms.extractCookieValue(cookieHeader, "qm_keyst")
                .ifEmpty { MeloCoreAlgorithms.extractCookieValue(cookieHeader, "qqmusic_key") }
            if (uin.isBlank() || keyst.isBlank()) {
                return@withContext AccountProfile(
                    source = MusicSource.QQ,
                    loggedIn = false,
                    statusMessage = "QQ 音乐 Cookie 需包含 uin/wxuin 与 qm_keyst/qqmusic_key"
                )
            }
            val parsedRefresh = refreshToken.ifBlank {
                MeloCoreAlgorithms.extractCookieValue(cookieHeader, "psrf_qqrefresh_token")
            }
            val profile = fetchAccountProfile(cookieHeader)
            if (profile.loggedIn) {
                vault.save(
                    MusicSource.QQ,
                    StoredCredentials(
                        cookie = cookieHeader,
                        refreshToken = parsedRefresh,
                        userId = profile.userId.ifBlank { uin },
                        nickname = profile.nickname.ifBlank { "QQ 音乐用户 $uin" },
                        avatarUrl = profile.avatarUrl,
                        vipLabel = profile.vipLabel,
                        lastRefreshMs = System.currentTimeMillis()
                    )
                )
                MeloDiagnostics.log("QQ_AUTH", "Verified & persisted QQ account uid=${profile.userId}")
            }
            profile
        }

    suspend fun fetchAccountProfile(cookieOverride: String? = null): AccountProfile = withContext(Dispatchers.IO) {
        val st = stored()
        val cookie = cookieOverride ?: st.cookie
        if (cookie.isBlank()) {
            return@withContext AccountProfile(source = MusicSource.QQ, loggedIn = false, statusMessage = "未登录")
        }
        val uin = extractUin(cookie)
        val keyst = MeloCoreAlgorithms.extractCookieValue(cookie, "qm_keyst")
            .ifEmpty { MeloCoreAlgorithms.extractCookieValue(cookie, "qqmusic_key") }
        runCatching {
            val payload = JSONObject().apply {
                put("comm", JSONObject().apply {
                    put("uin", uin)
                    put("authst", keyst)
                    put("ct", 24)
                    put("cv", 0)
                })
                put("req", JSONObject().apply {
                    put("module", "music.UserInfo.UserInfoServer")
                    put("method", "GetLoginUserInfo")
                    put("param", JSONObject())
                })
            }
            http.newCall(musicuRequest(payload, cookie)).execute().use { resp ->
                val json = JSONObject(resp.body?.string().orEmpty())
                val reqObj = json.optJSONObject("req")
                val code = reqObj?.optInt("code", -1) ?: -1
                val data = reqObj?.optJSONObject("data")
                val nick = data?.optString("nick").orEmpty().ifBlank { st.nickname.ifBlank { "QQ 用户 $uin" } }
                val avatar = data?.optString("headurl").orEmpty()
                val vipFlag = (data?.optInt("vipflag", 0) ?: 0) > 0
                if (code == 0 || (uin.isNotBlank() && keyst.length > 8)) {
                    AccountProfile(
                        source = MusicSource.QQ,
                        loggedIn = true,
                        expired = false,
                        userId = uin,
                        nickname = nick,
                        avatarUrl = avatar,
                        vipLabel = if (vipFlag) "绿钻 / 超级会员" else "已连接",
                        lastRefreshMs = st.lastRefreshMs,
                        statusMessage = "已登录"
                    )
                } else {
                    AccountProfile(
                        source = MusicSource.QQ,
                        loggedIn = false,
                        expired = true,
                        userId = uin,
                        nickname = st.nickname,
                        statusMessage = "QQ 音乐凭证已失效，请通过局域网重新导入或扫码"
                    )
                }
            }
        }.getOrElse {
            AccountProfile(
                source = MusicSource.QQ,
                loggedIn = uin.isNotBlank() && keyst.isNotBlank(),
                userId = uin,
                nickname = st.nickname.ifBlank { "QQ 用户" },
                avatarUrl = st.avatarUrl,
                vipLabel = st.vipLabel,
                lastRefreshMs = st.lastRefreshMs,
                statusMessage = "离线缓存态"
            )
        }
    }

    /**
     * Loads BOTH created playlists AND collected playlists (fixes XTune's created-only limitation).
     */
    suspend fun getUserPlaylists(): List<MeloPlaylist> = withContext(Dispatchers.IO) {
        val cookie = stored().cookie
        val uin = extractUin(cookie)
        if (uin.isBlank()) return@withContext emptyList()
        val gtk = MeloCoreAlgorithms.computeGtk(cookie)
        val out = ArrayList<MeloPlaylist>()
        // 1. Created playlists (includes Liked Songs)
        runCatching {
            val url = "https://c.y.qq.com/rsc/fcgi-bin/fcg_user_created_diss?hostuin=$uin&sin=0&size=60&r=${System.currentTimeMillis()}&g_tk=$gtk&format=json&inCharset=utf8&outCharset=utf-8"
            val req = Request.Builder().url(url).header("User-Agent", ua).header("Referer", "https://y.qq.com/").header("Cookie", cookie).get().build()
            http.newCall(req).execute().use { resp ->
                val diss = JSONObject(resp.body?.string().orEmpty()).optJSONObject("data")?.optJSONArray("disslist")
                if (diss != null) {
                    for (i in 0 until diss.length()) {
                        val o = diss.optJSONObject(i) ?: continue
                        val tid = o.optLong("tid", 0L)
                        if (tid <= 0L) continue
                        val name = o.optString("diss_name")
                        val count = o.optInt("song_cnt")
                        out.add(
                            MeloPlaylist(
                                id = tid.toString(),
                                source = MusicSource.QQ,
                                title = name,
                                subtitle = "$count 首 · 自建",
                                coverUrl = o.optString("diss_cover").replace("http://", "https://"),
                                trackCount = count,
                                isLikedList = o.optInt("dirid") == 201 || name.contains("我喜欢")
                            )
                        )
                    }
                }
            }
        }
        // 2. Collected playlists
        runCatching {
            val url = "https://c.y.qq.com/fav/fcgi-bin/fcg_get_profile_order_asset.fcg?g_tk=$gtk&format=json&inCharset=utf8&outCharset=utf-8&cid=205360956&userid=$uin&reqtype=3&sin=0&ein=60"
            val req = Request.Builder().url(url).header("User-Agent", ua).header("Referer", "https://y.qq.com/").header("Cookie", cookie).get().build()
            http.newCall(req).execute().use { resp ->
                val list = JSONObject(resp.body?.string().orEmpty()).optJSONObject("data")?.optJSONArray("cdlist")
                if (list != null) {
                    for (i in 0 until list.length()) {
                        val o = list.optJSONObject(i) ?: continue
                        val id = o.optString("dissid").ifBlank { o.optLong("tid").toString() }
                        if (id.isBlank() || id == "0") continue
                        out.add(
                            MeloPlaylist(
                                id = id,
                                source = MusicSource.QQ,
                                title = o.optString("dissname"),
                                subtitle = "${o.optInt("songnum")} 首 · 收藏",
                                coverUrl = o.optString("logo").replace("http://", "https://"),
                                trackCount = o.optInt("songnum")
                            )
                        )
                    }
                }
            }
        }
        out.distinctBy { it.id }
    }

    suspend fun getDiscoverPlaylists(): List<MeloPlaylist> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("req", JSONObject().apply {
                    put("module", "music.playlist.PlaylistSquare")
                    put("method", "GetRecommendWhole")
                    put("param", JSONObject().put("IsReqFeed", true).put("FeedReq", JSONObject().put("From", 0).put("Size", 16)))
                })
            }
            http.newCall(musicuRequest(payload)).execute().use { resp ->
                val root = JSONObject(resp.body?.string().orEmpty())
                val arr = root.optJSONObject("req")?.optJSONObject("data")?.optJSONArray("v_playlist")
                    ?: return@use emptyList()
                val out = ArrayList<MeloPlaylist>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val tid = o.optLong("tid", 0L)
                    if (tid <= 0L) continue
                    out.add(
                        MeloPlaylist(
                            id = tid.toString(),
                            source = MusicSource.QQ,
                            title = o.optString("title"),
                            subtitle = "${o.optInt("song_cnt")} 首",
                            coverUrl = o.optString("cover_url_medium").ifBlank { o.optString("cover_url_small") }.replace("http://", "https://"),
                            trackCount = o.optInt("song_cnt")
                        )
                    )
                }
                out
            }
        }.getOrElse { emptyList() }
    }

    /**
     * Full paginated playlist loader (song_begin = 0, 100, 200...) — completely breaks XTune's 100-song cap.
     */
    suspend fun getPlaylistTracksFull(
        dissId: String,
        onProgress: ((loaded: Int, total: Int) -> Unit)? = null
    ): List<MeloTrack> = withContext(Dispatchers.IO) {
        val cookie = stored().cookie
        val gtk = MeloCoreAlgorithms.computeGtk(cookie)
        val pages = ArrayList<List<MeloTrack>>()
        var begin = 0
        val pageSize = 100
        var total = -1
        var guard = 0
        while (guard < 50) {
            guard++
            val pageResult = runCatching {
                val url = "https://c.y.qq.com/qzone/fcg-bin/fcg_ucc_getcdinfo_byids_cp.fcg?type=1&json=1&utf8=1&onlysong=0&new_format=1&disstid=$dissId&g_tk=$gtk&format=json&song_begin=$begin&song_num=$pageSize"
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", ua)
                    .header("Referer", "https://y.qq.com/n/ryqq/playlist/$dissId")
                    .apply { if (cookie.isNotBlank()) header("Cookie", cookie) }
                    .get()
                    .build()
                http.newCall(req).execute().use { resp ->
                    val json = JSONObject(resp.body?.string().orEmpty())
                    val cd = json.optJSONArray("cdlist")?.optJSONObject(0) ?: return@use Pair(emptyList<MeloTrack>(), 0)
                    val songNum = cd.optInt("songnum", 0)
                    val songs = cd.optJSONArray("songlist") ?: return@use Pair(emptyList<MeloTrack>(), songNum)
                    val list = ArrayList<MeloTrack>(songs.length())
                    for (i in 0 until songs.length()) {
                        parseSongObject(songs.optJSONObject(i))?.let { list.add(it) }
                    }
                    Pair(list, songNum)
                }
            }.getOrElse { Pair(emptyList(), 0) }
            val batch = pageResult.first
            if (total < 0 && pageResult.second > 0) total = pageResult.second
            if (batch.isEmpty()) break
            pages.add(batch)
            begin += batch.size
            onProgress?.invoke(begin, if (total > 0) total else begin)
            if (batch.size < pageSize || (total > 0 && begin >= total)) break
        }
        val merged = MeloCoreAlgorithms.mergeDeduplicatedTracks(pages)
        MeloDiagnostics.log("QQ_API", "Loaded full playlist $dissId: ${merged.size} tracks")
        merged
    }

    suspend fun searchTracks(keyword: String, limit: Int = 30): List<MeloTrack> = withContext(Dispatchers.IO) {
        if (keyword.isBlank()) return@withContext emptyList()
        runCatching {
            val payload = JSONObject().apply {
                put("req", JSONObject().apply {
                    put("module", "music.search.SearchCgiService")
                    put("method", "DoSearchForQQMusicDesktop")
                    put("param", JSONObject().apply {
                        put("query", keyword)
                        put("page_num", 1)
                        put("num_per_page", limit)
                        put("search_type", 0)
                    })
                })
            }
            http.newCall(musicuRequest(payload)).execute().use { resp ->
                val root = JSONObject(resp.body?.string().orEmpty())
                val arr = root.optJSONObject("req")?.optJSONObject("data")?.optJSONObject("body")
                    ?.optJSONObject("song")?.optJSONArray("list") ?: return@use emptyList()
                val out = ArrayList<MeloTrack>(arr.length())
                for (i in 0 until arr.length()) {
                    parseSongObject(arr.optJSONObject(i))?.let { out.add(it) }
                }
                out
            }
        }.getOrElse { emptyList() }
    }

    suspend fun resolveStream(track: MeloTrack, quality: AudioQuality): ResolvedStream = withContext(Dispatchers.IO) {
        val cookie = stored().cookie
        val uin = extractUin(cookie).ifEmpty { "0" }
        val keyst = MeloCoreAlgorithms.extractCookieValue(cookie, "qm_keyst")
            .ifEmpty { MeloCoreAlgorithms.extractCookieValue(cookie, "qqmusic_key") }
        val mid = track.id
        val mediaMid = track.mediaMid.ifBlank { mid }
        val candidates = MeloCoreAlgorithms.buildQqQualityCandidates(quality)
        val guid = "1000000000"

        for (cand in candidates) {
            val filename = "${cand.prefix}$mediaMid${cand.ext}"
            val found = runCatching {
                val payload = JSONObject().apply {
                    put("comm", JSONObject().apply {
                        put("uin", uin)
                        put("authst", keyst)
                        put("ct", 24)
                        put("cv", 0)
                    })
                    put("req_0", JSONObject().apply {
                        put("module", "vkey.GetVkeyServer")
                        put("method", "CgiGetVkey")
                        put("param", JSONObject().apply {
                            put("guid", guid)
                            put("songmid", JSONArray().put(mid))
                            put("songtype", JSONArray().put(0))
                            put("uin", uin)
                            put("loginflag", 1)
                            put("platform", "20")
                            put("filename", JSONArray().put(filename))
                        })
                    })
                }
                http.newCall(musicuRequest(payload)).execute().use { resp ->
                    val data = JSONObject(resp.body?.string().orEmpty())
                        .optJSONObject("req_0")?.optJSONObject("data") ?: return@use null
                    val sip = data.optJSONArray("sip")?.optString(0).orEmpty().ifBlank { "https://ws.stream.qqmusic.qq.com/" }
                    val purl = data.optJSONArray("midurlinfo")?.optJSONObject(0)?.optString("purl").orEmpty()
                    if (purl.isBlank()) return@use null
                    val fullUrl = if (purl.startsWith("http")) purl else "$sip$purl"
                    MeloDiagnostics.log("QQ_STREAM", "Resolved $mid with ${cand.prefix}${cand.ext} (${cand.label})")
                    ResolvedStream(
                        url = fullUrl.replace("http://", "https://"),
                        qualityLabel = cand.label,
                        headers = mapOf("Referer" to "https://y.qq.com/", "User-Agent" to ua)
                    )
                }
            }.getOrNull()
            if (found != null) return@withContext found
        }
        ResolvedStream(url = "", qualityLabel = "不可用", errorHint = "QQ 音乐暂无可用直链（可能需要绿钻或重新登录）")
    }

    suspend fun getLyrics(songMid: String): List<LyricLine> = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = URLEncoder.encode(songMid, "UTF-8")
            val url = "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid=$encoded&format=json&nobase64=0"
            val req = Request.Builder().url(url).header("User-Agent", ua).header("Referer", "https://y.qq.com/").get().build()
            http.newCall(req).execute().use { resp ->
                val json = JSONObject(resp.body?.string().orEmpty())
                val lrcB64 = json.optString("lyric")
                val transB64 = json.optString("trans")
                val main = if (lrcB64.isNotBlank()) String(Base64.decode(lrcB64, Base64.DEFAULT), Charsets.UTF_8) else ""
                val trans = if (transB64.isNotBlank()) String(Base64.decode(transB64, Base64.DEFAULT), Charsets.UTF_8) else ""
                MeloLyricParser.parseBilingualLrc(main, trans)
            }
        }.getOrElse { emptyList() }
    }

    suspend fun getTopMvs(limit: Int = 24): List<MeloMvItem> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("req", JSONObject().apply {
                    put("module", "video.VideoDataServer")
                    put("method", "get_video_info_batch")
                    put("param", JSONObject())
                })
                put("mv_list", JSONObject().apply {
                    put("module", "mv.MvService.MvInfoProServer")
                    put("method", "GetAllocMvInfo")
                    put("param", JSONObject().apply {
                        put("start", 0)
                        put("size", limit)
                        put("version_id", 7)
                        put("area_id", 15)
                        put("order", 1)
                    })
                })
            }
            http.newCall(musicuRequest(payload)).execute().use { resp ->
                val root = JSONObject(resp.body?.string().orEmpty())
                val arr = root.optJSONObject("mv_list")?.optJSONObject("data")?.optJSONArray("list")
                    ?: return@use emptyList()
                val out = ArrayList<MeloMvItem>(arr.length())
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val vid = o.optString("vid")
                    if (vid.isBlank()) continue
                    val singers = o.optJSONArray("singers")
                    val artist = if (singers != null && singers.length() > 0) {
                        (0 until singers.length()).mapNotNull { singers.optJSONObject(it)?.optString("name") }.joinToString(" / ")
                    } else "未知歌手"
                    out.add(
                        MeloMvItem(
                            id = vid,
                            source = MusicSource.QQ,
                            title = o.optString("title"),
                            artist = artist,
                            coverUrl = o.optString("picurl").replace("http://", "https://"),
                            durationMs = o.optLong("duration", 0L) * 1000L,
                            playCount = o.optLong("playcnt", 0L),
                            resolutionLabel = "4K / 1080P"
                        )
                    )
                }
                out
            }
        }.getOrElse { emptyList() }
    }

    suspend fun resolveMvUrl(vid: String): ResolvedStream = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("getMvUrl", JSONObject().apply {
                    put("module", "gosrf.Stream.MvUrlProxy")
                    put("method", "GetMvUrls")
                    put("param", JSONObject().apply {
                        put("vids", JSONArray().put(vid))
                        put("request_typet", 10001)
                    })
                })
            }
            http.newCall(musicuRequest(payload)).execute().use { resp ->
                val data = JSONObject(resp.body?.string().orEmpty())
                    .optJSONObject("getMvUrl")?.optJSONObject("data")?.optJSONObject(vid)
                    ?: return@use ResolvedStream("", "不可用", errorHint = "未获取到 QQ MV 地址")
                val mp4Arr = data.optJSONArray("mp4") ?: return@use ResolvedStream("", "不可用", errorHint = "无 MP4 视频流")
                var bestUrl = ""
                var bestType = -1
                for (i in 0 until mp4Arr.length()) {
                    val item = mp4Arr.optJSONObject(i) ?: continue
                    val furls = item.optJSONArray("freeflow_url") ?: continue
                    if (furls.length() == 0) continue
                    val u = furls.optString(0)
                    val t = item.optInt("filetype", 0)
                    if (u.isNotBlank() && t >= bestType) {
                        bestType = t
                        bestUrl = u
                    }
                }
                if (bestUrl.isBlank()) {
                    ResolvedStream("", "不可用", errorHint = "该 MV 暂无可用播放直链")
                } else {
                    val label = when {
                        bestType >= 50 -> "4K 超清 MV"
                        bestType >= 40 -> "1080P 高清 MV"
                        bestType >= 30 -> "720P MV"
                        else -> "标清 MV"
                    }
                    ResolvedStream(
                        url = bestUrl.replace("http://", "https://"),
                        qualityLabel = label,
                        headers = mapOf("Referer" to "https://y.qq.com/", "User-Agent" to ua)
                    )
                }
            }
        }.getOrElse { ResolvedStream("", "不可用", errorHint = "QQ MV 解析失败：${it.message}") }
    }

    private fun parseSongObject(obj: JSONObject?): MeloTrack? {
        if (obj == null) return null
        val mid = obj.optString("mid").ifBlank { obj.optString("songmid") }
        if (mid.isBlank()) return null
        val fileObj = obj.optJSONObject("file")
        val mediaMid = fileObj?.optString("media_mid").orEmpty().ifBlank { obj.optString("strMediaMid").ifBlank { mid } }
        val singersArr = obj.optJSONArray("singer")
        val artist = if (singersArr != null) {
            (0 until singersArr.length()).mapNotNull { singersArr.optJSONObject(it)?.optString("name") }
                .filter { it.isNotBlank() }.joinToString(" / ").ifBlank { "未知歌手" }
        } else "未知歌手"
        val albumObj = obj.optJSONObject("album")
        val albumMid = albumObj?.optString("mid").orEmpty().ifBlank { obj.optString("albummid") }
        val albumName = albumObj?.optString("name").orEmpty().ifBlank { obj.optString("albumname") }
        val cover = if (albumMid.isNotBlank()) "https://y.gtimg.cn/music/photo_new/T002R500x500M000$albumMid.jpg" else ""
        val mvVid = obj.optJSONObject("mv")?.optString("vid").orEmpty().ifBlank { obj.optString("vid") }
        val interval = obj.optLong("interval", 0L)
        val payPlay = obj.optJSONObject("pay")?.optInt("pay_play", 0) ?: 0
        return MeloTrack(
            id = mid,
            mediaMid = mediaMid,
            source = MusicSource.QQ,
            title = obj.optString("name").ifBlank { obj.optString("songname").ifBlank { "未知曲目" } },
            artist = artist,
            album = albumName,
            coverUrl = cover,
            durationMs = interval * 1000L,
            mvId = mvVid,
            isVip = payPlay > 0
        )
    }
}
