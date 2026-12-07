package com.poixtig.melo

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.poixtig.melo.data.model.AccountProfile
import com.poixtig.melo.data.model.AmbientBgMode
import com.poixtig.melo.data.model.AudioQuality
import com.poixtig.melo.data.model.LyricLine
import com.poixtig.melo.data.model.MeloMvItem
import com.poixtig.melo.data.model.MeloPlaylist
import com.poixtig.melo.data.model.MeloTrack
import com.poixtig.melo.data.model.MusicSource
import com.poixtig.melo.data.model.PlayMode
import com.poixtig.melo.data.model.PlayerStatsSnapshot
import com.poixtig.melo.data.model.PlaylistSortOrder
import com.poixtig.melo.data.model.ResolvedStream
import com.poixtig.melo.diag.MeloDiagnostics
import com.poixtig.melo.diag.MeloLanServer
import com.poixtig.melo.player.MeloPlayerHost
import com.poixtig.melo.ui.components.MeloAmbientBackground
import com.poixtig.melo.ui.screens.HomeTab
import com.poixtig.melo.ui.screens.MeloHomeScreen
import com.poixtig.melo.ui.screens.MeloPlayerScreen
import com.poixtig.melo.ui.screens.MeloPlaylistDetailScreen
import com.poixtig.melo.ui.screens.MeloQrLoginDialog
import com.poixtig.melo.ui.theme.MeloTheme
import com.poixtig.melo.update.UpdateInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class AppRoute { HOME, PLAYLIST, PLAYER }

class MainActivity : ComponentActivity() {

    private lateinit var app: MeloApp
    private lateinit var playerHost: MeloPlayerHost
    private lateinit var lanServer: MeloLanServer

    private var onAutoNextCallback: (() -> Unit)? = null
    private var onStreamRefreshCallback: ((String) -> Unit)? = null
    private var onLanImportedCallback: (suspend (MusicSource, String, String, String) -> Unit)? = null
    private var lastModalCloseMs: Long = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = application as MeloApp

        playerHost = MeloPlayerHost(
            context = this,
            httpClient = app.httpClient,
            onTrackEnded = { onAutoNextCallback?.invoke() },
            onStreamErrorNeedsRefresh = { reason -> onStreamRefreshCallback?.invoke(reason) }
        )

        lanServer = MeloLanServer(this) { source, cookie, devTok, mutTok ->
            lifecycleScope.launch {
                onLanImportedCallback?.invoke(source, cookie, devTok, mutTok)
            }
        }
        val lanUrl = lanServer.start()

        setContent {
            MeloTheme {
                val scope = rememberCoroutineScope()
                var route by remember { mutableStateOf(AppRoute.HOME) }
                var activeTab by remember { mutableStateOf(HomeTab.LIBRARY) }
                var activeSource by remember { mutableStateOf(app.prefs.activeSource) }
                var accounts by remember { mutableStateOf<Map<MusicSource, AccountProfile>>(emptyMap()) }
                var myPlaylists by remember { mutableStateOf<List<MeloPlaylist>>(emptyList()) }
                var discoverPlaylists by remember { mutableStateOf<List<MeloPlaylist>>(emptyList()) }
                var topMvs by remember { mutableStateOf<List<MeloMvItem>>(emptyList()) }
                var searchResults by remember { mutableStateOf<List<MeloTrack>>(emptyList()) }
                var isLoading by remember { mutableStateOf(false) }

                var openedPlaylist by remember { mutableStateOf<MeloPlaylist?>(null) }
                var playlistTracks by remember { mutableStateOf<List<MeloTrack>>(emptyList()) }
                var playlistProgress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
                var playlistSort by remember { mutableStateOf(PlaylistSortOrder.DEFAULT) }

                var queue by remember { mutableStateOf<List<MeloTrack>>(emptyList()) }
                var currentIndex by remember { mutableStateOf(-1) }
                var currentTrack by remember { mutableStateOf<MeloTrack?>(null) }
                var currentMv by remember { mutableStateOf<MeloMvItem?>(null) }
                var currentStream by remember { mutableStateOf<ResolvedStream?>(null) }
                var lyrics by remember { mutableStateOf<List<LyricLine>>(emptyList()) }

                var isPlaying by remember { mutableStateOf(false) }
                var positionMs by remember { mutableLongStateOf(0L) }
                var durationMs by remember { mutableLongStateOf(0L) }
                var stats by remember { mutableStateOf(PlayerStatsSnapshot()) }

                var audioQuality by remember { mutableStateOf(app.prefs.audioQuality) }
                var ambientBgMode by remember { mutableStateOf(app.prefs.ambientBgMode) }
                var playMode by remember { mutableStateOf(app.prefs.playMode) }
                var crossSourceRescue by remember { mutableStateOf(app.prefs.crossSourceRescue) }
                var stopOnBackground by remember { mutableStateOf(app.prefs.stopOnBackground) }
                var showStatsHud by remember { mutableStateOf(app.prefs.showStatsHud) }
                var sleepMinutesLeft by remember { mutableStateOf<Int?>(null) }

                var showQrLogin by remember { mutableStateOf(false) }
                var updateInfo by remember { mutableStateOf<UpdateInfo?>(null) }
                var updateStatusText by remember { mutableStateOf("") }

                fun reloadSourceData(src: MusicSource, accMap: Map<MusicSource, AccountProfile>) {
                    scope.launch {
                        isLoading = true
                        val (mine, disc) = app.repository.getPlaylists(src, accMap[src])
                        myPlaylists = mine
                        discoverPlaylists = disc
                        topMvs = app.repository.getTopMvs(src)
                        isLoading = false
                    }
                }

                fun playTrackAt(track: MeloTrack, list: List<MeloTrack>, openScreen: Boolean = true) {
                    currentMv = null
                    queue = list
                    currentIndex = list.indexOfFirst { it.uniqueKey == track.uniqueKey }.coerceAtLeast(0)
                    currentTrack = track
                    lyrics = emptyList()
                    if (openScreen) route = AppRoute.PLAYER
                    scope.launch {
                        val stream = app.repository.resolveTrackStream(track, audioQuality)
                        currentStream = stream
                        if (stream.url.isNotBlank()) {
                            playerHost.playStream(stream, track.source.displayName)
                        }
                        lyrics = app.repository.getLyrics(track)
                    }
                }

                fun playNextTrack() {
                    if (queue.isEmpty() || currentMv != null) return
                    val nextIdx = when (playMode) {
                        PlayMode.SINGLE -> currentIndex.coerceAtLeast(0)
                        PlayMode.SHUFFLE -> if (queue.size > 1) (queue.indices - currentIndex).random() else 0
                        PlayMode.SEQUENCE -> (currentIndex + 1) % queue.size
                    }
                    playTrackAt(queue[nextIdx], queue, openScreen = false)
                }

                fun playPrevTrack() {
                    if (queue.isEmpty() || currentMv != null) return
                    val prevIdx = if (currentIndex <= 0) queue.lastIndex else currentIndex - 1
                    playTrackAt(queue[prevIdx], queue, openScreen = false)
                }

                fun playMvItem(mv: MeloMvItem) {
                    currentMv = mv
                    route = AppRoute.PLAYER
                    scope.launch {
                        val stream = app.repository.resolveMvStream(mv.source, mv.id)
                        currentStream = stream
                        if (stream.url.isNotBlank()) {
                            playerHost.playStream(stream, "${mv.source.shortLabel} MV")
                        }
                    }
                }

                onAutoNextCallback = { playNextTrack() }
                onStreamRefreshCallback = { reason ->
                    MeloDiagnostics.log("PLAYER", "Auto re-fetching expired stream after error: $reason")
                    val t = currentTrack
                    val mv = currentMv
                    scope.launch {
                        if (mv != null) {
                            val fresh = app.repository.resolveMvStream(mv.source, mv.id)
                            currentStream = fresh
                            if (fresh.url.isNotBlank()) playerHost.playStream(fresh, "${mv.source.shortLabel} MV")
                        } else if (t != null) {
                            val fresh = app.repository.resolveTrackStream(t, audioQuality)
                            currentStream = fresh
                            if (fresh.url.isNotBlank()) playerHost.playStream(fresh, t.source.displayName)
                        }
                    }
                }
                onLanImportedCallback = { src, cookie, devTok, mutTok ->
                    val updatedProfile = when (src) {
                        MusicSource.QQ -> app.repository.qq.verifyAndPersistCookie(cookie)
                        MusicSource.NETEASE -> app.repository.netease.verifyAndPersistCookie(cookie)
                        MusicSource.APPLE -> app.repository.apple.persistTokens(devTok, mutTok)
                    }
                    val nextAccs = accounts.toMutableMap().apply { put(src, updatedProfile) }
                    accounts = nextAccs
                    if (src == activeSource) {
                        reloadSourceData(src, nextAccs)
                    }
                }

                // Startup: refresh credentials, load playlists & MVs, silent update check
                LaunchedEffect(Unit) {
                    val accMap = app.repository.refreshAllAccounts()
                    accounts = accMap
                    reloadSourceData(activeSource, accMap)
                    val upd = app.updater.checkForUpdate()
                    if (upd != null) {
                        updateInfo = upd
                        updateStatusText = if (upd.hasUpdate) "发现新版本 v${upd.latestVersion}（${upd.mirrorUsed}）" else "已是最新版本（${upd.mirrorUsed}）"
                    }
                }

                // Lightweight 350ms playback progress & HUD ticker
                LaunchedEffect(Unit) {
                    while (true) {
                        isPlaying = playerHost.exoPlayer.isPlaying
                        positionMs = playerHost.exoPlayer.currentPosition.coerceAtLeast(0L)
                        durationMs = playerHost.exoPlayer.duration.coerceAtLeast(0L)
                        if (showStatsHud) {
                            stats = playerHost.snapshotStats()
                        }
                        delay(350L)
                    }
                }

                // Sleep timer countdown
                LaunchedEffect(sleepMinutesLeft) {
                    val mins = sleepMinutesLeft ?: return@LaunchedEffect
                    if (mins <= 0) {
                        playerHost.pauseForBackground()
                        sleepMinutesLeft = null
                        return@LaunchedEffect
                    }
                    delay(60_000L)
                    sleepMinutesLeft = mins - 1
                }

                val bgCover = when (route) {
                    AppRoute.PLAYER -> currentTrack?.coverUrl
                    AppRoute.PLAYLIST -> openedPlaylist?.coverUrl ?: currentTrack?.coverUrl
                    AppRoute.HOME -> currentTrack?.coverUrl ?: myPlaylists.firstOrNull()?.coverUrl ?: discoverPlaylists.firstOrNull()?.coverUrl
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    MeloAmbientBackground(coverUrl = bgCover, mode = ambientBgMode)

                    when (route) {
                        AppRoute.HOME -> MeloHomeScreen(
                            activeTab = activeTab,
                            onSelectTab = { activeTab = it },
                            activeSource = activeSource,
                            accounts = accounts,
                            myPlaylists = myPlaylists,
                            discoverPlaylists = discoverPlaylists,
                            topMvs = topMvs,
                            searchResults = searchResults,
                            isLoading = isLoading,
                            currentTrack = currentTrack,
                            isPlaying = isPlaying,
                            audioQuality = audioQuality,
                            ambientBgMode = ambientBgMode,
                            crossSourceRescue = crossSourceRescue,
                            stopOnBackground = stopOnBackground,
                            showStatsHud = showStatsHud,
                            lanUrl = lanUrl,
                            updateInfo = updateInfo,
                            updateStatusText = updateStatusText,
                            onOpenPlaylist = { pl ->
                                openedPlaylist = pl
                                playlistTracks = emptyList()
                                playlistProgress = Pair(0, pl.trackCount.coerceAtLeast(100))
                                playlistSort = app.prefs.getPlaylistSort("${pl.source.id}_${pl.id}")
                                route = AppRoute.PLAYLIST
                                scope.launch {
                                    val full = app.repository.getPlaylistTracksFull(pl) { loaded, total ->
                                        playlistProgress = Pair(loaded, total)
                                    }
                                    playlistTracks = full
                                    playlistProgress = null
                                }
                            },
                            onPlayTrack = { t, list -> playTrackAt(t, list, openScreen = true) },
                            onPlayMv = { mv -> playMvItem(mv) },
                            onOpenPlayer = { route = AppRoute.PLAYER },
                            onSearch = { kw ->
                                scope.launch {
                                    isLoading = true
                                    searchResults = app.repository.searchTracks(activeSource, kw)
                                    isLoading = false
                                }
                            },
                            onSwitchSource = { src ->
                                activeSource = src
                                app.prefs.activeSource = src
                                reloadSourceData(src, accounts)
                            },
                            onSelectQuality = { q ->
                                audioQuality = q
                                app.prefs.audioQuality = q
                            },
                            onSelectAmbientBg = { m ->
                                ambientBgMode = m
                                app.prefs.ambientBgMode = m
                            },
                            onToggleCrossSourceRescue = {
                                crossSourceRescue = !crossSourceRescue
                                app.prefs.crossSourceRescue = crossSourceRescue
                            },
                            onToggleStopOnBackground = {
                                stopOnBackground = !stopOnBackground
                                app.prefs.stopOnBackground = stopOnBackground
                            },
                            onToggleStatsHud = {
                                showStatsHud = !showStatsHud
                                app.prefs.showStatsHud = showStatsHud
                            },
                            onOpenNeteaseQrLogin = { showQrLogin = true },
                            onLogoutSource = { src ->
                                app.vault.clear(src)
                                val nextAccs = accounts.toMutableMap().apply {
                                    put(src, AccountProfile(source = src, loggedIn = false, statusMessage = "已退出登录"))
                                }
                                accounts = nextAccs
                                reloadSourceData(activeSource, nextAccs)
                            },
                            onCheckUpdate = {
                                scope.launch {
                                    updateStatusText = "正在竞速检查多镜像源…"
                                    val upd = app.updater.checkForUpdate()
                                    updateInfo = upd
                                    updateStatusText = when {
                                        upd == null -> "检查失败，请稍后重试"
                                        upd.hasUpdate -> "发现新版本 v${upd.latestVersion}（${upd.mirrorUsed}）"
                                        else -> "当前已是最新版本（${upd.mirrorUsed}）"
                                    }
                                }
                            },
                            onInstallUpdate = { info ->
                                scope.launch {
                                    updateStatusText = "正在下载 v${info.latestVersion}…"
                                    val res = app.updater.downloadAndInstall(info) { pct ->
                                        updateStatusText = "正在下载 v${info.latestVersion}：$pct%"
                                    }
                                    if (res.isFailure) {
                                        updateStatusText = "下载失败：${res.exceptionOrNull()?.message}"
                                    }
                                }
                            }
                        )

                        AppRoute.PLAYLIST -> {
                            val pl = openedPlaylist
                            if (pl != null) {
                                MeloPlaylistDetailScreen(
                                    playlist = pl,
                                    tracks = playlistTracks,
                                    loadingProgress = playlistProgress,
                                    sortOrder = playlistSort,
                                    currentTrackId = currentTrack?.uniqueKey,
                                    onChangeSort = { order ->
                                        playlistSort = order
                                        app.prefs.setPlaylistSort("${pl.source.id}_${pl.id}", order)
                                    },
                                    onPlayTrack = { t, list -> playTrackAt(t, list, openScreen = true) },
                                    onPlayAll = { list, shuffle ->
                                        val finalList = if (shuffle) list.shuffled() else list
                                        if (finalList.isNotEmpty()) playTrackAt(finalList.first(), finalList, openScreen = true)
                                    },
                                    onWatchTrackMv = { t ->
                                        if (t.mvId.isNotBlank()) {
                                            playMvItem(
                                                MeloMvItem(
                                                    id = t.mvId,
                                                    source = t.source,
                                                    title = t.title,
                                                    artist = t.artist,
                                                    coverUrl = t.coverUrl,
                                                    durationMs = t.durationMs
                                                )
                                            )
                                        }
                                    },
                                    onBack = { route = AppRoute.HOME }
                                )
                            }
                        }

                        AppRoute.PLAYER -> MeloPlayerScreen(
                            exoPlayer = playerHost.exoPlayer,
                            currentTrack = currentTrack,
                            currentMv = currentMv,
                            currentStream = currentStream,
                            lyrics = lyrics,
                            isPlaying = isPlaying,
                            positionMs = positionMs,
                            durationMs = durationMs,
                            playMode = playMode,
                            audioQuality = audioQuality,
                            ambientBgMode = ambientBgMode,
                            showStatsHud = showStatsHud,
                            stats = stats,
                            sleepMinutesLeft = sleepMinutesLeft,
                            onTogglePlayPause = { playerHost.togglePlayPause() },
                            onPrev = { playPrevTrack() },
                            onNext = { playNextTrack() },
                            onCyclePlayMode = {
                                playMode = playMode.next()
                                app.prefs.playMode = playMode
                            },
                            onSeekTo = { playerHost.seekTo(it) },
                            onSeekRelative = { playerHost.seekRelative(it) },
                            onSelectQuality = { q ->
                                audioQuality = q
                                app.prefs.audioQuality = q
                                currentTrack?.let { t ->
                                    scope.launch {
                                        val stream = app.repository.resolveTrackStream(t, q)
                                        currentStream = stream
                                        if (stream.url.isNotBlank()) {
                                            val pos = playerHost.exoPlayer.currentPosition
                                            playerHost.playStream(stream, t.source.displayName)
                                            if (pos > 0) playerHost.seekTo(pos)
                                        }
                                    }
                                }
                            },
                            onSelectAmbientBg = { m ->
                                ambientBgMode = m
                                app.prefs.ambientBgMode = m
                            },
                            onWatchTrackMv = { t ->
                                if (t.mvId.isNotBlank()) {
                                    playMvItem(
                                        MeloMvItem(
                                            id = t.mvId,
                                            source = t.source,
                                            title = t.title,
                                            artist = t.artist,
                                            coverUrl = t.coverUrl,
                                            durationMs = t.durationMs
                                        )
                                    )
                                }
                            },
                            onSetSleepMinutes = { sleepMinutesLeft = it },
                            onToggleStatsHud = {
                                showStatsHud = !showStatsHud
                                app.prefs.showStatsHud = showStatsHud
                            },
                            onBack = {
                                if (currentMv != null) {
                                    currentMv = null
                                    playerHost.pauseForBackground()
                                    if (currentTrack == null) route = AppRoute.HOME
                                } else {
                                    route = if (openedPlaylist != null) AppRoute.PLAYLIST else AppRoute.HOME
                                }
                            }
                        )
                    }

                    if (showQrLogin) {
                        MeloQrLoginDialog(
                            netease = app.repository.netease,
                            onLoginSuccess = { verified ->
                                showQrLogin = false
                                lastModalCloseMs = System.currentTimeMillis()
                                val nextAccs = accounts.toMutableMap().apply { put(MusicSource.NETEASE, verified) }
                                accounts = nextAccs
                                if (activeSource == MusicSource.NETEASE) {
                                    reloadSourceData(MusicSource.NETEASE, nextAccs)
                                }
                            },
                            onDismiss = {
                                showQrLogin = false
                                lastModalCloseMs = System.currentTimeMillis()
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && System.currentTimeMillis() - lastModalCloseMs < 250L) {
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onPause() {
        super.onPause()
        if (app.prefs.stopOnBackground) {
            playerHost.pauseForBackground()
        }
    }

    override fun onStop() {
        super.onStop()
        if (app.prefs.stopOnBackground) {
            playerHost.pauseForBackground()
        }
    }

    override fun onDestroy() {
        lanServer.stop()
        playerHost.release()
        super.onDestroy()
    }
}
