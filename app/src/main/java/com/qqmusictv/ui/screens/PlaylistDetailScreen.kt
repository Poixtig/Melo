package com.qqmusictv.ui.screens

import com.qqmusictv.i18n.tr
import com.qqmusictv.ui.components.menuInitialFocus
import com.qqmusictv.R

import com.qqmusictv.ui.components.pageHorizontalInset
import com.qqmusictv.ui.components.FadeThrough
import com.qqmusictv.ui.components.TouchSurface as Surface

import com.qqmusictv.ui.components.ContentActionShape
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import com.qqmusictv.ui.navigation.ReturnLazyColumn as LazyColumn
import com.qqmusictv.ui.components.returnToTabOnUp
import com.qqmusictv.ui.components.rememberTabAwareListState
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.key
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.*
import coil.compose.AsyncImage
import com.qqmusictv.data.model.Song
import com.qqmusictv.ui.components.Glyph
import com.qqmusictv.ui.components.Icon
import com.qqmusictv.ui.viewmodel.PlaylistDetailViewModel
import com.qqmusictv.ui.viewmodel.PlayerViewModel

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PlaylistDetailScreen(
    playlistId: String,
    playlistName: String,
    artworkUrl: String? = null,
    playerVm: PlayerViewModel,
    onBack: () -> Unit,
    onArtistClick: (String) -> Unit = {},
    onAlbumClick: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    onReturnToTab: (() -> Unit)? = null,
    tabBarFocused: Boolean = false,
    vm: PlaylistDetailViewModel = hiltViewModel(),
) {
    val tabAwareListState = rememberTabAwareListState(tabBarFocused)
    val state by vm.state.collectAsState()
    // Observe only discrete song id so progressMs ticks never recompose the track list.
    val activeSongIdFlow = remember(playerVm) {
        kotlinx.coroutines.flow.flow {
            var last: String? = "__INIT__"
            playerVm.state.collect { st ->
                val cur = st.currentSong?.id
                if (cur != last) { last = cur; emit(cur) }
            }
        }
    }
    val activeSongId by activeSongIdFlow.collectAsState(initial = playerVm.state.value.currentSong?.id)
    var pendingSongId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(activeSongId) {
        if (pendingSongId != null && activeSongId == pendingSongId) pendingSongId = null
    }
    val playEntryFocus = com.qqmusictv.ui.navigation.rememberDetailPlayEntryFocus(
        ready = state.tracks.isNotEmpty(),
        loading = state.loading,
        beforeFocus = { tabAwareListState.scrollToItem(0) },
    )

    LaunchedEffect(playlistId) { vm.load(playlistId, artworkUrl) }

    // Sort is remembered PER PLAYLIST (keyed by id) in SharedPreferences.
    val context = androidx.compose.ui.platform.LocalContext.current
    val sortPrefs = remember { context.getSharedPreferences("playlist_sort", android.content.Context.MODE_PRIVATE) }
    var sort by remember(playlistId) {
        mutableStateOf(
            sortPrefs.getString("f_$playlistId", null)
                ?.let { runCatching { PlaylistSort.valueOf(it) }.getOrNull() } ?: PlaylistSort.DEFAULT
        )
    }
    var descending by remember(playlistId) { mutableStateOf(sortPrefs.getBoolean("d_$playlistId", false)) }
    var showSortDialog by remember { mutableStateOf(false) }

    FadeThrough(showSortDialog, contentKey = { if (it) true else null }) { visible ->
            if (visible) {
            PlaylistSortDialog(
                current = sort, descending = descending,
                onPick = { f, desc ->
                    sort = f; descending = desc
                    sortPrefs.edit().putString("f_$playlistId", f.name).putBoolean("d_$playlistId", desc).apply()
                },
                onDismiss = { showSortDialog = false },
            )
        }
    }
    val sortedTracks = remember(state.tracks, sort, descending) {
        val base = when (sort) {
            PlaylistSort.DEFAULT -> state.tracks
            PlaylistSort.TITLE   -> state.tracks.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
            PlaylistSort.ARTIST  -> state.tracks.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.artistName })
            PlaylistSort.ALBUM   -> state.tracks.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.albumName })
        }
        // Direction applies to real sort fields; DEFAULT reversed = reverse order.
        if (descending) base.reversed() else base
    }

    var menuSongState by remember { mutableStateOf<Song?>(null) }
    var menuFromRemote by remember {mutableStateOf(false)}
    var addToSong by remember { mutableStateOf<Song?>(null) }
    var lastDismissMs by remember { mutableStateOf(0L) }
    val dismissMenu: () -> Unit = {
        lastDismissMs = System.currentTimeMillis()
        menuSongState = null
    }
    menuSongState?.let { s ->
        LaunchedEffect(s.id) {
            if (s.artistId == null || s.albumId == null) {
                val (aId, alId) = playerVm.lookupSongIds(s.id)
                if (aId != null || alId != null)
                    menuSongState = s.copy(artistId = aId ?: s.artistId, albumId = alId ?: s.albumId)
            }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize().background(com.qqmusictv.ui.theme.AppPalette.background)) {
    val inset = pageHorizontalInset
    val contentWidth = (maxWidth - inset * 2).coerceAtLeast(0.dp)
    val artworkWidth = 244.dp.coerceAtMost(contentWidth * 0.38f)
    val columnGap = 28.dp.coerceAtMost(contentWidth * 0.05f)
    Row(modifier = Modifier.fillMaxSize().padding(horizontal = inset), horizontalArrangement = Arrangement.spacedBy(columnGap)) {
        // Left panel — artwork + info, same familiar layout as an album (album cover
        // is a touch bigger; here the "year" slot becomes the song count and the
        // artist line becomes the playlist maker).
        Column(
            modifier = Modifier.width(artworkWidth).fillMaxHeight().padding(top = 112.dp, bottom = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFFF0EDF6), Color(0xFF28282C))),
            ) {
                if (state.artworkUrl != null) {
                    AsyncImage(
                        model = state.artworkUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                state.motionUrl?.let { MotionCover(url = it, modifier = Modifier.fillMaxSize()) }
            }
            Spacer(Modifier.height(20.dp))
            // tvOS Title2（28.5dp）：详情页主标题字号
            Text(playlistName, fontSize = 26.sp, color = com.qqmusictv.ui.theme.AppPalette.primary, fontWeight = FontWeight.Bold,
                lineHeight = 32.sp, maxLines = 2)
            if (state.curatorName.isNotEmpty())
                Text(state.curatorName, fontSize = 15.sp, color = com.qqmusictv.ui.theme.AppPalette.accent, modifier = Modifier.padding(top = 4.dp))
            if (state.tracks.isNotEmpty())
                Text(com.qqmusictv.i18n.AppLanguage.quantity(R.plurals.song_count, state.tracks.size), fontSize = 12.sp, color = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFF8E8E93), Color(0xFFA3A3AA)), modifier = Modifier.padding(top = 4.dp))
        }

        // Right panel — Play/Shuffle header + track list
        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
            FadeThrough(state to sortedTracks, modifier = Modifier.fillMaxSize(), contentKey = { (state, _) ->
                Triple(sort, descending, when {
                    state.error != null && state.tracks.isEmpty() -> "error"
                    state.loading && state.tracks.isEmpty() -> "loading"
                    state.tracks.isEmpty() -> "empty"
                    else -> "content"
                }) }) { (state, sortedTracks) ->
                when {
                    state.error != null && state.tracks.isEmpty() -> {
                        val errorRetryFocus = remember { FocusRequester() }
                        LaunchedEffect(state.error, tabBarFocused) {
                            if (!tabBarFocused) {
                                androidx.compose.runtime.withFrameNanos { }
                                runCatching { errorRetryFocus.requestFocus() }
                            }
                        }
                        Box(Modifier.fillMaxSize(), Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(state.error ?: tr(R.string.msg_072), color = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFF6E6E73), Color(0xFFB1B1B8)), fontSize = 15.sp)
                                Spacer(Modifier.height(16.dp))
                                Surface(
                                    onClick = { vm.load(playlistId, artworkUrl) },
                                    modifier = Modifier
                                        .focusRequester(errorRetryFocus)
                                        .returnToTabOnUp(onReturnToTab),
                                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
                                    colors = ClickableSurfaceDefaults.colors(containerColor = com.qqmusictv.ui.theme.AppPalette.accent),
                                ) {
                                    Text(
                                        tr(R.string.msg_138),
                                        color = com.qqmusictv.ui.theme.AppPalette.contentOn(com.qqmusictv.ui.theme.AppPalette.accent),
                                        fontSize = 15.sp,
                                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 11.dp),
                                    )
                                }
                            }
                        }
                    }
                    state.loading && state.tracks.isEmpty() -> PlaylistTracksSkeleton()
                    state.tracks.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                        Text(tr(R.string.msg_127), color = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFF8E8E93), Color(0xFFA3A3AA)), fontSize = 14.sp)
                    }
                    else -> {
                        LazyColumn(
                        state = tabAwareListState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 72.dp, bottom = 48.dp),
                    ) {
                        // Sticky Play/Shuffle header — sort is a round button pushed to the right.
                        item(key = "playlist_header", contentType = "header") {
                            Row(
                                modifier = Modifier.fillMaxWidth().returnToTabOnUp(onReturnToTab)
                                    .background(com.qqmusictv.ui.theme.AppPalette.background)
                                    .padding(vertical = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                PillButton(Glyph.PLAY, tr(R.string.msg_001), com.qqmusictv.ui.theme.AppPalette.accent, modifier = playEntryFocus) {
                                    playerVm.playAlbum(sortedTracks, 0)   // mixed queue; videos route to the video player
                                }
                                PillButton(Glyph.SHUFFLE, tr(R.string.msg_098), com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFFE8E8ED), Color(0xFF38383D))) {
                                    playerVm.playAlbum(sortedTracks, sortedTracks.indices.randomOrNull() ?: 0, shuffle = true)
                                }
                                Spacer(Modifier.weight(1f))
                                SortCircleButton(onClick = { showSortDialog = true })
                            }
                        }
                        trackItems(
                            tracks = sortedTracks,
                            playerVm = playerVm,
                            activeSongId = pendingSongId ?: activeSongId,
                            onTrackClicked = { pendingSongId = it.id },
                            onLongPress = { song ->
                                val now = System.currentTimeMillis()
                                if (menuSongState == null && now - lastDismissMs > 600) { menuFromRemote = false; menuSongState = song }
                            },
                            onContextMenu = { song -> menuFromRemote = true; menuSongState = song },
                        )
                    }
                    }  // end else block
                }
            }

        }
    } // Row

    // Real-Window focus-fenced context menu anchored beside the song row (zero Back-key jump, zero TopNav leak)
    menuSongState?.let { s ->
        var clickBlocked by remember(s.id) { mutableStateOf(!menuFromRemote) }
        LaunchedEffect(s.id) {
            if (menuFromRemote) withFrameNanos {} else kotlinx.coroutines.delay(350)
            clickBlocked = false
        }
        val actions = buildList {
            add(com.qqmusictv.ui.components.TvMenuAction(Glyph.PLAY_NEXT, tr(R.string.msg_128)) { if (!clickBlocked) { playerVm.playNext(s); dismissMenu() } })
            add(com.qqmusictv.ui.components.TvMenuAction(Glyph.QUEUE_ADD, tr(R.string.msg_129)) { if (!clickBlocked) { playerVm.addToQueue(s); dismissMenu() } })
            add(com.qqmusictv.ui.components.TvMenuAction(Glyph.RADIO, tr(R.string.msg_147)) { if (!clickBlocked) { playerVm.createSongStation(s); dismissMenu() } })
            add(com.qqmusictv.ui.components.TvMenuAction(Glyph.ADD_TO, tr(R.string.msg_148)) { if (!clickBlocked) { addToSong = s; dismissMenu() } })
            s.artistId?.let { aid -> add(com.qqmusictv.ui.components.TvMenuAction(Glyph.ARTIST, tr(R.string.msg_132), dividerBefore = true) { if (!clickBlocked) { onArtistClick(aid); dismissMenu() } }) }
            s.albumId?.let { alid -> add(com.qqmusictv.ui.components.TvMenuAction(Glyph.ALBUM, tr(R.string.msg_133), dividerBefore = s.artistId == null) { if (!clickBlocked) { onAlbumClick(alid); dismissMenu() } }) }
        }
        com.qqmusictv.ui.components.TvAnchoredMenuDialog(
            title = s.title,
            subtitle = s.artistName,
            actions = actions,
            onDismiss = dismissMenu,
        )
    }

    FadeThrough(addToSong, contentKey = { it?.id }) { retained ->
            retained?.let { s ->
            com.qqmusictv.ui.components.AddToDialog(playerVm, s, onDismiss = { addToSong = null })
        }
    }

    } // outer Box
}

private enum class PlaylistSort(private val labelId: Int) {
    DEFAULT(R.string.msg_149), TITLE(R.string.msg_118), ARTIST(R.string.msg_071), ALBUM(R.string.msg_070);
    val label: String get() = tr(labelId)


}

/** Round sort button (right side of the header) — opens the sort popup. */
@OptIn(ExperimentalTvMaterial3Api::class)
@androidx.compose.runtime.Composable
private fun SortCircleButton(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
        colors = com.qqmusictv.ui.components.contentActionColors(com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFFE8E8ED), Color(0xFF38383D))),
            border = com.qqmusictv.ui.components.contentActionBorder(RoundedCornerShape(50)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
    ) {
        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            Text("⇅", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = com.qqmusictv.ui.theme.AppPalette.primary)
        }
    }
}

/** Sort chooser popup for a playlist's track list. Real Dialog so D-pad focus stays in. */
@OptIn(ExperimentalTvMaterial3Api::class)
@androidx.compose.runtime.Composable
private fun PlaylistSortDialog(
    current: PlaylistSort,
    descending: Boolean,
    onPick: (PlaylistSort, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    com.qqmusictv.ui.components.MotionDialog(onDismissRequest = onDismiss) {
        val firstFocus = remember { FocusRequester() }
        Surface(
            shape = RoundedCornerShape(16.dp),
            colors = androidx.tv.material3.SurfaceDefaults.colors(containerColor = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFFF5F5F7), Color(0xFF222225))),
            modifier = Modifier.width(340.dp),
        ) {
            Column(Modifier.menuInitialFocus(firstFocus).padding(vertical = 18.dp)) {
                Text(tr(R.string.msg_123), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = com.qqmusictv.ui.theme.AppPalette.primary,
                    modifier = Modifier.padding(start = 22.dp, bottom = 10.dp))
                PlaylistSort.entries.forEachIndexed { i, opt ->
                    PlaylistSortRow(opt.label, opt == current,
                        modifier = if (i == 0) Modifier.focusRequester(firstFocus) else Modifier) {
                        onPick(opt, descending)
                    }
                }
                Box(Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 22.dp)
                    .height(1.dp).background(com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFFDCDCE1), Color(0xFF414146))))
                PlaylistSortRow(tr(R.string.msg_121), !descending) { onPick(current, false) }
                PlaylistSortRow(tr(R.string.msg_120), descending) { onPick(current, true) }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@androidx.compose.runtime.Composable
private fun PlaylistSortRow(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent, focusedContainerColor = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFFE8E8ED), Color(0xFF38383D)),
        ),
        modifier = modifier.padding(horizontal = 12.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, fontSize = 14.sp, color = com.qqmusictv.ui.theme.AppPalette.primary,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier.weight(1f))
            if (selected) Text("✓", fontSize = 15.sp, color = com.qqmusictv.ui.theme.AppPalette.accent)
        }
    }
}

private fun LazyListScope.trackItems(
    tracks: List<Song>,
    playerVm: PlayerViewModel,
    activeSongId: String? = null,
    onTrackClicked: (Song) -> Unit = {},
    onLongPress: (Song) -> Unit = {},
    onContextMenu: (Song) -> Unit = onLongPress,
) {
    val returnKeys = com.qqmusictv.ui.navigation.occurrenceKeys(tracks.map { it.id })
    items(tracks.size, key = { returnKeys[it] }, contentType = { "track_row" }) { idx ->
        val song = tracks[idx]
        val isActive = activeSongId != null && song.id == activeSongId
        // tvOS 规范：歌曲行聚焦时副标题由「歌手」展开为「歌手 · 专辑」
        var focused by remember { mutableStateOf(false) }
        @OptIn(ExperimentalTvMaterial3Api::class)
        Surface(
            onClick = {
                onTrackClicked(song)
                // Mixed queue: tap plays the whole list from here; playQueueItem routes each
                // item to the audio engine or the video player.
                playerVm.playAlbum(tracks, idx)
            },
            onLongClick = { onLongPress(song) },
            onContextMenu = { onContextMenu(song) },
            modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp)
                .onFocusChanged { focused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = animateColorAsState(
                    if (focused) com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFFF5F5F7), Color(0xFF222225)) else Color.Transparent,
                    tween(130), label = "trackRowBg"
                ).value,
                focusedContainerColor = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFFF5F5F7), Color(0xFF222225)),
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.width(24.dp), contentAlignment = Alignment.CenterStart) {
                    if (isActive) {
                        Icon(
                            Glyph.PLAY,
                            size = 11.dp,
                            color = com.qqmusictv.ui.theme.AppPalette.adaptive(com.qqmusictv.ui.theme.AppPalette.accent, Color(0xFFE6E9F0)),
                        )
                    } else {
                        Text(
                            "${idx + 1}",
                            fontSize = 12.sp,
                            color = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFF8E8E93), Color(0xFFA3A3AA)),
                        )
                    }
                }
                // Music-video frames are 16:9 — show the whole frame in a wide thumbnail
                // instead of a square crop that lops off the sides. Songs stay square.
                val thumbMod = if (song.isMusicVideo) Modifier.height(40.dp).aspectRatio(16f / 9f)
                               else Modifier.size(40.dp)
                Box(thumbMod.clip(RoundedCornerShape(5.dp)).background(com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFFE8E8ED), Color(0xFF38383D)))) {
                    if (song.artworkUrl != null)
                        AsyncImage(model = song.artworkUrl(120), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        song.title,
                        fontSize = 13.sp,
                        color = if (isActive) com.qqmusictv.ui.theme.AppPalette.adaptive(com.qqmusictv.ui.theme.AppPalette.accent, Color(0xFFE6E9F0)) else com.qqmusictv.ui.theme.AppPalette.primary,
                        maxLines = 1,
                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                    )
                    val subtitle = if (focused && song.albumName.isNotEmpty()) "${song.artistName} · ${song.albumName}" else song.artistName
                    Text(subtitle, fontSize = 12.sp, color = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFF6E6E73), Color(0xFFB1B1B8)), maxLines = 1)
                }
                if (song.isMusicVideo) {
                    Box(Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0xB8000000)).padding(horizontal = 6.dp, vertical = 2.dp)) {
                        Text("MV", fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.Bold)
                    }
                } else {
                    Text(song.durationFormatted, fontSize = 12.sp, color = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFF8E8E93), Color(0xFFA3A3AA)))
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PlaylistContextItem(icon: Glyph, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier.padding(horizontal = 6.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp)),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
        colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFFE8E8ED), Color(0xFF38383D))),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.width(22.dp), contentAlignment = Alignment.Center) {
                Icon(icon, size = 17.dp, color = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFF6E6E73), Color(0xFFB1B1B8)))
            }
            Text(label, fontSize = 15.sp, color = com.qqmusictv.ui.theme.AppPalette.primary)
        }
    }
}

/** Rounded action pill: stable color, original enlargement and a light-gray focus ring. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun PillButton(glyph: Glyph, label: String, base: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape  = ClickableSurfaceDefaults.shape(ContentActionShape),
        colors = com.qqmusictv.ui.components.contentActionColors(base),
        border = com.qqmusictv.ui.components.contentActionBorder(ContentActionShape),
        modifier = modifier,
        scale  = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
    ) {
        Row(
            Modifier.padding(horizontal = 26.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Icon(glyph, size = 15.dp, color = com.qqmusictv.ui.theme.AppPalette.contentOn(base))
            Text(label, fontSize = 14.sp, color = com.qqmusictv.ui.theme.AppPalette.contentOn(base), fontWeight = FontWeight.SemiBold)
        }
    }
}


@Composable
private fun PlaylistTracksSkeleton(rowCount: Int = 7) {
    val blockColor = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFFE8E8ED), Color(0xFF1A1D24))
    val subBlockColor = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFFF0F0F5), Color(0xFF15181F))
    Column(
        modifier = Modifier.fillMaxSize().padding(top = 88.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        // Play / Shuffle pill placeholders
        Row(
            modifier = Modifier.padding(bottom = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.width(116.dp).height(40.dp).clip(RoundedCornerShape(50)).background(blockColor))
            Box(Modifier.width(104.dp).height(40.dp).clip(RoundedCornerShape(50)).background(subBlockColor))
        }
        repeat(rowCount) { idx ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.width(24.dp).height(12.dp).clip(RoundedCornerShape(3.dp)).background(subBlockColor))
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(5.dp)).background(blockColor))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.fillMaxWidth(if (idx % 2 == 0) 0.42f else 0.56f).height(13.dp).clip(RoundedCornerShape(3.dp)).background(blockColor))
                    Box(Modifier.fillMaxWidth(if (idx % 3 == 0) 0.28f else 0.22f).height(10.dp).clip(RoundedCornerShape(3.dp)).background(subBlockColor))
                }
                Box(Modifier.width(34.dp).height(11.dp).clip(RoundedCornerShape(3.dp)).background(subBlockColor))
            }
        }
    }
}
