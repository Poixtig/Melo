package com.qqmusictv.ui.viewmodel

import android.util.Log
import androidx.annotation.OptIn
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Metadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.PrivFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.id3.UrlLinkFrame
import com.qqmusictv.R
import com.qqmusictv.data.model.Song
import com.qqmusictv.i18n.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Live radio stations (isLive=true). Fixed set — these stream a live Widevine HLS
// feed via /v1/play/assets, unlike personal/genre stations which return a next-tracks song queue.
internal val LIVE_STATION_IDS = setOf(
    "ra.978194965",   // Station 1
    "ra.1498155548",  // Station Hits
    "ra.1498157166",  // Station Country
    "ra.1740613864",  // Station Uno
    "ra.1740614260",  // Station Chill
    "ra.1740613859",  // Station Club
    "ra.1534941676",  // Station TV (video)
)

internal fun PlayerViewModel.showStationLaunch(
    request: Long,
    id: String,
    title: String,
    artwork: String?,
    openPlayer: Boolean = true,
) {
    pause()
    ++playGen
    sourcePreparation.cancel(); attachedSourceGeneration = -1; awaitingSongStart = null
    pendingRestore = null; failedPreparationSongId = null
    radioRetryJob?.cancel(); radioRetryJob = null
    prefetchJob?.cancel()
    stationJob?.cancel(); stationJob = null
    fadeJob?.cancel(); fadeJob = null; crossfadeInProgress = false
    crossfadeExo?.let { cf -> cfExoErrListener?.let { cf.removeListener(it) }; cf.stop(); cf.release() }
    crossfadeExo = null; cfExoErrListener = null
    player.stop(); player.clearMediaItems(); player.volume = 1f; player.repeatMode = Player.REPEAT_MODE_OFF
    clearVideoRequest()
    _state.update {
        it.copy(
            stationLaunch = StationLaunch(request, id, title.ifBlank { "QQ音乐 Radio" }, artwork),
            isPlaying = false,
            isLoading = true,
        )
    }
    if (openPlayer) _userPlaybackRequests.value++
}

internal fun PlayerViewModel.reserveStationRequestImpl(id: String, title: String, artwork: String?): Long {
    val request = beginPlaybackSelection()
    showStationLaunch(request, id, title, artwork)
    return request
}

internal fun PlayerViewModel.failStationIfCurrentImpl(request: Long) {
    if (!playbackRequests.isCurrent(request)) return
    _state.update { state ->
        state.stationLaunch?.takeIf { it.request == request }?.let {
            state.copy(stationLaunch = it.copy(failed = true), isLoading = false, isPlaying = false)
        } ?: state
    }
}

internal fun PlayerViewModel.watchStationRequestImpl(request: Long, job: Job) {
    if (!playbackRequests.isCurrent(request)) { job.cancel(); return }
    stationJob = job
    job.invokeOnCompletion { if (playbackRequests.isCurrent(request)) failStationIfCurrentImpl(request) }
}

internal fun PlayerViewModel.playStationImpl(
    stationId: String,
    stationArt: String? = null,
    stationTitle: String = "QQ音乐 Radio",
    openPlayer: Boolean = true,
) {
    requestAudioFocus()
    if (stationId in LIVE_STATION_IDS) { playLiveStationImpl(stationId, stationArt, stationTitle, openPlayer); return }
    val request = playbackRequests.station(stationId)
    if (request == null) {
        webServer.addLog("PLR", "station request already pending; ignored duplicate")
        return
    }
    showStationLaunch(request, stationId, stationTitle, stationArt, openPlayer)
    webServer.addLog("PLR", "station queue requested revision=$request")
    stationJob = viewModelScope.launch {
        try {
            val songs = repo.getStationTracks(stationId).getOrDefault(emptyList())
            currentCoroutineContext().ensureActive()
            if (!playbackRequests.isCurrent(request)) {
                webServer.addLog("PLR", "discarded stale station queue revision=$request")
                return@launch
            }
            stationJob = null
            playbackRequests.finishStation(request)
            if (songs.isNotEmpty()) playAlbum(songs, openPlayer = false)
            else stationJob = launchLiveStation(request, stationId, stationArt, stationTitle)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            failStationIfCurrentImpl(request)
            toast(tr(R.string.msg_032))
        } finally {
            playbackRequests.finishStation(request)
        }
    }
}

internal fun PlayerViewModel.createSongStationImpl(song: Song): Job {
    val request = reserveStationRequestImpl("song-station:${song.id}", tr(R.string.msg_033, song.title), song.artworkUrl(600))
    return viewModelScope.launch {
        val catId = song.id.filter { it.isDigit() }.ifEmpty { song.id }
        currentCoroutineContext().ensureActive()
        if (!playbackRequests.isCurrent(request)) return@launch
        if (catId.isEmpty()) { failStationIfCurrentImpl(request); toast(tr(R.string.msg_034, song.title)); return@launch }
        toast(tr(R.string.msg_035, song.title))
        playStationImpl("ra.$catId", song.artworkUrl(600), tr(R.string.msg_033, song.title), openPlayer = false)
    }.also { watchStationRequestImpl(request, it) }
}

internal fun PlayerViewModel.playGenreStationImpl(genreId: String): Job {
    val request = beginPlaybackSelection()
    return viewModelScope.launch {
        val songs = repo.getGenreStation(genreId).getOrDefault(emptyList())
        currentCoroutineContext().ensureActive()
        if (playbackRequests.isCurrent(request) && songs.isNotEmpty()) playAlbum(songs, shuffle = true)
    }
}

@OptIn(UnstableApi::class)
internal fun PlayerViewModel.playInternetRadioImpl(name: String, streamUrl: String, subtitle: String = tr(R.string.msg_036)) {
    beginPlaybackSelection()
    ++playGen; sourcePreparation.cancel(); attachedSourceGeneration = playGen
    awaitingSongStart = null
    lastErrorKey = null
    prefetchJob?.cancel()
    val fakeSong = Song(
        id = "radio:$streamUrl", title = name, artistName = subtitle,
        albumName = "", durationMs = 0L, artworkUrl = null, artworkBgColor = null,
        previewUrl = null, hasLyrics = false,
    )
    _state.update {
        it.copy(
            queue = listOf(fakeSong), currentSong = fakeSong, song = fakeSong, queueIndex = 0,
            lyrics = emptyList(), isFullStream = true, motionUrl = null, isLiveRadio = true, userQueue = emptyList(),
        )
    }
    player.setMediaItem(buildMediaItem(fakeSong, streamUrl))
    player.prepare()
    player.volume = 1f
    player.play()
}

@OptIn(UnstableApi::class)
internal fun PlayerViewModel.onRadioMetadata(metadata: Metadata) {
    if (!radioActive) return
    if (_state.value.stationLaunch?.let { player.currentMediaItem?.mediaId != it.id } == true) return
    var title: String? = null
    var artist: String? = null
    var album: String? = null
    var art: String? = null
    var adamId: String? = null
    for (i in 0 until metadata.length()) {
        when (val e = metadata.get(i)) {
            is TextInformationFrame -> {
                val v = e.values.firstOrNull()
                when (e.id) {
                    "TIT2", "TT2" -> title = v
                    "TPE1", "TP1" -> artist = v
                    "TALB", "TAL" -> album = v
                }
            }
            is UrlLinkFrame ->
                if (e.id == "WXXX") { if (art == null || e.url.contains("1400")) art = e.url }
            is PrivFrame ->
                if (e.owner == "com.apple.radio.adamid")
                    adamId = String(e.privateData, Charsets.US_ASCII).filter { it.isDigit() }.ifEmpty { null }
        }
    }
    if (title == null && artist == null) return
    val cur = _state.value.currentSong
    if (cur != null && cur.title == title && cur.artistName == artist) return
    _state.update {
        val c = it.currentSong ?: return@update it
        val s = c.copy(
            id = adamId ?: c.id,
            title = title ?: c.title,
            artistName = artist ?: c.artistName,
            albumName = album ?: c.albumName,
            artworkUrl = art ?: c.artworkUrl,
        )
        it.copy(currentSong = s, song = s, queue = listOf(s), motionUrl = null, stationLaunch = null)
    }
}

internal fun PlayerViewModel.playLiveStationImpl(
    stationId: String,
    stationArt: String? = null,
    stationTitle: String = "QQ音乐 Radio",
    openPlayer: Boolean = true,
): Job {
    val request = beginPlaybackSelection()
    showStationLaunch(request, stationId, stationTitle, stationArt, openPlayer)
    return launchLiveStation(request, stationId, stationArt, stationTitle).also { stationJob = it }
}

internal fun PlayerViewModel.launchLiveStation(
    request: Long,
    stationId: String,
    stationArt: String?,
    stationTitle: String,
): Job = viewModelScope.launch {
    try {
        val info = repo.getStationStream(stationId).getOrNull() ?: run { failStationIfCurrentImpl(request); return@launch }
        currentCoroutineContext().ensureActive()
        if (!playbackRequests.isCurrent(request)) return@launch
        val url = info.liveStreamUrl ?: run { failStationIfCurrentImpl(request); return@launch }
        ++playGen; sourcePreparation.cancel(); attachedSourceGeneration = playGen
        awaitingSongStart = null
        Log.d("PlayerVM", "playLiveStation id=$stationId url=${url.take(80)}")
        lastErrorKey = null
        val art = stationArt ?: radioStationArt
        radioStationArt = art
        val fakeSong = Song(
            id = stationId, title = stationTitle, artistName = "QQ音乐",
            albumName = "", durationMs = 0L, artworkUrl = art, artworkBgColor = null,
            previewUrl = null, hasLyrics = false,
        )
        _state.update {
            it.copy(
                queue = listOf(fakeSong), currentSong = fakeSong, song = fakeSong, queueIndex = 0,
                lyrics = emptyList(), isFullStream = true, motionUrl = null, isLiveRadio = true,
                userQueue = emptyList(), radioStationArt = art,
            )
        }
        currentCoroutineContext().ensureActive()
        if (!playbackRequests.isCurrent(request)) return@launch
        player.setMediaItem(buildMediaItem(fakeSong, url))
        player.prepare()
        player.play()
    } catch (error: Exception) {
        if (error is CancellationException) throw error
        failStationIfCurrentImpl(request)
        toast(tr(R.string.msg_032))
    }
}
