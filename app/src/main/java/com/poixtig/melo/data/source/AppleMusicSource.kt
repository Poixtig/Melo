package com.poixtig.melo.data.source

import com.poixtig.melo.auth.MeloVault
import com.poixtig.melo.auth.StoredCredentials
import com.poixtig.melo.data.model.AccountProfile
import com.poixtig.melo.data.model.MeloPlaylist
import com.poixtig.melo.data.model.MeloTrack
import com.poixtig.melo.data.model.MusicSource
import com.poixtig.melo.data.model.ResolvedStream
import com.poixtig.melo.diag.MeloDiagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder

/**
 * Optional Apple Music extension engine using LAN-imported Developer Token + Media-User-Token.
 */
class AppleMusicSource(
    private val http: OkHttpClient,
    private val vault: MeloVault
) {
    fun getProfile(): AccountProfile {
        val st = vault.load(MusicSource.APPLE)
        val ok = st.developerToken.length > 20 && st.mediaUserToken.length > 20
        return AccountProfile(
            source = MusicSource.APPLE,
            loggedIn = ok,
            nickname = if (ok) st.nickname.ifBlank { "Apple Music 资料库" } else "",
            vipLabel = if (ok) "Token 已导入" else "",
            statusMessage = if (ok) "已通过局域网导入令牌" else "未配置（可在局域网控制台导入令牌）"
        )
    }

    fun persistTokens(developerToken: String, mediaUserToken: String, storefront: String = "cn"): AccountProfile {
        vault.save(
            MusicSource.APPLE,
            StoredCredentials(
                developerToken = developerToken.trim(),
                mediaUserToken = mediaUserToken.trim(),
                userId = storefront,
                nickname = "Apple Music ($storefront)",
                vipLabel = "扩展音源",
                lastRefreshMs = System.currentTimeMillis()
            )
        )
        MeloDiagnostics.log("APPLE_AUTH", "Imported Apple Music tokens for storefront=$storefront")
        return getProfile()
    }

    suspend fun getLibraryPlaylists(): List<MeloPlaylist> = withContext(Dispatchers.IO) {
        val st = vault.load(MusicSource.APPLE)
        if (st.developerToken.isBlank() || st.mediaUserToken.isBlank()) return@withContext emptyList()
        runCatching {
            val req = Request.Builder()
                .url("https://api.music.apple.com/v1/me/library/playlists?limit=50")
                .header("Authorization", "Bearer ${st.developerToken}")
                .header("Music-User-Token", st.mediaUserToken)
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("data") ?: return@use emptyList()
                val out = ArrayList<MeloPlaylist>(arr.length())
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val attr = o.optJSONObject("attributes") ?: continue
                    val art = attr.optJSONObject("artwork")?.optString("url").orEmpty()
                        .replace("{w}", "500").replace("{h}", "500")
                    out.add(
                        MeloPlaylist(
                            id = o.optString("id"),
                            source = MusicSource.APPLE,
                            title = attr.optString("name").ifBlank { "Apple 歌单" },
                            subtitle = "Apple Music 资料库",
                            coverUrl = art
                        )
                    )
                }
                out
            }
        }.getOrElse { emptyList() }
    }

    suspend fun searchCatalog(keyword: String): List<MeloTrack> = withContext(Dispatchers.IO) {
        val st = vault.load(MusicSource.APPLE)
        if (keyword.isBlank() || st.developerToken.isBlank()) return@withContext emptyList()
        val sf = st.userId.ifBlank { "cn" }
        runCatching {
            val q = URLEncoder.encode(keyword, "UTF-8")
            val req = Request.Builder()
                .url("https://api.music.apple.com/v1/catalog/$sf/search?types=songs&limit=20&term=$q")
                .header("Authorization", "Bearer ${st.developerToken}")
                .apply { if (st.mediaUserToken.isNotBlank()) header("Music-User-Token", st.mediaUserToken) }
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val arr = JSONObject(resp.body?.string().orEmpty())
                    .optJSONObject("results")?.optJSONObject("songs")?.optJSONArray("data")
                    ?: return@use emptyList()
                val out = ArrayList<MeloTrack>(arr.length())
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val attr = o.optJSONObject("attributes") ?: continue
                    val art = attr.optJSONObject("artwork")?.optString("url").orEmpty()
                        .replace("{w}", "500").replace("{h}", "500")
                    out.add(
                        MeloTrack(
                            id = o.optString("id"),
                            source = MusicSource.APPLE,
                            title = attr.optString("name"),
                            artist = attr.optString("artistName"),
                            album = attr.optString("albumName"),
                            coverUrl = art,
                            durationMs = attr.optLong("durationInMillis", 0L)
                        )
                    )
                }
                out
            }
        }.getOrElse { emptyList() }
    }

    suspend fun resolvePreview(track: MeloTrack): ResolvedStream = withContext(Dispatchers.IO) {
        val st = vault.load(MusicSource.APPLE)
        if (st.developerToken.isBlank()) {
            return@withContext ResolvedStream("", "未配置", errorHint = "请先在局域网控制台导入 Apple Music 令牌")
        }
        val sf = st.userId.ifBlank { "cn" }
        runCatching {
            val req = Request.Builder()
                .url("https://api.music.apple.com/v1/catalog/$sf/songs/${track.id}")
                .header("Authorization", "Bearer ${st.developerToken}")
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                val data = JSONObject(resp.body?.string().orEmpty()).optJSONArray("data")?.optJSONObject(0)
                val url = data?.optJSONObject("attributes")?.optJSONArray("previews")?.optJSONObject(0)?.optString("url").orEmpty()
                if (url.isNotBlank()) {
                    ResolvedStream(url = url, qualityLabel = "AAC 试听", isTrial = true)
                } else {
                    ResolvedStream("", "受限", errorHint = "Apple Music 完整流受 FairPlay DRM 保护，建议开启跨音源补救")
                }
            }
        }.getOrElse { ResolvedStream("", "失败", errorHint = "Apple Music 解析异常") }
    }
}
