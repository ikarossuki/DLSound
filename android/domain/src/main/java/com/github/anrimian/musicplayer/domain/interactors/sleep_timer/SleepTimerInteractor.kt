package com.github.anrimian.musicplayer.domain.interactors.sleep_timer

import com.github.anrimian.musicplayer.domain.interactors.player.LibraryPlayerInteractor
import com.github.anrimian.musicplayer.domain.models.player.PlayerState
import com.github.anrimian.musicplayer.domain.repositories.SettingsRepository
import io.reactivex.rxjava3.core.Observable
import io.reactivex.rxjava3.core.Scheduler
import io.reactivex.rxjava3.disposables.CompositeDisposable
import io.reactivex.rxjava3.disposables.Disposable
import io.reactivex.rxjava3.disposables.SerialDisposable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.rx3.asObservable
import java.util.concurrent.TimeUnit

const val NO_TIMER = -1L
private const val FADE_WINDOW_MS = 10_000L

/** Commands, playback notifications and scheduled steps run on the UI scheduler. */
class SleepTimerInteractor(
    private val libraryPlayerInteractor: LibraryPlayerInteractor,
    private val settingsRepository: SettingsRepository,
    private val scheduler: Scheduler,
    private val setFade: (Float) -> Unit,
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000L },
) {
    private val timerCountDownFlow = MutableStateFlow(NO_TIMER)
    private val sleepTimerStateFlow = MutableStateFlow(SleepTimerState.DISABLED)
    private val countdown = CompositeDisposable()
    private val tick = SerialDisposable()
    private var remaining = 0L
    private var deadline: Long? = null
    private var fadeWindow = FADE_WINDOW_MS
    private var endOfTrack: Disposable? = null
    private var savedRepeatMode: Int? = null

    fun isEndOfTrack() = savedRepeatMode != null

    fun stopAtEndOfTrack() {
        stop()
        savedRepeatMode = libraryPlayerInteractor.getRepeatMode()
        libraryPlayerInteractor.setRepeatMode(3)
        endOfTrack = libraryPlayerInteractor.getPlayOnceFinishedObservable().observeOn(scheduler)
            .subscribe { cancelEndOfTrack() }
        timerCountDownFlow.value = -2L
    }

    fun cancelEndOfTrack() {
        endOfTrack?.dispose()
        endOfTrack = null
        savedRepeatMode?.let { previous ->
            savedRepeatMode = null
            libraryPlayerInteractor.setRepeatMode(previous)
            timerCountDownFlow.value = NO_TIMER
        }
    }

    fun start() {
        stop()
        remaining = settingsRepository.sleepTimerTime.coerceAtLeast(0L)
        fadeWindow = remaining.coerceIn(1L, FADE_WINDOW_MS)
        resume()
    }

    fun stop() {
        cancelEndOfTrack()
        cancelSteps()
        remaining = 0L
        timerCountDownFlow.value = NO_TIMER
        sleepTimerStateFlow.value = SleepTimerState.DISABLED
    }

    fun pause() {
        remaining = remainingNow()
        cancelSteps()
        timerCountDownFlow.value = remaining
        sleepTimerStateFlow.value = SleepTimerState.PAUSED
    }

    fun resume() {
        cancelSteps()
        sleepTimerStateFlow.value = SleepTimerState.ENABLED
        timerCountDownFlow.value = remaining
        countdown.add(libraryPlayerInteractor.getPlayerStateObservable()
            .map { it == PlayerState.PLAY }.distinctUntilChanged().observeOn(scheduler)
            .subscribe { playing ->
                if (playing) {
                    deadline = nowMs() + remaining
                    step()
                } else {
                    remaining = remainingNow()
                    deadline = null
                    tick.set(null)
                    setFade(1f)
                    timerCountDownFlow.value = remaining
                }
            })
    }

    private fun cancelSteps() {
        countdown.clear()
        tick.set(null)
        deadline = null
        setFade(1f)
    }

    private fun remainingNow() = deadline?.let { (it - nowMs()).coerceAtLeast(0L) } ?: remaining

    private fun step() {
        if (deadline == null) return
        val left = remainingNow()
        timerCountDownFlow.value = left
        if (left == 0L) {
            try {
                setFade(0f)
                libraryPlayerInteractor.pause()
            } finally {
                stop()
            }
            return
        }
        setFade((left.toFloat() / fadeWindow).coerceAtMost(1f))
        val delay = if (left > fadeWindow) minOf(1_000L, left - fadeWindow)
            else minOf(left, 250L, (fadeWindow / 20).coerceAtLeast(1L))
        tick.set(scheduler.scheduleDirect(::step, delay, TimeUnit.MILLISECONDS))
    }

    fun onServiceDestroyed(playing: Boolean) {
        // An ordinary pause can tear down the service. Keep its frozen countdown for resume.
        if (playing && sleepTimerStateFlow.value == SleepTimerState.ENABLED) stop()
        else setFade(1f)
    }

    fun getSleepTimerCountDownObservable(): Observable<Long> = timerCountDownFlow.asObservable()
    fun getSleepTimerStateFlow(): Flow<SleepTimerState> = sleepTimerStateFlow
    fun setPlayLastSong(playLastSong: Boolean) { settingsRepository.isSleepTimerPlayLastSong = playLastSong }
    fun setSleepTimerTime(millis: Long) {
        if (sleepTimerStateFlow.value != SleepTimerState.ENABLED) settingsRepository.sleepTimerTime = millis
    }
    fun getSleepTimerTime() = settingsRepository.sleepTimerTime
}
