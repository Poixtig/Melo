package com.qqmusictv.ui.viewmodel

import androidx.lifecycle.viewModelScope
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import com.qqmusictv.data.CrossfadePreferences
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal fun PlayerViewModel.maybeTriggerCrossfade(dur: Long, pos: Long) {
    val remaining = dur - pos
    val s = _state.value
    val nextIdx = s.queueIndex + 1
    val wrapsToStart = s.repeatMode == RepeatMode.All && nextIdx >= s.queue.size && s.queue.size > 1
    val hasNext = s.repeatMode != RepeatMode.One &&
        (s.userQueue.isNotEmpty() || nextIdx < s.queue.size || wrapsToStart)
    val configuredCrossfadeMs = crossfadeDurationMs
    if (dur <= 0 || remaining !in 1..configuredCrossfadeMs || !hasNext ||
        !CrossfadePreferences.isEnabled(s.crossfadeEnabled, configuredCrossfadeMs)) return

    val nextSong = s.userQueue.firstOrNull()
        ?: s.queue.getOrNull(nextIdx)
        ?: s.queue.firstOrNull().takeIf { wrapsToStart }
    if (cfWindowLoggedForSongId != s.queue.getOrNull(s.queueIndex)?.id) {
        webServer.addLog(
            "CFXO",
            "crossfade window: remaining=${remaining}ms next=${nextSong?.title} isFullStream=${s.isFullStream} enabled=${s.crossfadeEnabled} skip=${nextSong?.id == crossfadeSkipSongId}",
        )
    }
    val cur = s.queue.getOrNull(s.queueIndex)
    val sameAlbum = cur != null && nextSong != null &&
        (if (cur.albumId != null && nextSong.albumId != null) cur.albumId == nextSong.albumId
        else cur.albumName.isNotBlank() && cur.albumName == nextSong.albumName)
    val consecutive = cur?.trackNumber != null && nextSong?.trackNumber != null &&
        nextSong.trackNumber == cur.trackNumber + 1
    val gapless = sameAlbum && consecutive && s.userQueue.isEmpty()
    if (cfWindowLoggedForSongId != cur?.id) {
        cfWindowLoggedForSongId = cur?.id
        if (gapless) {
            webServer.addLog("CFXO", "gapless: same album consecutive tracks — no fade into ${nextSong?.title}")
        }
    }
    if (nextSong == null || !s.isFullStream || gapless || nextSong.id == crossfadeSkipSongId) return

    crossfadeInProgress = true
    val cfExo = buildCrossfadeExo().also { e ->
        e.volume = 0f
        e.setMediaItem(buildMediaItem(nextSong, repo.streamUrl(nextSong.id)))
        e.prepare()
        e.play()
    }
    val preFadeQueue = s.queue
    val preFadeIdx = s.queueIndex
    val preFadeUserQueue = s.userQueue
    val newUserQueue = if (s.userQueue.isNotEmpty()) s.userQueue.drop(1) else s.userQueue
    val newQueue = if (s.userQueue.isNotEmpty()) {
        s.queue.toMutableList().also { it.add((s.queueIndex + 1).coerceIn(0, it.size), nextSong) }
    } else s.queue
    val actualNextIdx = if (wrapsToStart && s.userQueue.isEmpty()) 0
    else (s.queueIndex + 1).coerceIn(0, newQueue.lastIndex)

    val errListener = object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            webServer.addLog("CFXO", "cfExo error: ${error.errorCodeName} — restoring old player")
            fadeJob?.cancel()
            crossfadeInProgress = false; crossfadeExo = null; cfExoErrListener = null
            crossfadeSkipSongId = nextSong.id
            cfExo.removeListener(this); cfExo.release()
            player.volume = 1f
            val prevSong = preFadeQueue.getOrNull(preFadeIdx)
            _state.update {
                it.copy(
                    currentSong = prevSong, song = prevSong, lyrics = emptyList(), motionUrl = null,
                    queue = preFadeQueue, queueIndex = preFadeIdx, userQueue = preFadeUserQueue,
                )
            }
            if (prevSong != null) { loadLyrics(prevSong.id); loadMotion(prevSong.id) }
        }
    }
    cfExoErrListener = errListener
    cfExo.addListener(errListener)
    crossfadeExo = cfExo
    val oldPlayer = player
    _state.update {
        it.copy(
            currentSong = nextSong, song = nextSong, lyrics = emptyList(), motionUrl = null,
            queue = newQueue, queueIndex = actualNextIdx, userQueue = newUserQueue,
            progressMs = 0L,
        )
    }
    loadLyrics(nextSong.id); loadMotion(nextSong.id)
    if (nextSong.artistId == null || nextSong.albumId == null) enrichSongIds(nextSong.id)
    val fadeDurationMs = remaining.coerceIn(300L, configuredCrossfadeMs)
    fadeJob?.cancel()
    fadeJob = viewModelScope.launch {
        val steps = 50
        val stepMs = fadeDurationMs / steps
        val startVol = oldPlayer.volume
        var beatPromoted = false
        for (i in 1..steps) {
            awaitFadePlayback()
            val frac = i.toFloat() / steps
            oldPlayer.volume = (startVol * (1f - frac)).coerceAtLeast(0f)
            cfExo.volume = frac.coerceAtMost(1f)
            if (!beatPromoted && frac >= 0.5f && cfExo.playbackState == Player.STATE_READY) {
                promoteCrossfadeBeat(); beatPromoted = true
            }
            delay(stepMs)
        }
        if (!crossfadeInProgress || crossfadeExo == null) {
            webServer.addLog("CFXO", "cfExo released during fade — aborting swap")
            return@launch
        }
        if (cfExo.playbackState == Player.STATE_BUFFERING) {
            val waitMs = if (serverPrefs.serverReachable) 8_000L else 0L
            webServer.addLog("CFXO", "cfExo buffering after fade — waiting ${waitMs}ms (reachable=${serverPrefs.serverReachable})")
            oldPlayer.volume = 1f
            val deadline = System.currentTimeMillis() + waitMs
            while (cfExo.playbackState == Player.STATE_BUFFERING &&
                System.currentTimeMillis() < deadline &&
                crossfadeInProgress) {
                delay(100)
                awaitFadePlayback()
            }
        }
        awaitFadePlayback()
        if (!crossfadeInProgress || crossfadeExo == null) {
            webServer.addLog("CFXO", "cfExo released while waiting for ready — aborting")
            return@launch
        }
        if (cfExo.playbackState == Player.STATE_READY) {
            val qSteps = 10
            repeat(qSteps) { i ->
                awaitFadePlayback()
                val f = (i + 1).toFloat() / qSteps
                oldPlayer.volume = (1f - f).coerceAtLeast(0f)
                cfExo.volume = f.coerceAtMost(1f)
                delay(100)
            }
            oldPlayer.removeListener(playerListener)
            oldPlayer.volume = 0f; oldPlayer.stop(); oldPlayer.release()
            cfExo.removeListener(errListener); cfExoErrListener = null
            cfExo.addListener(playerListener)
            swapCrossfadedPlayer(cfExo)
            promoteCrossfadeBeat()
            webServer.addLog("CFXO", "fade complete → cfExo isPlaying=${cfExo.isPlaying}")
            _state.update { it.copy(isPlaying = cfExo.isPlaying) }
            val sNow = _state.value
            val prefetchNext = sNow.userQueue.firstOrNull() ?: sNow.queue.getOrNull(sNow.queueIndex + 1)
            if (prefetchNext != null && prefetchRequestedForSongId != prefetchNext.id) {
                prefetchRequestedForSongId = prefetchNext.id; prefetchSong(prefetchNext)
            }
        } else {
            webServer.addLog("CFXO", "cfExo state=${cfExo.playbackState} — giving up, playing next directly")
            crossfadeInProgress = false; crossfadeExo = null; cfExoErrListener = null
            try { cfExo.removeListener(errListener); cfExo.stop(); cfExo.release() } catch (_: Exception) {}
            oldPlayer.volume = 1f
            playQueueItem(_state.value.queueIndex, skipFadeIn = true)
        }
    }
}
