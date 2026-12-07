package com.poixtig.melo.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.poixtig.melo.data.model.PlayerStatsSnapshot
import com.poixtig.melo.data.model.ResolvedStream
import com.poixtig.melo.diag.MeloDiagnostics
import okhttp3.OkHttpClient

@OptIn(UnstableApi::class)
class MeloPlayerHost(
    context: Context,
    private val httpClient: OkHttpClient,
    private val onTrackEnded: () -> Unit,
    private val onStreamErrorNeedsRefresh: (reason: String) -> Unit
) {
    private val dataSourceFactory = OkHttpDataSource.Factory(httpClient)
    val exoPlayer: ExoPlayer

    @Volatile
    private var currentQualityLabel: String = "-"
    @Volatile
    private var currentSourceLabel: String = "-"
    @Volatile
    private var currentIsTrial: Boolean = false
    @Volatile
    private var currentHost: String = "-"
    @Volatile
    private var lastErrorMsg: String = ""
    @Volatile
    private var retriedOnceForCurrent: Boolean = false

    init {
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 45_000, 1_500, 3_000)
            .build()
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        exoPlayer = ExoPlayer.Builder(context.applicationContext)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttrs, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        exoPlayer.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    onTrackEnded()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val msg = "${error.errorCodeName}: ${error.message.orEmpty()}"
                lastErrorMsg = msg
                MeloDiagnostics.log("PLAYER", "Playback error: $msg")
                if (!retriedOnceForCurrent) {
                    retriedOnceForCurrent = true
                    onStreamErrorNeedsRefresh(msg)
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    MeloDiagnostics.log("PLAYER", "Video decoded ${videoSize.width}x${videoSize.height}")
                }
            }
        })
    }

    fun playStream(stream: ResolvedStream, sourceLabel: String) {
        if (stream.url.isBlank()) {
            lastErrorMsg = stream.errorHint ?: "无效播放链接"
            return
        }
        retriedOnceForCurrent = false
        lastErrorMsg = ""
        currentQualityLabel = stream.qualityLabel
        currentSourceLabel = sourceLabel
        currentIsTrial = stream.isTrial
        currentHost = runCatching { Uri.parse(stream.url).host ?: "-" }.getOrDefault("-")
        dataSourceFactory.setDefaultRequestProperties(stream.headers)
        exoPlayer.setMediaItem(MediaItem.fromUri(stream.url))
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    fun togglePlayPause() {
        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
    }

    fun seekTo(ms: Long) {
        exoPlayer.seekTo(ms.coerceAtLeast(0L))
    }

    fun seekRelative(deltaMs: Long) {
        val dur = exoPlayer.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        val target = (exoPlayer.currentPosition + deltaMs).coerceIn(0L, dur)
        exoPlayer.seekTo(target)
    }

    fun pauseForBackground() {
        if (exoPlayer.isPlaying || exoPlayer.playWhenReady) {
            exoPlayer.playWhenReady = false
            exoPlayer.pause()
            MeloDiagnostics.log("PLAYER", "Paused playback on Activity background transition")
        }
    }

    fun snapshotStats(): PlayerStatsSnapshot {
        val vf = exoPlayer.videoFormat
        val af = exoPlayer.audioFormat
        val res = if (vf != null && vf.width > 0) "${vf.width}x${vf.height}" else "纯音频"
        val vCodec = vf?.sampleMimeType?.substringAfter("/") ?: "-"
        val aCodec = af?.sampleMimeType?.substringAfter("/") ?: "-"
        val bufSec = ((exoPlayer.bufferedPosition - exoPlayer.currentPosition).coerceAtLeast(0L)) / 1000.0
        val state = when (exoPlayer.playbackState) {
            Player.STATE_BUFFERING -> "BUFFERING"
            Player.STATE_READY -> if (exoPlayer.isPlaying) "PLAYING" else "PAUSED"
            Player.STATE_ENDED -> "ENDED"
            else -> "IDLE"
        }
        return PlayerStatsSnapshot(
            sourceLabel = currentSourceLabel,
            qualityLabel = currentQualityLabel,
            isTrial = currentIsTrial,
            resolution = res,
            videoCodec = vCodec,
            audioCodec = aCodec,
            bufferedSec = bufSec,
            cdnHost = currentHost,
            playbackState = state,
            lastError = lastErrorMsg
        )
    }

    fun release() {
        exoPlayer.release()
    }
}
