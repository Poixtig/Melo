package com.poixtig.melo.data.source

import com.poixtig.melo.auth.MeloVault
import com.poixtig.melo.data.model.AccountProfile
import com.poixtig.melo.data.model.AudioQuality
import com.poixtig.melo.data.model.LyricLine
import com.poixtig.melo.data.model.MeloMvItem
import com.poixtig.melo.data.model.MeloPlaylist
import com.poixtig.melo.data.model.MeloTrack
import com.poixtig.melo.data.model.MusicSource
import com.poixtig.melo.data.model.ResolvedStream
import com.poixtig.melo.data.prefs.MeloPrefs
import com.poixtig.melo.diag.MeloDiagnostics
import okhttp3.OkHttpClient

class MeloRepository(
    http: OkHttpClient,
    val vault: MeloVault,
    val prefs: MeloPrefs
) {
    val netease = NeteaseMusicSource(http, vault)
    val qq = QQMusicSource(http, vault)
    val apple = AppleMusicSource(http, vault)

    suspend fun refreshAllAccounts(): Map<MusicSource, AccountProfile> {
        val ncm = netease.refreshTokenIfNeeded(force = false)
        val qqProf = qq.fetchAccountProfile()
        val appleProf = apple.getProfile()
        return mapOf(
            MusicSource.NETEASE to ncm,
            MusicSource.QQ to qqProf,
            MusicSource.APPLE to appleProf
        )
    }

    suspend fun getPlaylists(source: MusicSource, account: AccountProfile?): Pair<List<MeloPlaylist>, List<MeloPlaylist>> {
        return when (source) {
            MusicSource.NETEASE -> {
                val mine = if (account?.loggedIn == true) netease.getUserPlaylists(account.userId) else emptyList()
                val discover = netease.getDiscoverPlaylists()
                Pair(mine, discover)
            }
            MusicSource.QQ -> {
                val mine = if (account?.loggedIn == true) qq.getUserPlaylists() else emptyList()
                val discover = qq.getDiscoverPlaylists()
                Pair(mine, discover)
            }
            MusicSource.APPLE -> {
                Pair(apple.getLibraryPlaylists(), emptyList())
            }
        }
    }

    suspend fun getPlaylistTracksFull(
        playlist: MeloPlaylist,
        onProgress: ((Int, Int) -> Unit)? = null
    ): List<MeloTrack> = when (playlist.source) {
        MusicSource.NETEASE -> netease.getPlaylistTracksFull(playlist.id, onProgress)
        MusicSource.QQ -> qq.getPlaylistTracksFull(playlist.id, onProgress)
        MusicSource.APPLE -> emptyList()
    }

    suspend fun searchTracks(source: MusicSource, keyword: String): List<MeloTrack> = when (source) {
        MusicSource.NETEASE -> netease.searchTracks(keyword)
        MusicSource.QQ -> qq.searchTracks(keyword)
        MusicSource.APPLE -> apple.searchCatalog(keyword)
    }

    suspend fun getTopMvs(source: MusicSource): List<MeloMvItem> = when (source) {
        MusicSource.NETEASE -> netease.getTopMvs()
        MusicSource.QQ -> qq.getTopMvs()
        MusicSource.APPLE -> netease.getTopMvs()
    }

    suspend fun resolveMvStream(source: MusicSource, mvId: String): ResolvedStream = when (source) {
        MusicSource.NETEASE -> netease.resolveMvUrl(mvId)
        MusicSource.QQ -> qq.resolveMvUrl(mvId)
        MusicSource.APPLE -> netease.resolveMvUrl(mvId)
    }

    suspend fun getLyrics(track: MeloTrack): List<LyricLine> = when (track.source) {
        MusicSource.NETEASE -> netease.getLyrics(track.id)
        MusicSource.QQ -> qq.getLyrics(track.id)
        MusicSource.APPLE -> emptyList()
    }

    /**
     * Resolves playback stream with optional cross-source rescue when a track is trial-only or unavailable.
     */
    suspend fun resolveTrackStream(track: MeloTrack, quality: AudioQuality): ResolvedStream {
        val primary = when (track.source) {
            MusicSource.NETEASE -> netease.resolveStream(track, quality)
            MusicSource.QQ -> qq.resolveStream(track, quality)
            MusicSource.APPLE -> apple.resolvePreview(track)
        }
        if (primary.url.isNotBlank() && !primary.isTrial) return primary
        if (!prefs.crossSourceRescue) return primary

        val altSource = if (track.source == MusicSource.NETEASE) MusicSource.QQ else MusicSource.NETEASE
        val query = "${track.title} ${track.artist.substringBefore("/")}".trim()
        val candidates = searchTracks(altSource, query)
        val matched = candidates.firstOrNull {
            it.title.equals(track.title, ignoreCase = true) ||
                it.title.contains(track.title, ignoreCase = true)
        } ?: candidates.firstOrNull()
        if (matched != null) {
            val rescued = when (altSource) {
                MusicSource.NETEASE -> netease.resolveStream(matched, quality)
                MusicSource.QQ -> qq.resolveStream(matched, quality)
                MusicSource.APPLE -> ResolvedStream("", "")
            }
            if (rescued.url.isNotBlank() && !rescued.isTrial) {
                MeloDiagnostics.log("RESCUE", "Rescued '${track.title}' via ${altSource.id} (${rescued.qualityLabel})")
                return rescued.copy(rescuedFrom = altSource)
            }
        }
        return primary
    }
}
