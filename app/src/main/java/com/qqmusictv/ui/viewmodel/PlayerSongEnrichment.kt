package com.qqmusictv.ui.viewmodel

import androidx.lifecycle.viewModelScope
import com.qqmusictv.data.model.Song
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal fun PlayerViewModel.enrichSongIds(songId: String) = viewModelScope.launch {
    repo.getSong(songId).onSuccess { enriched ->
        if (enriched.artistId == null && enriched.albumId == null) return@onSuccess
        _state.update { s ->
            val updatedQueue = s.queue.map { q ->
                if (q.id == songId) q.copy(artistId = enriched.artistId ?: q.artistId, albumId = enriched.albumId ?: q.albumId) else q
            }
            val updatedSong = s.currentSong?.takeIf { it.id == songId }?.copy(
                artistId = enriched.artistId ?: s.currentSong.artistId,
                albumId = enriched.albumId ?: s.currentSong.albumId,
            )
            s.copy(queue = updatedQueue, currentSong = updatedSong ?: s.currentSong, song = updatedSong ?: s.song)
        }
    }
}

internal suspend fun PlayerViewModel.lookupSongIdsImpl(songId: String): Pair<String?, String?> =
    repo.getSong(songId).getOrNull()?.let { it.artistId to it.albumId } ?: (null to null)

internal suspend fun PlayerViewModel.lookupSongIdsImpl(song: Song): Pair<String?, String?> {
    val isNetease = song.id.startsWith("ncm_")
    fun validArtist(id: String?): String? = id?.takeIf {
        it.isNotBlank() && if (isNetease) it.startsWith("ncm_ar_") else (!it.startsWith("ncm_") && !it.startsWith("ne:"))
    }
    fun validAlbum(id: String?): String? = id?.takeIf {
        it.isNotBlank() && if (isNetease) it.startsWith("ncm_al_") else (!it.startsWith("ncm_") && !it.startsWith("ne:"))
    }

    var artistId = validArtist(song.artistId)
    var albumId = validAlbum(song.albumId)
    if (artistId != null && albumId != null) return artistId to albumId

    repo.getSong(song.id).getOrNull()?.let { detail ->
        if (artistId == null) artistId = validArtist(detail.artistId)
        if (albumId == null) albumId = validAlbum(detail.albumId)
    }
    if (artistId == null || albumId == null) {
        val query = listOf(song.title, song.artistName).filter { it.isNotBlank() }.joinToString(" ").trim()
        if (query.isNotBlank()) {
            repo.searchBySource(query, isNetease = isNetease, limit = 8).getOrNull()?.let { res ->
                val matchedSong = res.songs.firstOrNull {
                    it.id == song.id || it.title.equals(song.title, ignoreCase = true)
                } ?: res.songs.firstOrNull()
                if (artistId == null) {
                    artistId = validArtist(matchedSong?.artistId)
                        ?: res.artists.firstNotNullOfOrNull { validArtist(it.id) }
                }
                if (albumId == null) {
                    albumId = validAlbum(matchedSong?.albumId)
                        ?: res.albums.firstNotNullOfOrNull { validAlbum(it.id) }
                }
            }
        }
    }
    if (artistId == null && song.artistName.isNotBlank()) {
        repo.searchBySource(song.artistName, isNetease = isNetease, limit = 5).getOrNull()?.let { res ->
            artistId = res.artists.firstNotNullOfOrNull { validArtist(it.id) }
                ?: res.songs.firstNotNullOfOrNull { validArtist(it.artistId) }
        }
    }
    return artistId to albumId
}
