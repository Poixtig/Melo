package com.qqmusictv.ui.viewmodel

import com.qqmusictv.data.model.Song
import com.qqmusictv.data.network.LyricLine
import com.qqmusictv.data.repository.MusicRepository
import com.qqmusictv.media.InAppWebServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Coordinates lyrics caching, in-flight request deduplication, retry scheduling,
 * and empty-lyrics notice state independently from [PlayerViewModel].
 */
internal class LyricsCoordinator(
    private val scope: CoroutineScope,
    private val repo: MusicRepository,
    private val webServer: InAppWebServer,
    private val state: MutableStateFlow<PlayerState>,
) {
    private val failureNotice = LyricsFailureNotice(scope)
    private val cache = ConcurrentHashMap<String, List<LyricLine>>()
    private val inFlight = mutableMapOf<String, Deferred<List<LyricLine>>>()
    private var job: Job? = null
    private var loadGeneration = 0L

    init {
        scope.launch {
            failureNotice.status.collect { notice ->
                state.update { current ->
                    if (notice.songId != current.currentSong?.id || notice.generation < current.lyricsNoticeGeneration) {
                        current
                    } else {
                        current.copy(
                            lyricsNotice = notice.phase,
                            lyricsNoticeSongId = notice.songId,
                            lyricsNoticeGeneration = notice.generation,
                            emptyLyricsNoticeCompletedFor = notice.completedEmptySong,
                        )
                    }
                }
            }
        }
    }

    fun cached(songId: String): List<LyricLine>? = cache[songId]

    fun showWhenReady(songId: String, generation: Long) = failureNotice.showWhenReady(songId, generation)

    private fun fetchShared(
        id: String,
        title: String,
        artist: String,
        durationSec: Long,
    ): Deferred<List<LyricLine>> {
        cache[id]?.let { return CompletableDeferred(it) }
        inFlight[id]?.let { return it }
        val deferred = scope.async(start = CoroutineStart.LAZY) {
            try {
                val lines = repo.getLyrics(id, title, artist, durationSec).getOrElse { error ->
                    if (error is CancellationException) throw error
                    webServer.addLog("LYRICS", "fetch failed song=$id error=${error.javaClass.simpleName}")
                    emptyList()
                }
                if (lines.isNotEmpty()) cache[id] = lines
                lines
            } finally {
                if (inFlight[id] === currentCoroutineContext()[Job]) inFlight.remove(id)
            }
        }
        inFlight[id] = deferred
        deferred.start()
        return deferred
    }

    fun load(songId: String) {
        job?.cancel()
        failureNotice.beginSong(songId)
        state.update {
            it.copy(
                lyricsNotice = LyricsNoticePhase.Idle,
                lyricsNoticeSongId = songId,
                lyricsNoticeGeneration = failureNotice.generation,
                emptyLyricsNoticeCompletedFor = null,
                exhaustedEmptyLyricsFor = null,
            )
        }
        val generation = ++loadGeneration
        cache[songId]?.let { cached ->
            if (state.value.currentSong?.id == songId) state.update { it.copy(lyrics = cached) }
            return
        }
        val song = state.value.currentSong?.takeIf { it.id == songId } ?: return
        fun stillCurrent() = loadGeneration == generation &&
            state.value.currentSong?.id == songId && !state.value.isLiveRadio && !song.isMusicVideo

        job = scope.launch {
            fetchLyricsWithRetries(
                isCurrent = ::stillCurrent,
                fetch = {
                    val request = fetchShared(songId, song.title, song.artistName, song.durationMs / 1000)
                    try {
                        request.await()
                    } catch (e: CancellationException) {
                        request.cancel()
                        throw e
                    }
                },
                exhausted = {
                    if (stillCurrent() && state.value.lyrics.isEmpty()) {
                        state.update { it.copy(exhaustedEmptyLyricsFor = songId) }
                        failureNotice.finishEmpty()
                        webServer.addLog("LYRICS", "background retries finished song=$songId; notice eligible")
                    }
                },
                publish = { lines ->
                    state.update { if (stillCurrent()) it.copy(lyrics = lines) else it }
                },
                report = { attempt, count, error ->
                    failureNotice.report(attempt, count)
                    webServer.addLog(
                        "LYRICS",
                        "song=$songId attempt=$attempt/3 lines=$count" +
                            (error?.let { " error=${it.javaClass.simpleName}" } ?: "") +
                            if (count == 0 && attempt == 3) " exhausted" else "",
                    )
                },
            )
        }
    }

    fun prefetch(song: Song) {
        if (cache.containsKey(song.id) || inFlight.containsKey(song.id)) return
        fetchShared(song.id, song.title, song.artistName, song.durationMs / 1000)
    }

    fun cancel() {
        job?.cancel()
    }
}
