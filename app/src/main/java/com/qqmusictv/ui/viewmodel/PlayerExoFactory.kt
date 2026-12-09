package com.qqmusictv.ui.viewmodel

import android.app.ActivityManager
import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mp4.Mp4Extractor
import com.qqmusictv.media.BeatAwareRenderersFactory
import com.qqmusictv.media.BeatProcessor
import com.qqmusictv.media.GapConcealProcessor

/**
 * Decoupled ExoPlayer factory with low-memory (192 MB Dalvik heap) LoadControl tiering
 * and fast-start playback thresholds (650ms main / 500ms crossfade).
 */
@OptIn(UnstableApi::class)
internal object PlayerExoFactory {

    private fun isLowMemoryTier(context: Context): Boolean {
        val maxHeapMb = Runtime.getRuntime().maxMemory() / (1024L * 1024L)
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        return maxHeapMb <= 256L || (am?.isLowRamDevice == true)
    }

    fun aacPreferOmxSelector(log: (String, String) -> Unit): MediaCodecSelector =
        MediaCodecSelector { mimeType, secure, tunneling ->
            val infos = MediaCodecUtil.getDecoderInfos(mimeType, secure, tunneling)
            if (mimeType == MimeTypes.AUDIO_AAC) {
                log("CODEC", "aac decoders (secure=$secure): ${infos.joinToString { it.name }}")
                infos.sortedByDescending { it.name.startsWith("OMX.google.aac") }
            } else infos
        }

    fun buildMainExoPlayer(
        context: Context,
        beatProcessor: BeatProcessor,
        codecSelector: MediaCodecSelector,
    ): ExoPlayer {
        val lowMem = isLowMemoryTier(context)
        val httpFactory = DefaultHttpDataSource.Factory()
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(15_000)
            .setAllowCrossProtocolRedirects(true)
        val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)
        val extractorsFactory = DefaultExtractorsFactory()
            .setMp4ExtractorFlags(Mp4Extractor.FLAG_WORKAROUND_IGNORE_EDIT_LISTS)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                if (lowMem) 20_000 else 35_000,
                if (lowMem) 90_000 else 150_000,
                650,
                1_500,
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .setTargetBufferBytes((if (lowMem) 16 else 28) * 1024 * 1024)
            .build()

        return ExoPlayer.Builder(context)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setRenderersFactory(
                BeatAwareRenderersFactory(context, beatProcessor, GapConcealProcessor())
                    .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
                    .setEnableDecoderFallback(true)
                    .setMediaCodecSelector(codecSelector)
            )
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                false,
            )
            .setHandleAudioBecomingNoisy(false)
            .build().also { it.repeatMode = Player.REPEAT_MODE_OFF }
    }

    fun buildCrossfadeExoPlayer(
        context: Context,
        beatProcessor: BeatProcessor,
        codecSelector: MediaCodecSelector,
    ): ExoPlayer {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(15_000)
            .setAllowCrossProtocolRedirects(true)
        val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)
        val extractorsFactory = DefaultExtractorsFactory()
            .setMp4ExtractorFlags(Mp4Extractor.FLAG_WORKAROUND_IGNORE_EDIT_LISTS)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(12_000, 45_000, 500, 1_200)
            .setPrioritizeTimeOverSizeThresholds(true)
            .setTargetBufferBytes(12 * 1024 * 1024)
            .build()
        return ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory))
            .setLoadControl(loadControl)
            .setRenderersFactory(
                BeatAwareRenderersFactory(context, beatProcessor, GapConcealProcessor())
                    .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
                    .setEnableDecoderFallback(true)
                    .setMediaCodecSelector(codecSelector)
            )
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                false,
            )
            .setHandleAudioBecomingNoisy(false)
            .build().also { it.repeatMode = Player.REPEAT_MODE_OFF }
    }
}
