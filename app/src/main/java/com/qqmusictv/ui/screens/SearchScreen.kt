package com.qqmusictv.ui.screens

import com.qqmusictv.i18n.tr
import com.qqmusictv.R

import com.qqmusictv.ui.components.focusedArtworkBorder
import com.qqmusictv.ui.components.pageHorizontalInset
import com.qqmusictv.ui.components.FadeThrough
import com.qqmusictv.ui.components.TouchSurface as Surface

import com.qqmusictv.ui.components.ContentActionShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.lazy.itemsIndexed
import coil.compose.AsyncImage
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import com.qqmusictv.ui.viewmodel.PlayerViewModel
import androidx.hilt.navigation.compose.hiltViewModel
import com.qqmusictv.ui.components.returnToTabOnUp
import com.qqmusictv.ui.components.rememberTabAwareListState
import com.qqmusictv.ui.navigation.ReturnLazyColumn as LazyColumn
import com.qqmusictv.ui.navigation.ReturnLazyRow as LazyRow
import androidx.compose.foundation.lazy.items
import com.qqmusictv.ui.navigation.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.tv.material3.*
import com.qqmusictv.ui.components.AlbumCard
import com.qqmusictv.ui.viewmodel.SearchViewModel
import com.qqmusictv.data.repository.Curator

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SearchScreen(playerVm: PlayerViewModel, onAlbumClick: (String) -> Unit = {}, onArtistClick: (String) -> Unit = {}, onPlaylistClick: (id: String, name: String, artworkUrl: String) -> Unit = { _, _, _ -> }, onCuratorClick: (id: String, kind: String) -> Unit = { _, _ -> }, modifier: Modifier = Modifier, onReturnToTab: (() -> Unit)? = null, tabBarFocused: Boolean = false, vm: SearchViewModel = hiltViewModel()) {
    val listState = rememberTabAwareListState(tabBarFocused)
    val state by vm.state.collectAsState()
    val recents by vm.recentSearches.collectAsState()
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
    val focusRequester = remember { FocusRequester() }
    // Keyboard only opens once the user explicitly selects the search box —
    // otherwise entering the tab auto-focuses the field and pops the IME.
    var editing by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var menuSong by remember { mutableStateOf<com.qqmusictv.data.model.Song?>(null) }
    var addToSong by remember { mutableStateOf<com.qqmusictv.data.model.Song?>(null) }
    // Same guard the other screens use: the OK release that ends a long-press would
    // otherwise land on the first menu item the moment it takes focus.
    var clickBlocked by remember { mutableStateOf(false) }
    var menuFromRemote by remember {mutableStateOf(false)}
    /** Set once the text field has really taken focus — see onFocusChanged below. */
    var hasFocused by remember { mutableStateOf(false) }
    LaunchedEffect(editing) {
        // Only grab focus when the user opened the field. Re-running this after every
        // query change is what kept popping the keyboard back up while typing.
        if (editing) runCatching { focusRequester.requestFocus() } else hasFocused = false
    }

    val ctx = LocalContext.current
    val view = LocalView.current
    /** Compose's hide() is a no-op on Fire TV; go through the platform IMM as well. */
    fun closeEditor() {
        editing = false
        runCatching {
            ctx.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                ?.hideSoftInputFromWindow(view.windowToken, 0)
        }
    }
    // Back closes the editor instead of leaving the tab with the IME still up.
    androidx.activity.compose.BackHandler(enabled = editing) { closeEditor() }

    // Match Listen Now: full-width rail viewports. Headings and first items use the shared page inset, the content lists
    // carry their own horizontal contentPadding so rows bleed to the screen edge.
    val activeSource by com.qqmusictv.data.netease.NeteaseEngine.activeSourceFlow.collectAsState()
    Column(modifier = modifier.fillMaxSize().padding(top = 96.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = pageHorizontalInset)
                .returnToTabOnUp(onReturnToTab),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(tr(R.string.msg_090), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = com.qqmusictv.ui.theme.AppPalette.primary)
            com.qqmusictv.ui.components.SourceSwitcherPill(
                activeSource = activeSource,
                onSelect = { mode ->
                    com.qqmusictv.data.netease.NeteaseEngine.setActiveSource(mode)
                    if (state.query.isNotBlank()) vm.commitSearch()
                }
            )
        }
        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .fillMaxWidth()
                .padding(horizontal = pageHorizontalInset)
                .returnToTabOnUp(onReturnToTab)
                // Track focus on the entire search bar group (field + clear button) so moving
                // RIGHT to Clear does not prematurely exit editing mode.
                .onFocusChanged {
                    if (editing) {
                        if (it.hasFocus) hasFocused = true
                        else if (hasFocused) closeEditor()
                    }
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (editing) {
                com.qqmusictv.ui.navigation.ReturnFocusLayer {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp)
                            .background(com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFFF5F5F7), Color(0xFF222225)), RoundedCornerShape(50))
                            .padding(horizontal = 22.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        com.qqmusictv.ui.components.Icon(
                            com.qqmusictv.ui.components.Glyph.SEARCH,
                            size = 20.dp,
                            color = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFF8E8E93), Color(0xFFA3A3AA)),
                        )
                        Spacer(Modifier.width(12.dp))
                        BasicTextField(
                            value = state.query,
                            onValueChange = vm::onQueryChange,
                            textStyle = TextStyle(color = com.qqmusictv.ui.theme.AppPalette.primary, fontSize = 18.sp),
                            cursorBrush = SolidColor(com.qqmusictv.ui.theme.AppPalette.accent),
                            singleLine = true,
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                imeAction = androidx.compose.ui.text.input.ImeAction.Search,
                            ),
                            keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                                onSearch = { vm.commitSearch(); closeEditor() },
                                onDone = { vm.commitSearch(); closeEditor() },
                            ),
                            modifier = Modifier.weight(1f).focusRequester(focusRequester),
                            decorationBox = { inner ->
                                if (state.query.isEmpty()) Text(
                                    tr(R.string.msg_152),
                                    color = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFF8E8E93), Color(0xFFA3A3AA)),
                                    fontSize = 18.sp,
                                )
                                inner()
                            },
                        )
                    }
                }
            } else {
                    Surface(
                        onClick = { editing = true },
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
                        colors = com.qqmusictv.ui.components.contentActionColors(com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFFF5F5F7), Color(0xFF222225))),
                        border = com.qqmusictv.ui.components.contentActionBorder(RoundedCornerShape(50)),
                        modifier = Modifier.weight(1f).height(56.dp),
                    ) {
                        Row(
                            Modifier.fillMaxSize().padding(horizontal = 22.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            com.qqmusictv.ui.components.Icon(
                                com.qqmusictv.ui.components.Glyph.SEARCH,
                                size = 20.dp,
                                color = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFF8E8E93), Color(0xFFA3A3AA)),
                            )
                            Text(
                                state.query.ifEmpty { tr(R.string.msg_153) },
                                color = if (state.query.isEmpty()) com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFF6E6E73), Color(0xFFB1B1B8)) else com.qqmusictv.ui.theme.AppPalette.primary,
                                fontSize = 18.sp,
                            )
                        }
                    }
                }
            if (state.query.isNotEmpty()) {
                Surface(
                    onClick = {
                        vm.onQueryChange("")
                        if (editing) runCatching { focusRequester.requestFocus() }
                    },
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
                    colors = com.qqmusictv.ui.components.contentActionColors(com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFFF5F5F7), Color(0xFF222225))),
                    border = com.qqmusictv.ui.components.contentActionBorder(RoundedCornerShape(50)),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.1f),
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        com.qqmusictv.ui.components.Icon(
                            com.qqmusictv.ui.components.Glyph.CLOSE,
                            size = 14.dp,
                            color = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFF6E6E73), Color(0xFFB1B1B8)),
                        )
                    }
                }
            }
        }

        menuSong?.let { ms ->
            LaunchedEffect(ms.id) {
                if (menuFromRemote) withFrameNanos {} else kotlinx.coroutines.delay(350)
                clickBlocked = false
            }
            val actions = buildList {
                add(com.qqmusictv.ui.components.TvMenuAction(com.qqmusictv.ui.components.Glyph.PLAY_NEXT, tr(R.string.msg_128)) { if (!clickBlocked) { playerVm.playNext(ms); menuSong = null } })
                add(com.qqmusictv.ui.components.TvMenuAction(com.qqmusictv.ui.components.Glyph.QUEUE_ADD, tr(R.string.msg_129)) { if (!clickBlocked) { playerVm.addToQueue(ms); menuSong = null } })
                add(com.qqmusictv.ui.components.TvMenuAction(com.qqmusictv.ui.components.Glyph.RADIO, tr(R.string.msg_147)) { if (!clickBlocked) { playerVm.createSongStation(ms); menuSong = null } })
                add(com.qqmusictv.ui.components.TvMenuAction(com.qqmusictv.ui.components.Glyph.ADD_TO, tr(R.string.msg_148)) { if (!clickBlocked) { addToSong = ms; menuSong = null } })
                if (ms.artistId != null) add(com.qqmusictv.ui.components.TvMenuAction(com.qqmusictv.ui.components.Glyph.ARTIST, tr(R.string.msg_132), dividerBefore = true) { if (!clickBlocked) { onArtistClick(ms.artistId); menuSong = null } })
                if (ms.albumId != null) add(com.qqmusictv.ui.components.TvMenuAction(com.qqmusictv.ui.components.Glyph.ALBUM, tr(R.string.msg_133), dividerBefore = ms.artistId == null) { if (!clickBlocked) { onAlbumClick(ms.albumId); menuSong = null } })
            }
            com.qqmusictv.ui.components.TvAnchoredMenuDialog(
                title = ms.title,
                subtitle = ms.artistName,
                actions = actions,
                onDismiss = { menuSong = null },
            )
        }
        FadeThrough(addToSong, contentKey = { it?.id }) { retained ->
            retained?.let { s ->
                com.qqmusictv.ui.components.AddToDialog(playerVm, s, onDismiss = { addToSong = null })
            }
        }
        Spacer(Modifier.height(16.dp))

        FadeThrough(state, modifier = Modifier.weight(1f).fillMaxWidth(), contentKey = { when {
            it.isLoading && it.results == null -> "loading"
            it.error != null && it.results == null -> "error"
            it.selectedGenreId != null -> "genre-${it.selectedGenreId}-${it.genreLoading}"
            it.query.isBlank() -> "browse-${it.categories.isNotEmpty()}"
            it.results != null -> "results"
            else -> "empty"
        } }) { state ->
            when {
                state.isLoading && state.results == null -> SearchResultsSkeleton()
                state.results != null && (state.results!!.songs.isNotEmpty() || state.results!!.albums.isNotEmpty() || state.results!!.artists.isNotEmpty() || state.results!!.playlists.isNotEmpty() || state.results!!.curators.isNotEmpty()) -> {
                    val results = state.results!!
                    val albumColumns = (((androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp - pageHorizontalInset * 2 + 16.dp) / 126.dp).toInt()).coerceIn(1, 7)
                    Box(Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (state.isLoading) 0.48f else 1f },
                        verticalArrangement = Arrangement.spacedBy(24.dp),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 102.dp),
                    ) {
                        // Top Results — the strongest hit of each kind up front, the way the service leads
                        // its search page. Editorial playlists first (what the user missed), then artist,
                        // album and the #1 song, so the best match is one focus move away.
                        item(key = "top_results_section", contentType = "rail_section") {
                            Text(tr(R.string.msg_154), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = com.qqmusictv.ui.theme.AppPalette.primary, modifier = Modifier.padding(start = pageHorizontalInset, end = pageHorizontalInset, bottom = 10.dp))
                            // contentPadding (not Modifier.padding) so a focused, scaled card can scroll
                            // fully into view and its halo isn't sliced at the row edges.
                            LazyRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(horizontal = pageHorizontalInset, vertical = 12.dp)) {
                                // Editorial category first — it's the strongest match for terms like
                                // "formula 1" or "tomorrowland", and the one users can't find otherwise.
                                items(results.curators.take(1), key = { "top-cu-${it.id}" }) { cur ->
                                    CuratorCard(cur, size = 150, onClick = { onCuratorClick(cur.id, cur.kind) })
                                }
                                items(results.playlists.take(2), key = { "top-pl-${it.id}" }) { pl ->
                                    AlbumCard(album = pl, size = 150, onClick = { onPlaylistClick(pl.id, pl.title, pl.artworkUrl(500) ?: "") })
                                }
                                results.songs.firstOrNull()?.let { song ->
                                    item(key = "top-song-${song.id}") {
                                        AlbumCard(
                                            album = com.qqmusictv.data.model.Album(id = song.id, title = song.title,
                                                artistName = song.artistName, artworkUrl = song.artworkUrl,
                                                artworkBgColor = song.artworkBgColor),
                                            size = 150,
                                            onClick = { playerVm.playSong(song) },
                                        )
                                    }
                                }
                                results.artists.firstOrNull()?.let { artist ->
                                    item(key = "top-ar-${artist.id}") {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(150.dp)) {
                                            Surface(
                                                onClick = { onArtistClick(artist.id) },
                                                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
                                                colors = ClickableSurfaceDefaults.colors(containerColor = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFFE8E8ED), Color(0xFF38383D)), focusedContainerColor = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFFDCDCE1), Color(0xFF414146))),
                                                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
                                                modifier = Modifier.size(120.dp),
                                            ) {
                                                Box(Modifier.fillMaxSize().focusedArtworkBorder(RoundedCornerShape(50))) {
                                                    if (artist.artworkUrl != null) AsyncImage(
                                                        model = artist.artworkUrl.replace("{w}", "240").replace("{h}", "240").replace("{f}", "jpg"),
                                                        contentDescription = artist.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.height(6.dp))
                                            Text(artist.name, fontSize = 12.sp, color = com.qqmusictv.ui.theme.AppPalette.primary, maxLines = 1)
                                            Text(tr(R.string.msg_071), fontSize = 12.sp, color = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFF6E6E73), Color(0xFFB1B1B8)))
                                        }
                                    }
                                }
                                items(results.albums.take(2), key = { "top-al-${it.id}" }) { album ->
                                    val isPlaylist = album.id.startsWith("pl.") || album.id.startsWith("p.")
                                    AlbumCard(album = album, size = 150, onClick = {
                                        if (isPlaylist) onPlaylistClick(album.id, album.title, album.artworkUrl(500) ?: "") else onAlbumClick(album.id)
                                    })
                                }
                            }
                        }
                        if (results.curators.isNotEmpty()) {
                            item(key = "curators_section", contentType = "rail_section") {
                                Text(tr(R.string.msg_155), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = com.qqmusictv.ui.theme.AppPalette.primary, modifier = Modifier.padding(start = pageHorizontalInset, end = pageHorizontalInset, bottom = 10.dp))
                                LazyRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(horizontal = pageHorizontalInset, vertical = 12.dp)) {
                                    items(results.curators, key = { it.id }) { cur ->
                                        CuratorCard(cur, onClick = { onCuratorClick(cur.id, cur.kind) })
                                    }
                                }
                            }
                        }
                        if (results.playlists.isNotEmpty()) {
                            item(key = "playlists_section", contentType = "rail_section") {
                                Text(tr(R.string.msg_069), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = com.qqmusictv.ui.theme.AppPalette.primary, modifier = Modifier.padding(start = pageHorizontalInset, end = pageHorizontalInset, bottom = 10.dp))
                                LazyRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(horizontal = pageHorizontalInset, vertical = 12.dp)) {
                                    items(results.playlists, key = { it.id }) { pl ->
                                        AlbumCard(album = pl, size = 130, onClick = { onPlaylistClick(pl.id, pl.title, pl.artworkUrl(500) ?: "") })
                                    }
                                }
                            }
                        }
                        if (results.artists.isNotEmpty()) {
                            item(key = "artists_section", contentType = "rail_section") {
                                Text(tr(R.string.msg_071), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = com.qqmusictv.ui.theme.AppPalette.primary, modifier = Modifier.padding(start = pageHorizontalInset, end = pageHorizontalInset, bottom = 10.dp))
                                LazyRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(horizontal = pageHorizontalInset, vertical = 12.dp)) {
                                    items(results.artists, key = { it.id }) { artist ->
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier.width(96.dp),
                                        ) {
                                            Surface(
                                                onClick = { onArtistClick(artist.id) },
                                                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
                                                colors = ClickableSurfaceDefaults.colors(containerColor = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFFE8E8ED), Color(0xFF38383D)), focusedContainerColor = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFFDCDCE1), Color(0xFF414146))),
                                                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
                                                modifier = Modifier.size(80.dp),
                                            ) {
                                                Box(Modifier.fillMaxSize().focusedArtworkBorder(RoundedCornerShape(50))) {
                                                    if (artist.artworkUrl != null) {
                                                        coil.compose.AsyncImage(
                                                            model = artist.artworkUrl.replace("{w}", "160").replace("{h}", "160").replace("{f}", "jpg"),
                                                            contentDescription = artist.name,
                                                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                                            modifier = Modifier.fillMaxSize(),
                                                        )
                                                    }
                                                }
                                            }
                                            Spacer(Modifier.height(6.dp))
                                            Text(artist.name, fontSize = 12.sp, color = com.qqmusictv.ui.theme.AppPalette.primary, maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                        }
                                    }
                                }
                            }
                        }
                        // Two columns of compact rows — a TV is wide, one column wasted it.
                        if (results.songs.isNotEmpty()) {
                            item(key = "songs_heading", contentType = "section_heading") {
                                Text(tr(R.string.msg_068), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = com.qqmusictv.ui.theme.AppPalette.primary, modifier = Modifier.padding(start = pageHorizontalInset, end = pageHorizontalInset, bottom = 8.dp))
                            }
                            val rows = results.songs.chunked(2)
                            itemsIndexed(rows, key = { _, r -> "pair-${r.first().id}-${r.getOrNull(1)?.id ?: "none"}" }, contentType = { _, _ -> "song_pair" }) { rowIdx, row ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = pageHorizontalInset).padding(bottom = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    row.forEachIndexed { colIdx, song ->
                                        val flatIdx = rowIdx * 2 + colIdx
                                        val isActiveSong = (pendingSongId ?: activeSongId) == song.id
                                        Surface(
                                            onClick = {
                                                pendingSongId = song.id
                                                playerVm.playAlbum(results.songs, flatIdx)
                                            },
                                            onLongClick = { menuFromRemote = false; menuSong = song; clickBlocked = true },
                                            onContextMenu = { menuFromRemote = true; clickBlocked = false; menuSong = song },
                                            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                                            colors = ClickableSurfaceDefaults.colors(
                                                containerColor = if (isActiveSong) com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFFF0F0F5), Color(0xFF1A1D24)) else Color.Transparent,
                                                focusedContainerColor = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFFE8E8ED), Color(0xFF282C35)),
                                            ),
                                            border = com.qqmusictv.ui.components.contentActionBorder(RoundedCornerShape(8.dp)),
                                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.015f),
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                AsyncImage(
                                                    model = song.artworkUrl(100),
                                                    contentDescription = song.title,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.size(34.dp).clip(RoundedCornerShape(4.dp)),
                                                )
                                                Spacer(Modifier.width(10.dp))
                                                Column(Modifier.weight(1f)) {
                                                    Text(
                                                        song.title,
                                                        fontSize = 13.sp,
                                                        fontWeight = if (isActiveSong) FontWeight.SemiBold else FontWeight.Normal,
                                                        color = if (isActiveSong) com.qqmusictv.ui.theme.AppPalette.adaptive(com.qqmusictv.ui.theme.AppPalette.accent, Color(0xFFE6E9F0)) else com.qqmusictv.ui.theme.AppPalette.primary,
                                                        maxLines = 1,
                                                    )
                                                    Text(
                                                        listOf(song.artistName, song.albumName)
                                                            .filter { it.isNotBlank() }
                                                            .joinToString(" — "),
                                                        fontSize = 12.sp,
                                                        color = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFF6E6E73), Color(0xFFB1B1B8)),
                                                        maxLines = 1,
                                                    )
                                                }
                                                if (isActiveSong) {
                                                    com.qqmusictv.ui.components.Icon(
                                                        com.qqmusictv.ui.components.Glyph.PLAY,
                                                        size = 11.dp,
                                                        color = com.qqmusictv.ui.theme.AppPalette.adaptive(com.qqmusictv.ui.theme.AppPalette.accent, Color(0xFFE6E9F0)),
                                                    )
                                                    Spacer(Modifier.width(6.dp))
                                                }
                                                Text(song.durationFormatted, fontSize = 12.sp, color = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFF6E6E73), Color(0xFFB1B1B8)))
                                            }
                                        }
                                    }
                                    if (row.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                        if (results.albums.isNotEmpty()) {
                            item(key = "album-heading", contentType = "section_heading") {
                                Text(tr(R.string.msg_070), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = com.qqmusictv.ui.theme.AppPalette.primary, modifier = Modifier.padding(start = pageHorizontalInset, end = pageHorizontalInset, bottom = 10.dp))
                            }
                            itemsIndexed(results.albums.chunked(albumColumns), key = { _, row -> "album-row-${row.first().id}" }, contentType = { _, _ -> "album_row" }) { _, row ->
                                Row(Modifier.fillMaxWidth().padding(horizontal = pageHorizontalInset).padding(bottom = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                    row.forEach { album ->
                                        androidx.compose.runtime.key(album.id) {
                                            val isPlaylist = album.id.startsWith("pl.") || album.id.startsWith("p.")
                                            AlbumCard(album = album, size = 110, onClick = {
                                                if (isPlaylist) onPlaylistClick(album.id, album.title, album.artworkUrl(500) ?: "")
                                                else onAlbumClick(album.id)
                                            })
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (state.isLoading) {
                        CircularProgressIndicator(
                            color = com.qqmusictv.ui.theme.AppPalette.accent,
                            strokeWidth = 2.dp,
                            modifier = Modifier.align(Alignment.TopEnd).padding(end = pageHorizontalInset, top = 4.dp).size(18.dp),
                        )
                    }
                    }
                }
                state.query.isNotBlank() && state.error != null -> {
                    val errorRetryFocus = remember { FocusRequester() }
                    LaunchedEffect(state.error, tabBarFocused) {
                        if (!tabBarFocused) {
                            androidx.compose.runtime.withFrameNanos { }
                            runCatching { errorRetryFocus.requestFocus() }
                        }
                    }
                    Box(Modifier.fillMaxSize(), Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(tr(R.string.msg_072), color = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFF6E6E73), Color(0xFFB1B1B8)), fontSize = 16.sp)
                            Spacer(Modifier.height(16.dp))
                            Surface(
                                onClick = { vm.commitSearch() },
                                modifier = Modifier
                                    .focusRequester(errorRetryFocus)
                                    .returnToTabOnUp { onReturnToTab?.invoke() },
                                colors = ClickableSurfaceDefaults.colors(containerColor = com.qqmusictv.ui.theme.AppPalette.accent),
                            ) {
                                Text(
                                    tr(R.string.msg_138),
                                    color = com.qqmusictv.ui.theme.AppPalette.contentOn(com.qqmusictv.ui.theme.AppPalette.accent),
                                    fontSize = 15.sp,
                                    modifier = Modifier.padding(horizontal = 28.dp, vertical = 12.dp),
                                )
                            }
                        }
                    }
                }
                state.query.isNotBlank() && state.results != null -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    Text(tr(R.string.msg_156), color = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFF8E8E93), Color(0xFFA3A3AA)), fontSize = 16.sp)
                }
                state.query.isBlank() -> {
                    // Category tiles + recents when not searching
                    if (state.categories.isNotEmpty() || recents.isNotEmpty()) {
                        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(24.dp), contentPadding = PaddingValues(top = 4.dp, bottom = 102.dp)) {
                            // Recent searches first — retyping on a remote is the slow part.
                            if (recents.isNotEmpty()) {
                                item {
                                    Row(Modifier.padding(horizontal = pageHorizontalInset), verticalAlignment = Alignment.CenterVertically) {
                                        Text(tr(R.string.msg_157), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = com.qqmusictv.ui.theme.AppPalette.primary)
                                        Spacer(Modifier.width(12.dp))
                                        Surface(
                                            onClick = { vm.clearRecents() },
                                            shape = ClickableSurfaceDefaults.shape(ContentActionShape),
                                            colors = com.qqmusictv.ui.components.contentActionColors(com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFFE8E8ED), Color(0xFF38383D))),
                                            border = com.qqmusictv.ui.components.contentActionBorder(ContentActionShape),
                                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
                                        ) {
                                            Text(tr(R.string.msg_158), fontSize = 12.sp, color = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFF6E6E73), Color(0xFFB1B1B8)),
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp))
                                        }
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    LazyRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(horizontal = pageHorizontalInset, vertical = 12.dp)) {
                                        items(recents, key = { it }) { term ->
                                            Surface(
                                                onClick = { vm.runRecent(term) },
                                                onLongClick = { vm.removeRecent(term) },
                                                shape = ClickableSurfaceDefaults.shape(ContentActionShape),
                                                colors = com.qqmusictv.ui.components.contentActionColors(com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFFE8E8ED), Color(0xFF38383D))),
                                                border = com.qqmusictv.ui.components.contentActionBorder(ContentActionShape),
                                                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
                                            ) {
                                                Text(term, fontSize = 13.sp, color = com.qqmusictv.ui.theme.AppPalette.primary,
                                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                                            }
                                        }
                                    }
                                }
                            }
                            // Genre / mood / decade tiles — "按音乐类型浏览" grid.
                            state.categories.forEach { group ->
                                item {
                                    Text(group.title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = com.qqmusictv.ui.theme.AppPalette.primary, modifier = Modifier.padding(start = pageHorizontalInset, end = pageHorizontalInset, bottom = 10.dp))
                                    // vertical contentPadding so the focused tile's border/glow isn't
                                    // sliced at the row's top/bottom edge.
                                    LazyRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(horizontal = pageHorizontalInset, vertical = 12.dp)) {
                                        items(group.items, key = { it.id }) { cur ->
                                            CategoryTile(cur.name, cur.artworkUrl) { onCuratorClick(cur.id, cur.kind) }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Box(Modifier.fillMaxSize(), Alignment.Center) {
                            Text(tr(R.string.msg_165), color = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFF8E8E93), Color(0xFFA3A3AA)), fontSize = 16.sp)
                        }
                    }
                }
            }
        }

    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SearchContextItem(icon: String, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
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
            Text(icon, fontSize = 16.sp, color = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFF6E6E73), Color(0xFFB1B1B8)), modifier = Modifier.width(22.dp))
            Text(label, fontSize = 15.sp, color = com.qqmusictv.ui.theme.AppPalette.primary)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CuratorCard(cur: Curator, size: Int = 130, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(size.dp)) {
        Surface(
            onClick = onClick,
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
            colors = ClickableSurfaceDefaults.colors(containerColor = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFFE8E8ED), Color(0xFF38383D)), focusedContainerColor = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFFE8E8ED), Color(0xFF38383D))),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
            modifier = Modifier.size(size.dp),
        ) {
            Box(Modifier.fillMaxSize().focusedArtworkBorder(RoundedCornerShape(12.dp)), Alignment.Center) {
                if (cur.artworkUrl != null) AsyncImage(
                    model = cur.artworkUrl, contentDescription = cur.name,
                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                ) else com.qqmusictv.ui.components.Icon(com.qqmusictv.ui.components.Glyph.MUSIC_NOTE, size = 40.dp, color = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFF6E6E73), Color(0xFFB1B1B8)))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(cur.name, fontSize = 12.sp, color = com.qqmusictv.ui.theme.AppPalette.primary, maxLines = 2)
        Text(tr(R.string.msg_155), fontSize = 12.sp, color = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFF6E6E73), Color(0xFFB1B1B8)))
    }
}

/** Colourful category tile (genre/mood/decade) — editorial art with label on a scrim. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CategoryTile(name: String, artworkUrl: String?, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
        colors = ClickableSurfaceDefaults.colors(containerColor = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFFF5F5F7), Color(0xFF222225)), focusedContainerColor = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFFF5F5F7), Color(0xFF222225))),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
        border = ClickableSurfaceDefaults.border(focusedBorder = Border.None),
        modifier = Modifier.width(180.dp).height(110.dp),
    ) {
        Box(Modifier.fillMaxSize().focusedArtworkBorder(RoundedCornerShape(12.dp))) {
            if (artworkUrl != null) AsyncImage(
                model = artworkUrl, contentDescription = name,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            )
            Box(Modifier.fillMaxSize().background(
                Brush.verticalGradient(0f to Color(0x22000000), 1f to Color(0xCC000000)),
            ))
            Text(name, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White,
                maxLines = 2, modifier = Modifier.align(Alignment.BottomStart).padding(12.dp))
        }
    }
}


@Composable
private fun SearchResultsSkeleton() {
    val blockColor = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFFE8E8ED), Color(0xFF1A1D24))
    val subBlockColor = com.qqmusictv.ui.theme.AppPalette.adaptive(Color(0xFFF0F0F5), Color(0xFF15181F))
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = pageHorizontalInset, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.width(96.dp).height(16.dp).clip(RoundedCornerShape(4.dp)).background(blockColor))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                repeat(4) {
                    Box(Modifier.size(132.dp).clip(RoundedCornerShape(12.dp)).background(blockColor))
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.width(64.dp).height(16.dp).clip(RoundedCornerShape(4.dp)).background(blockColor))
            repeat(4) { rowIdx ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    repeat(2) { colIdx ->
                        Row(
                            Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(34.dp).clip(RoundedCornerShape(4.dp)).background(blockColor))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Box(Modifier.fillMaxWidth(if ((rowIdx + colIdx) % 2 == 0) 0.55f else 0.42f).height(12.dp).clip(RoundedCornerShape(3.dp)).background(blockColor))
                                Box(Modifier.fillMaxWidth(0.32f).height(10.dp).clip(RoundedCornerShape(3.dp)).background(subBlockColor))
                            }
                        }
                    }
                }
            }
        }
    }
}
