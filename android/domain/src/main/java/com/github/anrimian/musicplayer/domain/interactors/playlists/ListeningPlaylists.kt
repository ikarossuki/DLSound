package com.github.anrimian.musicplayer.domain.interactors.playlists

import com.github.anrimian.musicplayer.domain.models.composition.Composition
import kotlinx.coroutines.rx3.await

class ListeningPlaylists(private val playlists: PlaylistsInteractor) {
    suspend fun create(name: String, initialTrack: Composition? = null) {
        val created = playlists.createPlaylist(name).await()
        if (initialTrack != null) {
            playlists.addCompositionsToPlaylist(listOf(initialTrack), created, false, true).await()
        }
    }

    suspend fun rename(id: Long, name: String) = playlists.updatePlaylistName(id, name)

    suspend fun delete(id: Long) = playlists.deletePlaylist(id)

    suspend fun add(id: Long, track: Composition, repeat: Boolean = false): Boolean {
        val list = playlists.getPlaylistsObservable().firstOrError().await().firstOrNull { it.id == id }
            ?: throw IllegalArgumentException("歌单已变化，请重新选择")
        return playlists.addCompositionsToPlaylist(listOf(track), list, false, !repeat).await().isNotEmpty()
    }

    suspend fun remove(id: Long, entryId: String) {
        val entry = playlists.getCompositionsObservable(id, null).firstOrError().await()
            .singleOrNull { it.entryId.toString() == entryId }
            ?: throw IllegalArgumentException("歌单条目已变化，请重新选择")
        playlists.deleteItemFromPlaylist(entry, id).await()
    }
}
