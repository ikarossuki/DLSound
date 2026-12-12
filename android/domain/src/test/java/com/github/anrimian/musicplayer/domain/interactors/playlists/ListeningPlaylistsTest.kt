package com.github.anrimian.musicplayer.domain.interactors.playlists

import com.github.anrimian.musicplayer.domain.models.composition.Composition
import com.github.anrimian.musicplayer.domain.models.composition.CompositionModel
import com.github.anrimian.musicplayer.domain.models.playlist.Playlist
import com.github.anrimian.musicplayer.domain.models.playlist.PlaylistEntry
import io.reactivex.rxjava3.core.Completable
import io.reactivex.rxjava3.core.Observable
import io.reactivex.rxjava3.core.Single
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.mockito.kotlin.*

class ListeningPlaylistsTest {
    private val service = mock<PlaylistsInteractor>()
    private val list = Playlist(7, "Evening", 0, 0, 0, 0)
    private val audio = mock<Composition>()
    private val selected = listOf<CompositionModel>(audio)
    private val commands = ListeningPlaylists(service)

    @Test fun creationFromTrackAddsItToTheCreatedPlaylist() = runBlocking {
        whenever(service.createPlaylist("Evening")).thenReturn(Single.just(list))
        whenever(service.addCompositionsToPlaylist(selected, list, false, true)).thenReturn(Single.just(selected))
        commands.create("Evening", audio)
        verify(service).addCompositionsToPlaylist(selected, list, false, true)
        Unit
    }

    @Test fun creationFromTheLibraryCanStayEmpty() = runBlocking {
        whenever(service.createPlaylist("Evening")).thenReturn(Single.just(list))
        commands.create("Evening")
        verify(service, never()).addCompositionsToPlaylist(any(), any(), any(), any())
        Unit
    }

    @Test fun skippedDuplicatesAreNotReportedAsSavedAndCanBeConfirmed() = runBlocking {
        whenever(service.getPlaylistsObservable()).thenReturn(Observable.just(listOf(list)))
        whenever(service.addCompositionsToPlaylist(selected, list, false, true)).thenReturn(Single.just(emptyList()))
        whenever(service.addCompositionsToPlaylist(selected, list, false, false)).thenReturn(Single.just(selected))
        assertFalse(commands.add(7, audio))
        assertTrue(commands.add(7, audio, repeat = true))
    }

    @Test fun removingOneOfTwoCopiesUsesItsEntryId() = runBlocking {
        val a = mock<PlaylistEntry> { on { entryId } doReturn 41L }
        val b = mock<PlaylistEntry> { on { entryId } doReturn 42L }
        whenever(service.getCompositionsObservable(7, null)).thenReturn(Observable.just(listOf(a, b)))
        whenever(service.deleteItemFromPlaylist(b, 7)).thenReturn(Completable.complete())
        commands.remove(7, "42")
        verify(service).deleteItemFromPlaylist(b, 7)
        verify(service, never()).deleteItemFromPlaylist(a, 7)
        Unit
    }

    @Test fun staleSelectionIsRejectedBeforeWriting() {
        whenever(service.getPlaylistsObservable()).thenReturn(Observable.just(emptyList()))
        assertThrows(IllegalArgumentException::class.java) { runBlocking { commands.add(7, audio) } }
        verify(service, never()).addCompositionsToPlaylist(any(), any(), any(), any())
    }
}
