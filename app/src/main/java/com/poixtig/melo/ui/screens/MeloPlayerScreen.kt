package com.poixtig.melo.ui.screens

import android.view.KeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.poixtig.melo.data.model.AmbientBgMode
import com.poixtig.melo.data.model.AudioQuality
import com.poixtig.melo.data.model.LyricLine
import com.poixtig.melo.data.model.MeloMvItem
import com.poixtig.melo.data.model.MeloTrack
import com.poixtig.melo.data.model.PlayMode
import com.poixtig.melo.data.model.PlayerStatsSnapshot
import com.poixtig.melo.data.model.ResolvedStream
import com.poixtig.melo.data.source.MeloLyricParser
import com.poixtig.melo.ui.components.MeloPillButton
import com.poixtig.melo.ui.components.formatDurationMs
import com.poixtig.melo.ui.theme.MeloColors
import kotlinx.coroutines.delay

@Composable
fun MeloPlayerScreen(
    exoPlayer: ExoPlayer,
    currentTrack: MeloTrack?,
    currentMv: MeloMvItem?,
    currentStream: ResolvedStream?,
    lyrics: List<LyricLine>,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    playMode: PlayMode,
    audioQuality: AudioQuality,
    ambientBgMode: AmbientBgMode,
    showStatsHud: Boolean,
    stats: PlayerStatsSnapshot,
    sleepMinutesLeft: Int?,
    onTogglePlayPause: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onCyclePlayMode: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekRelative: (Long) -> Unit,
    onSelectQuality: (AudioQuality) -> Unit,
    onSelectAmbientBg: (AmbientBgMode) -> Unit,
    onWatchTrackMv: (MeloTrack) -> Unit,
    onSetSleepMinutes: (Int?) -> Unit,
    onToggleStatsHud: () -> Unit,
    onBack: () -> Unit
) {
    var showDrawer by remember { mutableStateOf(false) }
    var lastInteractionMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var isImmersed by remember { mutableStateOf(false) }

    LaunchedEffect(isPlaying, showDrawer, lastInteractionMs) {
        isImmersed = false
        if (isPlaying && !showDrawer) {
            delay(6000L)
            isImmersed = true
        }
    }

    val isMvMode = currentMv != null

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { ev ->
                if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                    lastInteractionMs = System.currentTimeMillis()
                    isImmersed = false
                    val kc = ev.nativeKeyEvent.keyCode
                    if (kc == KeyEvent.KEYCODE_MENU) {
                        showDrawer = !showDrawer
                        return@onPreviewKeyEvent true
                    }
                    if (isMvMode && !showDrawer) {
                        when (kc) {
                            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                                onTogglePlayPause(); return@onPreviewKeyEvent true
                            }
                            KeyEvent.KEYCODE_DPAD_LEFT -> {
                                onSeekRelative(-10_000L); return@onPreviewKeyEvent true
                            }
                            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                onSeekRelative(10_000L); return@onPreviewKeyEvent true
                            }
                        }
                    }
                }
                false
            }
    ) {
        if (isMvMode) {
            // Fullscreen HD / 4K / HDR MV Surface
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        player = exoPlayer
                    }
                },
                update = { it.player = exoPlayer },
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            )
            AnimatedVisibility(
                visible = !isImmersed || !isPlaying,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xAA090A0E))
                        .padding(horizontal = 42.dp, vertical = 20.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(currentMv.title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            Text("${currentMv.artist} · ${currentStream?.qualityLabel ?: currentMv.resolutionLabel}", color = MeloColors.TextSecondary, fontSize = 13.sp)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            MeloPillButton(text = if (isPlaying) "❚❚ 暂停" else "▶ 播放", accent = true, onClick = onTogglePlayPause)
                            MeloPillButton(text = "返回音乐", onClick = onBack)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                    LinearProgressIndicator(
                        progress = { progress },
                        color = MeloColors.Accent,
                        trackColor = Color(0x33FFFFFF),
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp))
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(formatDurationMs(positionMs), color = MeloColors.TextSecondary, fontSize = 12.sp)
                        Text("左右键快进/快退 10 秒 · 返回键退出 MV", color = MeloColors.TextMuted, fontSize = 12.sp)
                        Text(formatDurationMs(durationMs), color = MeloColors.TextSecondary, fontSize = 12.sp)
                    }
                }
            }
        } else {
            // Minimalist Apple Music tvOS Now-Playing View
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 52.dp, vertical = 34.dp),
                horizontalArrangement = Arrangement.spacedBy(48.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left 44%: Artwork, clean metadata, subtle micro-badges, progress, 5-button bar
                Column(
                    modifier = Modifier
                        .weight(0.44f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.Center
                ) {
                    AnimatedVisibility(visible = !isImmersed, enter = fadeIn(), exit = fadeOut()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MeloPillButton(text = "← 返回", onClick = onBack)
                            MeloPillButton(text = "··· 更多", onClick = { showDrawer = true })
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.78f)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(22.dp))
                            .background(MeloColors.SurfaceElevated)
                    ) {
                        if (!currentTrack?.coverUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = currentTrack?.coverUrl,
                                contentDescription = currentTrack?.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    Spacer(Modifier.height(22.dp))
                    Text(
                        text = currentTrack?.title ?: "未选择曲目",
                        color = MeloColors.TextPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = currentTrack?.artist ?: "",
                        color = MeloColors.TextSecondary,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(Modifier.height(10.dp))
                    // Subtle micro-badges (quality / trial / rescued)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!currentStream?.qualityLabel.isNullOrBlank()) {
                            MicroBadge(currentStream!!.qualityLabel, Color(0x2EFFFFFF), MeloColors.TextPrimary)
                        }
                        if (currentStream?.isTrial == true) {
                            MicroBadge("试听中（45s）", Color(0x3DFBBF24), MeloColors.Warning)
                        }
                        if (currentStream?.rescuedFrom != null) {
                            MicroBadge("已由 ${currentStream.rescuedFrom.shortLabel} 补救", Color(0x3334D399), MeloColors.Success)
                        }
                        if (!currentStream?.errorHint.isNullOrBlank()) {
                            MicroBadge(currentStream!!.errorHint!!, Color(0x3DF87171), MeloColors.Danger)
                        }
                    }

                    Spacer(Modifier.height(18.dp))
                    val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                    LinearProgressIndicator(
                        progress = { progress },
                        color = Color.White,
                        trackColor = Color(0x33FFFFFF),
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp))
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(formatDurationMs(positionMs), color = MeloColors.TextSecondary, fontSize = 12.sp)
                        Text(formatDurationMs(durationMs), color = MeloColors.TextSecondary, fontSize = 12.sp)
                    }

                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MeloPillButton(text = "⏮", onClick = onPrev)
                        MeloPillButton(text = if (isPlaying) "❚❚ 暂停" else "▶ 播放", accent = true, onClick = onTogglePlayPause)
                        MeloPillButton(text = "⏭", onClick = onNext)
                        MeloPillButton(text = playMode.displayName.take(2), onClick = onCyclePlayMode)
                        if (!currentTrack?.mvId.isNullOrBlank()) {
                            MeloPillButton(text = "MV", onClick = { currentTrack?.let(onWatchTrackMv) })
                        }
                    }
                }

                // Right 56%: Large bilingual Apple Music scrolling lyrics (focusable to seek!)
                Box(
                    modifier = Modifier
                        .weight(0.56f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (lyrics.isEmpty()) {
                        Text(
                            text = "纯音乐或暂无同步歌词\n按遥控器菜单键可切换音质与睡眠定时",
                            color = MeloColors.TextMuted,
                            fontSize = 20.sp,
                            lineHeight = 32.sp
                        )
                    } else {
                        val activeIdx = remember(lyrics, positionMs) {
                            MeloLyricParser.findActiveIndex(lyrics, positionMs)
                        }
                        val listState = rememberLazyListState()
                        LaunchedEffect(activeIdx) {
                            if (activeIdx >= 0) {
                                listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0))
                            }
                        }
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(vertical = 120.dp),
                            verticalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            itemsIndexed(lyrics) { idx, line ->
                                val isCurrent = idx == activeIdx
                                var focused by remember { mutableStateOf(false) }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (focused) Color(0x28FFFFFF) else Color.Transparent)
                                        .onFocusChanged { focused = it.isFocused }
                                        .focusable()
                                        .onPreviewKeyEvent { ev ->
                                            if (ev.nativeKeyEvent.action == KeyEvent.ACTION_UP &&
                                                (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)
                                            ) {
                                                onSeekTo(line.timeMs)
                                                true
                                            } else false
                                        }
                                        .clickable { onSeekTo(line.timeMs) }
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = line.text,
                                        color = if (isCurrent || focused) Color.White else Color(0x66FFFFFF),
                                        fontSize = if (isCurrent) 27.sp else 20.sp,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                        lineHeight = if (isCurrent) 36.sp else 28.sp
                                    )
                                    if (line.translation.isNotBlank()) {
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = line.translation,
                                            color = if (isCurrent) Color(0xCCFFFFFF) else Color(0x4DFFFFFF),
                                            fontSize = if (isCurrent) 17.sp else 14.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Stats-for-Nerds HUD (SmartTube style, toggleable)
        if (showStatsHud) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(24.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xC8090A0E))
                    .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                Text("Melo Stats HUD", color = MeloColors.Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text("音源: ${stats.sourceLabel} · ${stats.qualityLabel}", color = Color.White, fontSize = 11.sp)
                Text("解码: V=${stats.videoCodec} (${stats.resolution}) / A=${stats.audioCodec}", color = MeloColors.TextSecondary, fontSize = 11.sp)
                Text("缓冲: %.1fs · 状态: ${stats.playbackState}".format(stats.bufferedSec), color = MeloColors.TextSecondary, fontSize = 11.sp)
                Text("CDN: ${stats.cdnHost}", color = MeloColors.TextMuted, fontSize = 11.sp)
            }
        }

        // MENU / `···` Glass Drawer (Quality, Ambient BG, Sleep Timer, HUD)
        AnimatedVisibility(
            visible = showDrawer,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(380.dp)
                    .background(Color(0xEB12141D))
                    .border(1.dp, Color(0x2EFFFFFF))
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("播放与音质设置", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    MeloPillButton(text = "关闭", onClick = { showDrawer = false })
                }

                Text("音质偏好（即时重取链生效）", color = MeloColors.TextSecondary, fontSize = 13.sp)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AudioQuality.entries.forEach { q ->
                        MeloPillButton(
                            text = q.displayName,
                            selected = audioQuality == q,
                            accent = audioQuality == q,
                            onClick = { onSelectQuality(q) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Text("背景流光模式", color = MeloColors.TextSecondary, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AmbientBgMode.entries.forEach { m ->
                        MeloPillButton(
                            text = m.displayName.take(4),
                            selected = ambientBgMode == m,
                            accent = ambientBgMode == m,
                            onClick = { onSelectAmbientBg(m) }
                        )
                    }
                }

                Text("睡眠定时（当前：${sleepMinutesLeft?.let { "${it}分钟" } ?: "关闭"}）", color = MeloColors.TextSecondary, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MeloPillButton(text = "关", selected = sleepMinutesLeft == null, onClick = { onSetSleepMinutes(null) })
                    MeloPillButton(text = "15m", selected = sleepMinutesLeft == 15, onClick = { onSetSleepMinutes(15) })
                    MeloPillButton(text = "30m", selected = sleepMinutesLeft == 30, onClick = { onSetSleepMinutes(30) })
                    MeloPillButton(text = "60m", selected = sleepMinutesLeft == 60, onClick = { onSetSleepMinutes(60) })
                }

                MeloPillButton(
                    text = "Stats 诊断 HUD：${if (showStatsHud) "已开启" else "已关闭"}",
                    selected = showStatsHud,
                    onClick = onToggleStatsHud,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun MicroBadge(text: String, bg: Color, fg: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text = text, color = fg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}
