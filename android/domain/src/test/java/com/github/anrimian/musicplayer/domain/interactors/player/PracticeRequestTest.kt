package com.github.anrimian.musicplayer.domain.interactors.player

import com.github.anrimian.musicplayer.domain.models.composition.Composition
import com.github.anrimian.musicplayer.domain.models.composition.source.CompositionSource
import com.github.anrimian.musicplayer.domain.models.composition.source.LibraryCompositionSource
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.mockito.kotlin.*

class PracticeRequestTest {
    private val player = mock<PlayerInteractor>()
    private val coordinator = PlayerCoordinatorInteractor(player, mock())
    private val track = mock<Composition> { on { id } doReturn 17L }
    private val type = PlayerType.LIBRARY

    @Test fun rejectsExpiredBookmarkAndInvalidRangeBeforePlayback() {
        assertThrows(IllegalArgumentException::class.java) { PracticeRequest.Clip(3000, null, 3000) }
        assertThrows(IllegalArgumentException::class.java) { PracticeRequest.Clip(200, 200, 500) }
        assertThrows(IllegalArgumentException::class.java) { PracticeRequest.Clip(0, 201, 200) }
        assertThrows(IllegalArgumentException::class.java) { PracticeRequest.Clip(0, 50, 200, -1) }
    }

    @Test fun repeatingEachSentenceRequiresFinitePassesAndPlayableBounds() {
        assertThrows(IllegalArgumentException::class.java) { PracticeRequest.Sentences(emptyList(), 900, 1) }
        assertThrows(IllegalArgumentException::class.java) { PracticeRequest.Sentences(listOf(0L..80L), 90, 0) }
        assertThrows(IllegalArgumentException::class.java) { PracticeRequest.Sentences(listOf(90L..101L), 100, 1) }
        val pending = mutableListOf(0L..50L)
        val request = PracticeRequest.Sentences(pending, 50, 3)
        pending.clear()
        assertEquals(listOf(0L..50L), request.bounds)
    }

    @Test fun practiceCannotBeAppliedAfterTheSourceChanges() {
        coordinator.prepareToPlay(LibraryCompositionSource(track), type, 0)
        clearInvocations(player)
        assertThrows(IllegalArgumentException::class.java) {
            coordinator.changeListeningRange(type, "16", PracticeRequest.Clip(100, 500, 900))
        }
        verifyNoInteractions(player)
    }

    @Test fun bookmarksAndLoopsHaveDifferentEndBehavior() {
        coordinator.prepareToPlay(LibraryCompositionSource(track), type, 0)
        coordinator.changeListeningRange(type, "17", PracticeRequest.Clip(150, 500, 900, pauseAtEnd = true))
        coordinator.changeListeningRange(type, "17", PracticeRequest.Clip(250, 800, 900, 0))
        coordinator.changeListeningRange(type, "17", PracticeRequest.Stop)
        verify(player).listenFrom(150L, 500L, 1, true)
        verify(player).listenFrom(250L, 800L, 0, false)
        verify(player).clearListeningRange()
    }

    @Test fun externalFilesIdentifyThemselvesWithoutAnAndroidDependency() {
        val file = object : CompositionSource { override val playbackKey = "content://example/one" }
        coordinator.prepareToPlay(file, PlayerType.EXTERNAL, 0)
        val sentences = listOf(30L..310L, 500L..680L)
        coordinator.changeListeningRange(PlayerType.EXTERNAL, file.playbackKey, PracticeRequest.Sentences(sentences, 680, 3))
        verify(player).listenToSentences(sentences, 3)
    }
}
