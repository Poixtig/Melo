package com.poixtig.melo.data.source

import com.poixtig.melo.auth.MeloVault
import com.poixtig.melo.auth.StoredCredentials
import com.poixtig.melo.data.model.AccountProfile
import com.poixtig.melo.data.model.AudioQuality
import com.poixtig.melo.data.model.LyricLine
import com.poixtig.melo.data.model.MeloMvItem
import com.poixtig.melo.data.model.MeloPlaylist
import com.poixtig.melo.data.model.MeloTrack
import com.poixtig.melo.data.model.MusicSource
import com.poixtig.melo.data.model.QrPollResult
import com.poixtig.melo.data.model.QrSession
import com.poixtig.melo.data.model.ResolvedStream
import com.poixtig.melo.diag.MeloDiagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

class NeteaseMusicSource(
    private val http: OkHttpClient,
    private val vault: MeloVault
) {
    private val ua = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private fun currentCookie(): String {
        val raw = vault.load(MusicSource.NETEASE).cookie
        return if (raw.contains("os=")) raw else if (raw.isBlank()) "os=pc; appver=2.9.7" else "$raw; os=pc; appver=2.9.7"
    }

    private fun buildPost(url: String, params: Map<String, String>, cookieOverride: String? = null): Request {
        val form = FormBody.Builder()
        params.forEach { (k, v) -> form.add(k, v) }
        return Request.Builder()
            .url(url)
            .header("User-Agent", ua)
            .header("Referer", "https://music.163.com/")
            .header("Origin", "https://music.163.com")
            .header("Cookie", cookieOverride ?: currentCookie())
            .post(form.build())
            .build()
    }

    private fun buildGet(url: String): Request = Request.Builder()
        .url(url)
        .header("User-Agent", ua)
        .header("Referer", "https://music.163.com/")
        .header("Cookie", currentCookie())
        .get()
        .build()

    suspend fun createQrSession(): QrSession? = withContext(Dispatchers.IO) {
        runCatching {
            val req = buildPost("https://music.163.com/api/login/qrcode/unikey", mapOf("type" to "1"), "os=pc")
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val json = JSONObject(body)
                val unikey = json.optString("unikey")
                if (json.optInt("code") == 200 && unikey.isNotBlank()) {
                    MeloDiagnostics.log("NCM_AUTH", "QR unikey created")
                    QrSession(
                        source = MusicSource.NETEASE,
                        key = unikey,
                        qrContentUrl = "https://music.163.com/login?codekey=$unikey",
                        ttlSeconds = 180
                    )
                } else {
                    MeloDiagnostics.log("NCM_AUTH", "QR unikey failed code=${json.optInt("code")}")
                    null
                }
            }
        }.getOrNull()
    }

    suspend fun pollQrSession(unikey: String): QrPollResult = withContext(Dispatchers.IO) {
        runCatching {
            val req = buildPost(
                "https://music.163.com/api/login/qrcode/check",
                mapOf("type" to "1", "key" to unikey),
                "os=pc"
            )
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val json = JSONObject(body)
                val code = json.optInt("code", -1)
                val message = json.optString("message")
                val nickname = json.optString("nickname")
                val setCookies = resp.headers("Set-Cookie")
                val bodyCookie = json.optString("cookie")
                val merged = MeloCoreAlgorithms.mergeCookieHeaders(bodyCookie, setCookies)
                val res = MeloCoreAlgorithms.evaluateNeteaseQrPoll(code, message, merged, nickname)
                MeloDiagnostics.log("NCM_AUTH", "QR poll code=$code status=${res.status} hasMusicU=${res.hasValidSessionToken}")
                res
            }
        }.getOrElse { e ->
            MeloDiagnostics.log("NCM_AUTH", "QR poll error: ${e.message}")
            QrPollResult(
                status = com.poixtig.melo.data.model.QrPollStatus.ERROR,
                code = -1,
                message = "网络异常：${e.message ?: "请重试"}"
            )
        }
    }

    /**
     * Mandatory post-login verification: confirms real account.id > 0 (rejects guest state)
     * before writing encrypted credentials into MeloVault.
     */
    suspend fun verifyAndPersistCookie(cookieHeader: String): AccountProfile = withContext(Dispatchers.IO) {
        val musicU = MeloCoreAlgorithms.extractCookieValue(cookieHeader, "MUSIC_U")
        if (musicU.length < 10) {
            return@withContext AccountProfile(
                source = MusicSource.NETEASE,
                loggedIn = false,
                statusMessage = "Cookie 中缺少有效 MUSIC_U，已拒绝写入"
            )
        }
        val profile = fetchAccountProfile(cookieHeader)
        if (profile.loggedIn && profile.userId.isNotBlank()) {
            vault.save(
                MusicSource.NETEASE,
                StoredCredentials(
                    cookie = cookieHeader,
                    userId = profile.userId,
                    nickname = profile.nickname,
                    avatarUrl = profile.avatarUrl,
                    vipLabel = profile.vipLabel,
                    lastRefreshMs = System.currentTimeMillis()
                )
            )
            MeloDiagnostics.log("NCM_AUTH", "Verified & persisted account uid=${profile.userId}")
        } else {
            MeloDiagnostics.log("NCM_AUTH", "Account verification failed: ${profile.statusMessage}")
        }
        profile
    }

    suspend fun fetchAccountProfile(cookieOverride: String? = null): AccountProfile = withContext(Dispatchers.IO) {
        val stored = vault.load(MusicSource.NETEASE)
        val cookie = cookieOverride ?: stored.cookie
        if (cookie.isBlank()) {
            return@withContext AccountProfile(source = MusicSource.NETEASE, loggedIn = false, statusMessage = "未登录")
        }
        runCatching {
            val req = buildPost("https://music.163.com/api/nuser/account/get", emptyMap(), "$cookie; os=pc")
            http.newCall(req).execute().use { resp ->
                val json = JSONObject(resp.body?.string().orEmpty())
                val code = json.optInt("code", -1)
                if (code == 301 || code == 8821) {
                    return@use AccountProfile(
                        source = MusicSource.NETEASE,
                        loggedIn = false,
                        expired = true,
                        nickname = stored.nickname,
                        statusMessage = if (code == 8821) "触发风控校验（8821），请在官方 App 验证后重登" else "登录凭证已过期（301），请重新扫码"
                    )
                }
                val account = json.optJSONObject("account")
                val profile = json.optJSONObject("profile")
                val uid = account?.optLong("id", 0L) ?: 0L
                val anon = account?.optBoolean("anonimousUser", false) ?: true
                if (uid > 0L && !anon) {
                    val nick = profile?.optString("nickname").orEmpty().ifBlank { stored.nickname.ifBlank { "网易云用户" } }
                    val avatar = profile?.optString("avatarUrl").orEmpty()
                    val vipType = profile?.optInt("vipType", 0) ?: 0
                    val vipLabel = if (vipType > 0) "黑胶 VIP" else "普通会员"
                    AccountProfile(
                        source = MusicSource.NETEASE,
                        loggedIn = true,
                        expired = false,
                        userId = uid.toString(),
                        nickname = nick,
                        avatarUrl = avatar,
                        vipLabel = vipLabel,
                        lastRefreshMs = stored.lastRefreshMs,
                        statusMessage = "已登录"
                    )
                } else {
                    AccountProfile(
                        source = MusicSource.NETEASE,
                        loggedIn = false,
                        expired = stored.cookie.isNotBlank(),
                        statusMessage = "返回游客态，请重新扫码登录"
                    )
                }
            }
        }.getOrElse { e ->
            MeloDiagnostics.log("NCM_AUTH", "Account check error: ${e.message}")
            AccountProfile(
                source = MusicSource.NETEASE,
                loggedIn = stored.userId.isNotBlank(),
                userId = stored.userId,
                nickname = stored.nickname,
                avatarUrl = stored.avatarUrl,
                vipLabel = stored.vipLabel,
                lastRefreshMs = stored.lastRefreshMs,
                statusMessage = "离线缓存态"
            )
        }
    }

    /**
     * Background token renewal every 24h via /api/login/token/refresh.
     */
    suspend fun refreshTokenIfNeeded(force: Boolean = false): AccountProfile = withContext(Dispatchers.IO) {
        val stored = vault.load(MusicSource.NETEASE)
        if (stored.cookie.isBlank()) {
            return@withContext AccountProfile(source = MusicSource.NETEASE, loggedIn = false)
        }
        val elapsed = System.currentTimeMillis() - stored.lastRefreshMs
        if (!force && elapsed < 24L * 3600L * 1000L) {
            return@withContext fetchAccountProfile(stored.cookie)
        }
        runCatching {
            val req = buildPost("https://music.163.com/api/login/token/refresh", emptyMap(), "${stored.cookie}; os=pc")
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val json = JSONObject(body)
                val code = json.optInt("code", -1)
                if (code == 200) {
                    val merged = MeloCoreAlgorithms.mergeCookieHeaders(stored.cookie, resp.headers("Set-Cookie"))
                    vault.save(
                        MusicSource.NETEASE,
                        stored.copy(cookie = merged, lastRefreshMs = System.currentTimeMillis())
                    )
                    MeloDiagnostics.log("NCM_AUTH", "Token refreshed successfully")
                } else if (code == 301 || code == 8821) {
                    MeloDiagnostics.log("NCM_AUTH", "Token refresh rejected code=$code")
                    return@use AccountProfile(
                        source = MusicSource.NETEASE,
                        loggedIn = false,
                        expired = true,
                        nickname = stored.nickname,
                        statusMessage = "登录态已失效（$code），请重新扫码"
                    )
                }
                fetchAccountProfile()
            }
        }.getOrElse { fetchAccountProfile() }
    }

    suspend fun getUserPlaylists(uid: String): List<MeloPlaylist> = withContext(Dispatchers.IO) {
        if (uid.isBlank()) return@withContext emptyList()
        runCatching {
            val req = buildPost(
                "https://music.163.com/api/user/playlist",
                mapOf("uid" to uid, "limit" to "60", "offset" to "0")
            )
            http.newCall(req).execute().use { resp ->
                val json = JSONObject(resp.body?.string().orEmpty())
                val arr = json.optJSONArray("playlist") ?: return@use emptyList()
                val list = ArrayList<MeloPlaylist>(arr.length())
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optLong("id").toString()
                    val name = obj.optString("name")
                    val cover = obj.optString("coverImgUrl").replace("http://", "https://")
                    val count = obj.optInt("trackCount")
                    val creator = obj.optJSONObject("creator")?.optString("nickname").orEmpty()
                    val specialType = obj.optInt("specialType", 0)
                    list.add(
                        MeloPlaylist(
                            id = id,
                            source = MusicSource.NETEASE,
                            title = name,
                            subtitle = "$count 首 · $creator",
                            coverUrl = cover,
                            trackCount = count,
                            isLikedList = specialType == 5 || i == 0,
                            creator = creator
                        )
                    )
                }
                list
            }
        }.getOrElse {
            MeloDiagnostics.log("NCM_API", "getUserPlaylists failed: ${it.message}")
            emptyList()
        }
    }

    suspend fun getDiscoverPlaylists(): List<MeloPlaylist> = withContext(Dispatchers.IO) {
        runCatching {
            val req = buildGet("https://music.163.com/api/personalized/playlist?limit=16")
            http.newCall(req).execute().use { resp ->
                val json = JSONObject(resp.body?.string().orEmpty())
                val arr = json.optJSONArray("result") ?: return@use emptyList()
                val out = ArrayList<MeloPlaylist>(arr.length())
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    out.add(
                        MeloPlaylist(
                            id = o.optLong("id").toString(),
                            source = MusicSource.NETEASE,
                            title = o.optString("name"),
                            subtitle = "${o.optInt("trackCount")} 首",
                            coverUrl = o.optString("picUrl").replace("http://", "https://"),
                            trackCount = o.optInt("trackCount")
                        )
                    )
                }
                out
            }
        }.getOrElse { emptyList() }
    }

    /**
     * Full playlist loader: fetches ALL trackIds via /api/v6/playlist/detail
     * and hydrates them in batches of 200 via /api/v3/song/detail (zero 100-song cap).
     */
    suspend fun getPlaylistTracksFull(
        playlistId: String,
        onProgress: ((loaded: Int, total: Int) -> Unit)? = null
    ): List<MeloTrack> = withContext(Dispatchers.IO) {
        runCatching {
            val req = buildPost(
                "https://music.163.com/api/v6/playlist/detail",
                mapOf("id" to playlistId, "n" to "1000", "s" to "0")
            )
            val trackIds = ArrayList<Long>()
            val initialTracks = ArrayList<MeloTrack>()
            http.newCall(req).execute().use { resp ->
                val json = JSONObject(resp.body?.string().orEmpty())
                val pl = json.optJSONObject("playlist") ?: return@use
                val idsArr = pl.optJSONArray("trackIds")
                if (idsArr != null) {
                    for (i in 0 until idsArr.length()) {
                        val id = idsArr.optJSONObject(i)?.optLong("id", 0L) ?: 0L
                        if (id > 0L) trackIds.add(id)
                    }
                }
                val tracksArr = pl.optJSONArray("tracks")
                if (tracksArr != null) {
                    for (i in 0 until tracksArr.length()) {
                        parseSongObject(tracksArr.optJSONObject(i))?.let { initialTracks.add(it) }
                    }
                }
            }
            if (trackIds.isEmpty()) return@runCatching initialTracks
            if (initialTracks.size >= trackIds.size) {
                onProgress?.invoke(initialTracks.size, initialTracks.size)
                return@runCatching initialTracks
            }
            val pages = ArrayList<List<MeloTrack>>()
            val total = trackIds.size
            val chunkSize = 200
            var loaded = 0
            for (start in 0 until total step chunkSize) {
                val slice = trackIds.subList(start, minOf(start + chunkSize, total))
                val cArray = JSONArray()
                slice.forEach { cArray.put(JSONObject().put("id", it)) }
                val batchReq = buildPost("https://music.163.com/api/v3/song/detail", mapOf("c" to cArray.toString()))
                val batch = http.newCall(batchReq).execute().use { r ->
                    val j = JSONObject(r.body?.string().orEmpty())
                    val songs = j.optJSONArray("songs") ?: return@use emptyList()
                    val list = ArrayList<MeloTrack>(songs.length())
                    for (i in 0 until songs.length()) {
                        parseSongObject(songs.optJSONObject(i))?.let { list.add(it) }
                    }
                    list
                }
                pages.add(batch)
                loaded += batch.size
                onProgress?.invoke(loaded, total)
            }
            val merged = MeloCoreAlgorithms.mergeDeduplicatedTracks(pages)
            MeloDiagnostics.log("NCM_API", "Loaded full playlist $playlistId: ${merged.size}/$total tracks")
            merged
        }.getOrElse {
            MeloDiagnostics.log("NCM_API", "getPlaylistTracksFull failed: ${it.message}")
            emptyList()
        }
    }

    suspend fun searchTracks(keyword: String, limit: Int = 30): List<MeloTrack> = withContext(Dispatchers.IO) {
        if (keyword.isBlank()) return@withContext emptyList()
        runCatching {
            val req = buildPost(
                "https://music.163.com/api/cloudsearch/pc",
                mapOf("s" to keyword, "type" to "1", "limit" to limit.toString(), "offset" to "0")
            )
            http.newCall(req).execute().use { resp ->
                val json = JSONObject(resp.body?.string().orEmpty())
                val songs = json.optJSONObject("result")?.optJSONArray("songs") ?: return@use emptyList()
                val out = ArrayList<MeloTrack>(songs.length())
                for (i in 0 until songs.length()) {
                    parseSongObject(songs.optJSONObject(i))?.let { out.add(it) }
                }
                out
            }
        }.getOrElse { emptyList() }
    }

    suspend fun resolveStream(track: MeloTrack, quality: AudioQuality): ResolvedStream = withContext(Dispatchers.IO) {
        val levels = when (quality) {
            AudioQuality.MASTER -> listOf("jymaster", "sky", "lossless", "exhigh", "standard")
            AudioQuality.LOSSLESS -> listOf("lossless", "exhigh", "standard")
            AudioQuality.HIGH -> listOf("exhigh", "standard")
            AudioQuality.STANDARD -> listOf("standard")
        }
        for (lvl in levels) {
            val attempt = runCatching {
                val req = buildPost(
                    "https://music.163.com/api/song/enhance/player/url/v1",
                    mapOf("ids" to "[${track.id}]", "level" to lvl, "encodeType" to "flac")
                )
                http.newCall(req).execute().use { resp ->
                    val json = JSONObject(resp.body?.string().orEmpty())
                    val item = json.optJSONArray("data")?.optJSONObject(0) ?: return@use null
                    val url = item.optString("url").replace("http://", "https://")
                    if (url.isBlank() || url == "null") return@use null
                    val trialObj = item.optJSONObject("freeTrialInfo")
                    val trial = MeloCoreAlgorithms.detectTrial(
                        trialObj?.optLong("start"),
                        trialObj?.optLong("end")
                    )
                    val br = item.optInt("br", 0)
                    val levelLabel = when {
                        item.optString("level").equals("jymaster", true) -> "臻品母带"
                        item.optString("level").equals("lossless", true) || br >= 700_000 -> "SQ 无损 FLAC"
                        br >= 300_000 -> "HQ 320k"
                        else -> "标准 ${br / 1000}k"
                    }
                    MeloDiagnostics.log("NCM_STREAM", "Resolved ${track.id} level=$levelLabel trial=${trial.isTrial}")
                    ResolvedStream(
                        url = url,
                        qualityLabel = levelLabel,
                        isTrial = trial.isTrial,
                        trialStartMs = trial.startMs,
                        trialEndMs = trial.endMs,
                        headers = mapOf("Referer" to "https://music.163.com/", "User-Agent" to ua)
                    )
                }
            }.getOrNull()
            if (attempt != null) return@withContext attempt
        }
        ResolvedStream(url = "", qualityLabel = "不可用", errorHint = "网易云音源受版权或会员限制，暂无可播放直链")
    }

    suspend fun getLyrics(trackId: String): List<LyricLine> = withContext(Dispatchers.IO) {
        runCatching {
            val req = buildGet("https://music.163.com/api/song/lyric?id=$trackId&lv=1&kv=1&tv=-1")
            http.newCall(req).execute().use { resp ->
                val json = JSONObject(resp.body?.string().orEmpty())
                val main = json.optJSONObject("lrc")?.optString("lyric")
                val trans = json.optJSONObject("tlyric")?.optString("lyric")
                MeloLyricParser.parseBilingualLrc(main, trans)
            }
        }.getOrElse { emptyList() }
    }

    suspend fun getTopMvs(limit: Int = 24): List<MeloMvItem> = withContext(Dispatchers.IO) {
        runCatching {
            val req = buildGet("https://music.163.com/api/mv/toplist?limit=$limit&offset=0")
            http.newCall(req).execute().use { resp ->
                val json = JSONObject(resp.body?.string().orEmpty())
                val arr = json.optJSONArray("data") ?: return@use emptyList()
                val out = ArrayList<MeloMvItem>(arr.length())
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val mv = o.optJSONObject("mv")
                    val id = o.optLong("id").toString()
                    val artist = o.optString("artistName")
                    val cover = o.optString("cover").replace("http://", "https://")
                    val duration = o.optLong("duration", mv?.optLong("duration", 0L) ?: 0L)
                    out.add(
                        MeloMvItem(
                            id = id,
                            source = MusicSource.NETEASE,
                            title = o.optString("name"),
                            artist = artist,
                            coverUrl = cover,
                            durationMs = duration,
                            playCount = o.optLong("playCount", 0L),
                            resolutionLabel = "1080P HD"
                        )
                    )
                }
                out
            }
        }.getOrElse { emptyList() }
    }

    suspend fun resolveMvUrl(mvId: String): ResolvedStream = withContext(Dispatchers.IO) {
        for (res in listOf(1080, 720, 480)) {
            val found = runCatching {
                val req = buildPost(
                    "https://music.163.com/api/song/enhance/play/mv/url",
                    mapOf("id" to mvId, "r" to res.toString())
                )
                http.newCall(req).execute().use { resp ->
                    val json = JSONObject(resp.body?.string().orEmpty())
                    val data = json.optJSONObject("data") ?: return@use null
                    val url = data.optString("url").replace("http://", "https://")
                    if (url.isBlank() || url == "null") return@use null
                    ResolvedStream(
                        url = url,
                        qualityLabel = "${data.optInt("r", res)}P MV",
                        headers = mapOf("Referer" to "https://music.163.com/", "User-Agent" to ua)
                    )
                }
            }.getOrNull()
            if (found != null) return@withContext found
        }
        ResolvedStream(url = "", qualityLabel = "不可用", errorHint = "未获取到网易云 MV 播放地址")
    }

    private fun parseSongObject(obj: JSONObject?): MeloTrack? {
        if (obj == null) return null
        val id = obj.optLong("id", 0L)
        if (id <= 0L) return null
        val artistsArr = obj.optJSONArray("ar") ?: obj.optJSONArray("artists")
        val artistNames = buildList {
            if (artistsArr != null) {
                for (i in 0 until artistsArr.length()) {
                    val n = artistsArr.optJSONObject(i)?.optString("name").orEmpty()
                    if (n.isNotBlank()) add(n)
                }
            }
        }.joinToString(" / ").ifBlank { "未知歌手" }
        val al = obj.optJSONObject("al") ?: obj.optJSONObject("album")
        val cover = al?.optString("picUrl").orEmpty().replace("http://", "https://")
        val mv = obj.optLong("mv", obj.optLong("mvid", 0L))
        val fee = obj.optInt("fee", 0)
        return MeloTrack(
            id = id.toString(),
            source = MusicSource.NETEASE,
            title = obj.optString("name").ifBlank { "未知曲目" },
            artist = artistNames,
            album = al?.optString("name").orEmpty(),
            coverUrl = cover,
            durationMs = obj.optLong("dt", obj.optLong("duration", 0L)),
            mvId = if (mv > 0L) mv.toString() else "",
            isVip = fee == 1
        )
    }
}
