package com.github.anrimian.musicplayer.domain.interactors.player

import com.github.anrimian.musicplayer.domain.interactors.sleep_timer.SleepTimerInteractor
import com.github.anrimian.musicplayer.domain.models.composition.Composition
import com.github.anrimian.musicplayer.domain.models.composition.source.LibraryCompositionSource
import com.github.anrimian.musicplayer.domain.models.play_queue.PlayQueueItem
import com.github.anrimian.musicplayer.domain.utils.functions.Opt
import io.reactivex.rxjava3.core.Completable
import io.reactivex.rxjava3.core.Flowable
import io.reactivex.rxjava3.core.Single
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.mockito.kotlin.*

class ListeningQueueTest {
    private val player = mock<LibraryPlayerInteractor>()
    private val coordinator = mock<PlayerCoordinatorInteractor>()
    private val timer = mock<SleepTimerInteractor>()
    private val commands = ListeningQueue(player, coordinator, timer)
    private val track = mock<Composition> { on { id } doReturn 3L; on { duration } doReturn 8000L }
    private val item = mock<PlayQueueItem> { on { id } doReturn 3L; on { itemId } doReturn 33L }

    @Test fun invalidSourceAndInvalidStartDoNotClearTheCurrentQueueOrTimer() {
        assertThrows(IllegalArgumentException::class.java) { runBlocking { commands.play(listOf(3), 0, null, emptyMap()) } }
        assertThrows(IllegalArgumentException::class.java) { runBlocking { commands.play(listOf(3), 1, 0, mapOf(3L to track)) } }
        verifyNoInteractions(player, coordinator, timer)
    }

    @Test fun resumeWaitsForTheRequestedSourceAndClampsTheSeek() = runBlocking {
        val ids = listOf(3L, 3L)
        whenever(player.setQueueAndPlay(ids, 1)).thenReturn(Completable.complete())
        whenever(coordinator.waitForLibrarySource(3L)).thenReturn(Single.just(Opt(LibraryCompositionSource(track))))
        commands.play(ids, 1, 8600, mapOf(3L to track))
        val sequence = inOrder(timer, player, coordinator)
        sequence.verify(timer).cancelEndOfTrack()
        sequence.verify(player).setQueueAndPlay(ids, 1)
        sequence.verify(coordinator).waitForLibrarySource(3L)
        sequence.verify(player).onSeekFinished(8000)
    }

    @Test fun openingAnExistingBookmarkPreservesUnrelatedTracks() = runBlocking {
        whenever(coordinator.waitForLibrarySource(3L)).thenReturn(Single.just(Opt(LibraryCompositionSource(track))))
        commands.openBookmark(track, listOf(item))
        verify(player, never()).addCompositionsToEnd(any())
        verify(player).skipToItem(33)
        verify(player).play()
    }

    @Test fun missingBookmarkTrackIsAppendedOnlyOnce() = runBlocking {
        whenever(player.addCompositionsToEnd(listOf(track))).thenReturn(Single.just(listOf(track)))
        whenever(player.getPlayQueueObservable()).thenReturn(Flowable.just(emptyList(), listOf(item)))
        whenever(coordinator.waitForLibrarySource(3L)).thenReturn(Single.just(Opt(LibraryCompositionSource(track))))
        commands.openBookmark(track, emptyList())
        verify(player).addCompositionsToEnd(listOf(track))
        verify(player).skipToItem(33)
    }
}
