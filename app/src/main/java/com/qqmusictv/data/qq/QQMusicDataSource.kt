package com.qqmusictv.data.qq

import com.qqmusictv.data.network.*
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import javax.inject.Inject
import javax.inject.Singleton

/**
 * QQ Music implementation of the catalog surface [com.qqmusictv.data.repository.MusicRepository]
 * consumes. Everything is mapped into the app's existing DTOs so the Compose UI stays untouched.
 */
@Singleton
class QQMusicDataSource @Inject constructor(
    private val api: QQMusicApi,
    private val cookies: QQCookieStore,
) {
    /** Kept for signature parity with the original source; QQ Music is region-fixed. */
    var storefront: String = "cn"

    suspend fun detectStorefront() = Unit

    // ── Mapping ───────────────────────────────────────────────────────────
    fun toSongDto(q: QQSong) = SongDto(
        id = q.mid,
        type = "songs",
        title = q.name,
        artistName = q.singerName,
        artistId = q.singerMid,
        albumId = q.albumMid,
        albumName = q.albumName,
        durationMs = q.durationSec * 1000L,
        artworkUrl = QQImages.album(q.albumMid),
        artworkBgColor = null,
        previewUrl = null,
        previewHlsUrl = null,
        hasLyrics = true,
    )

    fun toAlbumDto(q: QQAlbum) = AlbumDto(
        id = q.mid,
        title = q.name,
        artistName = q.singerName,
        artworkUrl = QQImages.album(q.mid),
        artworkBgColor = null,
        releaseDate = q.releaseDate,
        trackCount = q.trackCount,
        genreNames = listOfNotNull(q.genre),
        recordLabel = q.company,
        editorialNotes = q.description,
    )

    fun toArtistDto(q: QQArtist) = ArtistDto(
        id = q.mid,
        name = q.name,
        artworkUrl = QQImages.artist(q.mid),
    )

    fun toPlaylistDto(q: QQPlaylist, prefix: String) = PlaylistDto(
        id = prefix + q.id,
        name = q.name,
        curatorName = q.curator,
        artworkUrl = q.coverUrl,
        artworkBgColor = null,
        description = q.description,
    )

    /** Playlist cards render through [AlbumDto]; the id prefix routes them to the playlist screen. */
    fun toPlaylistAlbum(q: QQPlaylist, prefix: String = "pl.") = AlbumDto(
        id = prefix + q.id,
        title = q.name,
        artistName = q.curator,
        artworkUrl = q.coverUrl,
        artworkBgColor = null,
        releaseDate = null,
        editorialNotes = q.description,
    )

    fun toChartAlbum(id: String, name: String, cover: String?) = AlbumDto(
        id = "pl.chart.$id",
        title = name,
        artistName = "QQ音乐排行榜",
        artworkUrl = cover,
        artworkBgColor = null,
        releaseDate = null,
    )

    // ── Catalog ───────────────────────────────────────────────────────────
    suspend fun search(term: String, limit: Int = 20): Result<SearchResponse> =
        searchBySource(term, com.qqmusictv.data.netease.NeteaseEngine.isNeteaseActive(), limit)

    suspend fun searchBySource(term: String, isNetease: Boolean, limit: Int = 20): Result<SearchResponse> = runCatching {
        if (isNetease) return@runCatching com.qqmusictv.data.netease.NeteaseEngine.search(term, limit)
        val r = api.search(term, limit)
        SearchResponse(
            songs = r.songs.map(::toSongDto),
            albums = r.albums.map(::toAlbumDto),
            artists = r.artists.map(::toArtistDto),
            playlists = r.playlists.map { toPlaylistDto(it, "pl.") },
            curators = emptyList(),
        )
    }

    suspend fun album(id: String): Result<AlbumDto> = runCatching {
        if (id.startsWith("ncm_al_")) return@runCatching com.qqmusictv.data.netease.NeteaseEngine.albumDetail(id).first
        toAlbumDto(api.albumDetail(id).info)
    }

    suspend fun albumTracks(id: String): Result<List<SongDto>> = runCatching {
        if (id.startsWith("ncm_al_")) return@runCatching com.qqmusictv.data.netease.NeteaseEngine.albumDetail(id).second
        api.albumDetail(id).songs.map(::toSongDto)
    }

    suspend fun song(id: String): Result<SongDto> = runCatching {
        if (id.startsWith("ncm_")) {
            return@runCatching com.qqmusictv.data.netease.NeteaseEngine.songDetail(id) ?: error("song not found")
        }
        api.songDetail(id)?.let(::toSongDto) ?: error("song not found")
    }

    suspend fun artist(id: String): Result<ArtistDto> = runCatching {
        if (id.startsWith("ncm_ar_")) {
            val f = com.qqmusictv.data.netease.NeteaseEngine.artistDetail(id)
            return@runCatching ArtistDto(f.id, f.name, f.artworkUrl)
        }
        toArtistDto(api.singerDetail(id).info)
    }

    suspend fun artistAlbums(id: String): Result<List<AlbumDto>> = runCatching {
        if (id.startsWith("ncm_ar_")) return@runCatching com.qqmusictv.data.netease.NeteaseEngine.artistDetail(id).albums
        api.singerAlbums(id).map(::toAlbumDto)
    }

    suspend fun artistFull(id: String): Result<ArtistFullDto> = runCatching {
        if (id.startsWith("ncm_ar_")) return@runCatching com.qqmusictv.data.netease.NeteaseEngine.artistDetail(id)
        val detail = api.singerDetail(id)
        val albums = api.singerAlbums(id, 20)
        val topSongs = api.singerSongs(id, detail.info.name)
        ArtistFullDto(
            id = id,
            name = detail.info.name,
            artworkUrl = QQImages.artist(id),
            genreNames = emptyList(),
            editorialNotes = detail.description,
            topSongs = topSongs.map(::toSongDto),
            musicVideos = emptyList(),
            latestRelease = albums.firstOrNull()?.let(::toAlbumDto),
            albums = albums.map(::toAlbumDto),
            featuredAlbums = emptyList(),
            similarArtists = emptyList(),
        )
    }

    suspend fun relatedAlbums(id: String): Result<List<AlbumDto>> = Result.success(emptyList())

    suspend fun relatedSongs(seedId: String): Result<List<SongDto>> = Result.success(emptyList())

    // ── Home / Browse ─────────────────────────────────────────────────────
    // Unified into browse() so BrowseScreen never renders duplicate chart/genre shelves.
    suspend fun home(hasMut: Boolean): List<Pair<String, List<AlbumDto>>> = emptyList()

    @Volatile private var qqBrowseCache: Pair<Long, List<HomeSection>>? = null
    @Volatile private var qqGuessCache: List<com.qqmusictv.data.qq.QQSong> = emptyList()
    @Volatile private var qqDailyCache: List<com.qqmusictv.data.qq.QQSong> = emptyList()

    private suspend fun fetchGuessSongs(): List<com.qqmusictv.data.qq.QQSong> {
        val guessSongs = mutableListOf<com.qqmusictv.data.qq.QQSong>()
        runCatching {
            val fromGuess = api.guessLikeSongs(60)
            if (fromGuess.isNotEmpty()) guessSongs.addAll(fromGuess)
            if (guessSongs.size < 15) {
                val radar = api.radarSongs(page = 1, limit = 30)
                if (radar.isNotEmpty()) guessSongs.addAll(radar)
            }
        }
        val distinct = guessSongs.distinctBy { it.mid }
        if (distinct.isNotEmpty()) qqGuessCache = distinct
        return distinct
    }

    private suspend fun fetchDaily30Songs(): List<com.qqmusictv.data.qq.QQSong> = coroutineScope {
        val dailySongs = mutableListOf<com.qqmusictv.data.qq.QQSong>()
        runCatching {
            val t5 = async { runCatching { api.newSongRecommend(type = 5, limit = 30) }.getOrDefault(emptyList()) }
            val t1 = async { runCatching { api.newSongRecommend(type = 1, limit = 20) }.getOrDefault(emptyList()) }
            dailySongs.addAll(t5.await())
            dailySongs.addAll(t1.await())
        }
        val distinct = dailySongs.distinctBy { it.mid }.take(30)
        if (distinct.isNotEmpty()) qqDailyCache = distinct
        distinct
    }

    suspend fun browse(): List<HomeSection> = runCatching {
        if (com.qqmusictv.data.netease.NeteaseEngine.isNeteaseActive()) return@runCatching com.qqmusictv.data.netease.NeteaseEngine.browse()
        val now = System.currentTimeMillis()
        qqBrowseCache?.let { (ts, cached) -> if (now - ts < 180_000L && cached.isNotEmpty()) return@runCatching cached }
        android.util.Log.d("QQBrowse", "browse() clean parallel start")
        val sections = coroutineScope {
            val guessDef = async { fetchGuessSongs() }
            val dailyDef = async { fetchDaily30Songs() }
            val chartsDef = async {
                CHART_IDS.map { (id, label) ->
                    async {
                        runCatching {
                            val chart = api.chart(id, 30)
                            val cover = chart.cover ?: chart.songs.firstOrNull()?.albumMid?.let { QQImages.album(it) }
                            toChartAlbum(id, chart.name.ifEmpty { label }, cover)
                        }.getOrNull()
                    }
                }.mapNotNull { it.await() }
            }
            val recDef = async { runCatching { api.recommendPlaylists(20).map { toPlaylistAlbum(it) } }.getOrDefault(emptyList()) }
            val chineseDef = async { runCatching { api.recommendPlaylists(16, "165").map { toPlaylistAlbum(it) } }.getOrDefault(emptyList()) }
            val westernDef = async { runCatching { api.recommendPlaylists(16, "167").map { toPlaylistAlbum(it) } }.getOrDefault(emptyList()) }

            val guess = guessDef.await()
            val daily = dailyDef.await()
            val rec = recDef.await()
            val forYouCards = ArrayList<AlbumDto>()
            if (daily.isNotEmpty()) {
                forYouCards.add(
                    AlbumDto(
                        id = "pl.qq_daily30",
                        title = "每日 30 首",
                        artistName = "QQ 音乐每日精选 · ${daily.size} 首",
                        artworkUrl = daily.firstOrNull { !it.albumMid.isNullOrBlank() }?.albumMid?.let { QQImages.album(it) },
                        artworkBgColor = null,
                        releaseDate = null,
                        trackCount = daily.size,
                    )
                )
            }
            if (guess.isNotEmpty()) {
                forYouCards.add(
                    AlbumDto(
                        id = "pl.qq_guess",
                        title = "猜你喜欢",
                        artistName = "个性推荐雷达 · ${guess.size} 首",
                        artworkUrl = guess.firstOrNull { !it.albumMid.isNullOrBlank() }?.albumMid?.let { QQImages.album(it) },
                        artworkBgColor = null,
                        releaseDate = null,
                        trackCount = guess.size,
                    )
                )
            }
            if (rec.isNotEmpty()) forYouCards.addAll(rec.take(3))

            val seenIds = HashSet<String>()
            forYouCards.forEach { seenIds.add(it.id) }

            buildList {
                if (forYouCards.isNotEmpty()) add(HomeSection("为你推荐", forYouCards, style = "spotlight"))
                val charts = chartsDef.await().filter { seenIds.add(it.id) }
                if (charts.isNotEmpty()) add(HomeSection("热门排行榜", charts))
                val recClean = rec.filter { seenIds.add(it.id) }
                if (recClean.isNotEmpty()) add(HomeSection("精选歌单", recClean))
                val zh = chineseDef.await().filter { seenIds.add(it.id) }
                if (zh.isNotEmpty()) add(HomeSection("华语精选", zh))
                val west = westernDef.await().filter { seenIds.add(it.id) }
                if (west.isNotEmpty()) add(HomeSection("欧美热歌", west))
            }
        }
        if (sections.isNotEmpty()) qqBrowseCache = System.currentTimeMillis() to sections
        sections
    }.getOrDefault(emptyList())

    suspend fun genreContent(id: String): List<Pair<String, List<AlbumDto>>> = runCatching {
        val name = genreName(id)
        listOf(name to api.recommendPlaylists(30, id).map { toPlaylistAlbum(it) })
    }.getOrDefault(emptyList())

    suspend fun getCurator(id: String, isEditorial: Boolean): MultiRoomDto = runCatching {
        val categoryId = id.substringAfterLast('-')
        val name = genreName(categoryId)
        MultiRoomDto(
            id = id,
            title = name,
            sections = listOf(
                HomeSection(name, api.recommendPlaylists(30, categoryId).map { toPlaylistAlbum(it) })
            ),
        )
    }.getOrDefault(MultiRoomDto(id = id))

    suspend fun getRoom(id: String): MultiRoomDto = MultiRoomDto(id = id)

    suspend fun getMultiRoom(id: String): MultiRoomDto = MultiRoomDto(id = id)

    suspend fun getGrouping(id: String): MultiRoomDto = MultiRoomDto(id = id)

    private val genreCoverCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    private suspend fun genreCover(id: String): String? =
        genreCoverCache[id] ?: runCatching { api.recommendPlaylists(1, id).firstOrNull()?.coverUrl }
            .getOrNull()?.also { genreCoverCache[id] = it }

    suspend fun getCategories(): List<CategorySectionDto> = coroutineScope {
        val covers = GENRES.map { (id, _) -> async { genreCover(id) } }.map { it.await() }
        listOf(
            CategorySectionDto(
                title = "分类",
                items = GENRES.mapIndexed { i, (id, name) ->
                    CuratorDto(id = "c-$id", name = name, kind = "curator", artworkUrl = covers[i])
                },
            )
        )
    }

    suspend fun genres(): Result<List<GenreDto>> = Result.success(
        GENRES.map { (id, name) -> GenreDto(id, name) }
    )

    // ── Library (Unified QQ + NetEase, active source first, capped for 192MB heap) ─
    suspend fun librarySongs(): Result<LibrarySongsResponse> = runCatching {
        coroutineScope {
            val qqDef = async { if (cookies.hasLogin()) runCatching { api.favoriteSongs(cookies.uin(), 100).map(::toSongDto) }.getOrDefault(emptyList()) else emptyList() }
            val ncmDef = async { if (com.qqmusictv.data.netease.NeteaseEngine.isLoggedIn()) com.qqmusictv.data.netease.NeteaseEngine.likedSongs(100) else emptyList() }
            val qq = qqDef.await()
            val ncm = ncmDef.await()
            val merged = if (com.qqmusictv.data.netease.NeteaseEngine.isNeteaseActive()) ncm + qq else qq + ncm
            LibrarySongsResponse(merged.distinctBy { it.id }, songsNewestFirst = false)
        }
    }

    suspend fun libraryAlbums(): Result<LibraryAlbumsResponse> = runCatching {
        val ncm = if (com.qqmusictv.data.netease.NeteaseEngine.isLoggedIn()) com.qqmusictv.data.netease.NeteaseEngine.subscribedAlbums(60) else emptyList()
        LibraryAlbumsResponse(ncm)
    }

    suspend fun libraryPlaylists(): Result<LibraryPlaylistsResponse> = runCatching {
        coroutineScope {
            val qqDef = async { if (cookies.hasLogin()) runCatching { api.userPlaylists(cookies.uin()).map { toPlaylistDto(it, "p.") } }.getOrDefault(emptyList()) else emptyList() }
            val ncmDef = async { if (com.qqmusictv.data.netease.NeteaseEngine.isLoggedIn()) com.qqmusictv.data.netease.NeteaseEngine.userPlaylists() else emptyList() }
            val qq = qqDef.await()
            val ncm = ncmDef.await()
            val merged = if (com.qqmusictv.data.netease.NeteaseEngine.isNeteaseActive()) ncm + qq else qq + ncm
            LibraryPlaylistsResponse(merged.distinctBy { it.id })
        }
    }

    suspend fun libraryArtists(): Result<List<ArtistDto>> = runCatching {
        if (com.qqmusictv.data.netease.NeteaseEngine.isLoggedIn()) com.qqmusictv.data.netease.NeteaseEngine.subscribedArtists(60) else emptyList()
    }

    suspend fun playlistTracks(id: String): Result<LibrarySongsResponse> = runCatching {
        val raw = id.removePrefix("pl.").removePrefix("p.")
        if (raw.startsWith("ncm_")) return@runCatching LibrarySongsResponse(com.qqmusictv.data.netease.NeteaseEngine.playlistDetail(raw).second)
        val songs = when {
            raw == "qq_daily30" -> qqDailyCache.ifEmpty { fetchDaily30Songs() }
            raw == "qq_guess" -> qqGuessCache.ifEmpty { fetchGuessSongs() }
            raw.startsWith("chart.") -> api.chart(raw.removePrefix("chart.")).songs
            else -> api.playlistDetail(raw).songs
        }
        LibrarySongsResponse(songs.map(::toSongDto))
    }

    suspend fun addToLibrary(id: String, type: String): Result<Unit> = runCatching {
        if (id.startsWith("ncm_")) {
            check(com.qqmusictv.data.netease.NeteaseEngine.likeSong(id, true)) { "NetEase like failed" }
        }
    }

    suspend fun addToPlaylist(playlistId: String, songId: String, type: String = "songs"): Result<Unit> =
        Result.success(Unit)

    // ── Extras with no QQ equivalent ──────────────────────────────────────
    suspend fun recommendations(): Result<List<Pair<String, List<AlbumDto>>>> = runCatching { home(false) }

    suspend fun charts(genre: String? = null): Result<List<Pair<String, List<AlbumDto>>>> = runCatching {
        CHART_IDS.mapNotNull { (id, label) ->
            runCatching {
                val chart = api.chart(id, 30)
                val cover = chart.cover ?: chart.songs.firstOrNull()?.albumMid?.let { QQImages.album(it) }
                chart.name.ifEmpty { label } to listOf(toChartAlbum(id, chart.name.ifEmpty { label }, cover))
            }.getOrNull()
        }
    }

    suspend fun stationTracks(id: String): Result<List<SongDto>> = Result.success(emptyList())
    suspend fun stationStream(id: String): Result<StationStreamResponse> = Result.success(StationStreamResponse(isLive = false))
    suspend fun genreStationSongs(genreId: String): Result<List<SongDto>> = Result.success(emptyList())
    suspend fun probeStation(id: String): Result<String> = Result.success("")
    suspend fun motion(songId: String): Result<String?> = Result.success(null)
    suspend fun albumMotion(albumId: String): Result<String?> = Result.success(null)
    suspend fun playlistMotion(playlistId: String): Result<String?> = Result.success(null)

    suspend fun accountStatus(): Result<AccountStatusResponse> = Result.success(
        AccountStatusResponse(
            ok = true,
            services = listOf(AccountServiceStatus("QQ音乐", "可用")),
            checkedAt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
                .format(java.util.Date()),
        )
    )

    private fun genreName(id: String): String =
        GENRES.firstOrNull { it.first == id }?.second ?: "推荐歌单"

    companion object {
        /** QQ Music playlist category ids (from fcg_get_diss_tag_conf). */
        val GENRES = listOf(
            "165" to "国语",
            "167" to "英语",
            "169" to "日语",
            "168" to "韩语",
            "166" to "粤语",
            "11" to "摇滚",
            "24" to "电子",
            "28" to "民谣",
            "153" to "嘻哈",
            "21" to "爵士",
            "27" to "古典",
            "133" to "影视原声",
        )

        /** toplist ids → fallback label */
        val CHART_IDS = listOf(
            "26" to "热歌榜",
            "4" to "飙升榜",
            "27" to "新歌榜",
            "62" to "音乐人榜",
        )
    }
}
