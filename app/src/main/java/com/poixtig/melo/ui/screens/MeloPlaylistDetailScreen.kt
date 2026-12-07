package com.poixtig.melo.ui.screens

import android.view.KeyEvent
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import coil.compose.AsyncImage
import com.poixtig.melo.data.model.MeloPlaylist
import com.poixtig.melo.data.model.MeloTrack
import com.poixtig.melo.data.model.PlaylistSortOrder
import com.poixtig.melo.data.source.MeloCoreAlgorithms
import com.poixtig.melo.ui.components.MeloPillButton
import com.poixtig.melo.ui.components.formatDurationMs
import com.poixtig.melo.ui.theme.MeloColors

@Composable
fun MeloPlaylistDetailScreen(
    playlist: MeloPlaylist,
    tracks: List<MeloTrack>,
    loadingProgress: Pair<Int, Int>?,
    sortOrder: PlaylistSortOrder,
    currentTrackId: String?,
    onChangeSort: (PlaylistSortOrder) -> Unit,
    onPlayTrack: (MeloTrack, List<MeloTrack>) -> Unit,
    onPlayAll: (List<MeloTrack>, Boolean) -> Unit,
    onWatchTrackMv: (MeloTrack) -> Unit,
    onBack: () -> Unit
) {
    val displayed = remember(tracks, sortOrder) {
        MeloCoreAlgorithms.sortTracks(tracks, sortOrder)
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 46.dp, vertical = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(36.dp)
    ) {
        // Left Pane (35%): Apple Music style fixed artwork & actions
        Column(
            modifier = Modifier
                .weight(0.35f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.Top
        ) {
            MeloPillButton(text = "← 返回", onClick = onBack)
            Spacer(Modifier.height(20.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.86f)
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(MeloColors.SurfaceElevated)
            ) {
                if (playlist.coverUrl.isNotBlank()) {
                    AsyncImage(
                        model = playlist.coverUrl,
                        contentDescription = playlist.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = playlist.title,
                color = MeloColors.TextPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(6.dp))
            val statusLine = when {
                loadingProgress != null -> "正在后台全量分页加载：${loadingProgress.first} / ${loadingProgress.second} 首…"
                else -> "${playlist.source.displayName} · 共 ${displayed.size} 首"
            }
            Text(text = statusLine, color = MeloColors.TextSecondary, fontSize = 13.sp)
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MeloPillButton(
                    text = "▶ 播放全部",
                    accent = true,
                    onClick = { if (displayed.isNotEmpty()) onPlayAll(displayed, false) }
                )
                MeloPillButton(
                    text = "🔀 随机",
                    onClick = { if (displayed.isNotEmpty()) onPlayAll(displayed, true) }
                )
            }
            Spacer(Modifier.height(12.dp))
            val nextSort = PlaylistSortOrder.entries[(sortOrder.ordinal + 1) % PlaylistSortOrder.entries.size]
            MeloPillButton(
                text = "排序：${sortOrder.displayName}",
                onClick = { onChangeSort(nextSort) }
            )
        }

        // Right Pane (65%): Full track list
        Column(
            modifier = Modifier
                .weight(0.65f)
                .fillMaxHeight()
        ) {
            if (displayed.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (loadingProgress != null) "正在拉取歌单全量曲目…" else "该歌单暂无可显示曲目",
                        color = MeloColors.TextSecondary,
                        fontSize = 16.sp
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(bottom = 32.dp)
                ) {
                    itemsIndexed(displayed, key = { idx, t -> "${idx}_${t.uniqueKey}" }) { index, track ->
                        PlaylistTrackRow(
                            index = index + 1,
                            track = track,
                            isCurrent = track.uniqueKey == currentTrackId,
                            onClick = { onPlayTrack(track, displayed) },
                            onWatchMv = if (track.mvId.isNotBlank()) ({ onWatchTrackMv(track) }) else null
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistTrackRow(
    index: Int,
    track: MeloTrack,
    isCurrent: Boolean,
    onClick: () -> Unit,
    onWatchMv: (() -> Unit)?
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(
                when {
                    focused -> Color(0x36FFFFFF)
                    isCurrent -> MeloColors.AccentSoft
                    else -> Color(0x40151822)
                }
            )
            .border(
                width = if (focused) 2.dp else 0.dp,
                color = if (focused) MeloColors.FocusBorder else Color.Transparent,
                shape = RoundedCornerShape(12.dp)
            )
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.nativeKeyEvent.action == KeyEvent.ACTION_UP &&
                    (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)
                ) {
                    onClick()
                    true
                } else false
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (isCurrent) "♫" else "%02d".format(index),
            color = if (isCurrent) MeloColors.Accent else MeloColors.TextMuted,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(34.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = track.title,
                    color = if (isCurrent) MeloColors.Accent else MeloColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (track.mvId.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0x33FA2D48))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text("MV", color = MeloColors.Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Text(
                text = if (track.album.isNotBlank()) "${track.artist} · ${track.album}" else track.artist,
                color = MeloColors.TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (onWatchMv != null && focused) {
            Spacer(Modifier.width(10.dp))
            MeloPillButton(text = "看 MV", onClick = onWatchMv)
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = formatDurationMs(track.durationMs),
            color = MeloColors.TextMuted,
            fontSize = 12.sp
        )
    }
}
