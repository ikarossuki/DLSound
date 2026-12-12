package com.github.anrimian.musicplayer.domain.interactors.sleep_timer

import com.github.anrimian.musicplayer.domain.interactors.player.LibraryPlayerInteractor
import com.github.anrimian.musicplayer.domain.models.player.PlayerState
import com.github.anrimian.musicplayer.domain.repositories.SettingsRepository
import io.reactivex.rxjava3.core.Observable
import io.reactivex.rxjava3.schedulers.TestScheduler
import io.reactivex.rxjava3.subjects.BehaviorSubject
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.kotlin.*
import java.util.concurrent.TimeUnit.MILLISECONDS

class SleepTimerInteractorTest {
    private val player: LibraryPlayerInteractor = mock()
    private val prefs: SettingsRepository = mock()
    private val state = BehaviorSubject.createDefault<PlayerState>(PlayerState.PLAY)
    private val scheduler = TestScheduler()
    private val events = mutableListOf<Any>()
    private val timer = SleepTimerInteractor(player, prefs, scheduler, { events.add(it) }, { scheduler.now(MILLISECONDS) })

    @BeforeEach fun setup() {
        whenever(player.getPlayerStateObservable()).thenReturn(state)
        whenever(player.getPlayOnceFinishedObservable()).thenReturn(Observable.never())
        whenever(player.pause()).thenAnswer { events.add("pause"); state.onNext(PlayerState.PAUSE); Unit }
    }

    private fun start(duration: Long) {
        whenever(prefs.sleepTimerTime).thenReturn(duration)
        timer.start()
        scheduler.triggerActions()
    }
    private fun advance(ms: Long) = scheduler.advanceTimeBy(ms, MILLISECONDS)

    @Test fun coarseTicksAccelerateOnlyInFinalWindowAndRestoreAfterPause() {
        start(12_000)
        events.clear()
        advance(999)
        assertTrue(events.isEmpty())
        advance(1001)
        assertEquals(listOf(1f, 1f), events)
        advance(250)
        assertEquals(.975f, events.last())
        advance(4750)
        assertEquals(.5f, events.last())
        advance(5000)
        assertEquals(listOf(0f, "pause", 1f), events.takeLast(3))
        assertFalse(state.hasObservers())
        events.clear()
        advance(60000)
        assertTrue(events.isEmpty())
    }

    @Test fun shortTimerScalesFromFullVolumeAndPausingFreezesRemainingTime() {
        start(2000)
        assertEquals(1f, events.last())
        advance(1000)
        assertEquals(.5f, events.last())
        state.onNext(PlayerState.PAUSE)
        scheduler.triggerActions()
        assertEquals(1f, events.last())
        timer.onServiceDestroyed(false)
        events.clear()
        advance(8000)
        assertTrue(events.isEmpty())
        state.onNext(PlayerState.PLAY)
        scheduler.triggerActions()
        assertEquals(.5f, events.last())
        advance(1000)
        verify(player).pause()
        assertEquals(1f, events.last())
    }

    @Test fun cancellationAndReplacementInvalidateScheduledSteps() {
        start(20_000)
        advance(15_000)
        assertEquals(.5f, events.last())
        timer.stop()
        assertEquals(1f, events.last())
        assertFalse(state.hasObservers())
        start(60_000)
        advance(6000)
        assertEquals(1f, events.last())
        verify(player, never()).pause()
    }

    @Test fun endOfTrackAndServiceStopRestoreImmediately() {
        start(2000)
        advance(1000)
        timer.stopAtEndOfTrack()
        assertEquals(1f, events.last())
        assertFalse(state.hasObservers())
        assertTrue(timer.isEndOfTrack())
        advance(2000)
        verify(player, never()).pause()
        start(2000)
        advance(1000)
        timer.onServiceDestroyed(true)
        assertEquals(1f, events.last())
        assertFalse(state.hasObservers())
    }
}
