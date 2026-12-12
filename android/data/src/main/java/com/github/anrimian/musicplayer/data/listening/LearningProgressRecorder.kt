package com.github.anrimian.musicplayer.data.listening

import android.content.Context
import android.os.SystemClock
import com.github.anrimian.musicplayer.data.models.composition.source.ExternalCompositionSource
import com.github.anrimian.musicplayer.domain.interactors.player.ExternalPlayerInteractor
import io.reactivex.rxjava3.core.Scheduler
import io.reactivex.rxjava3.disposables.CompositeDisposable

/** Saves progress while the upstream playback service outlives its screen. */
object LearningProgressRecorder {
    private var started = false
    private val subscriptions = CompositeDisposable()
    private lateinit var store: LearningStore
    private var activeUri: String? = null
    private var duration = 0L
    private var latest: Long? = null
    private var saved: Long? = null
    private var savedAt = 0L
    private var playing = false

    fun flush(uri: String) {
        if (uri != activeUri) return
        val position = latest ?: return
        if (position == saved) return
        store.savePosition(uri, position)
        saved = position
        savedAt = SystemClock.elapsedRealtime()
    }

    fun saveSeek(uri: String, position: Long) {
        if (uri == activeUri) {
            latest = resumePosition(position)
            flush(uri)
        }
    }

    private fun resumePosition(position: Long) =
        if (duration > 0 && position >= duration) 0L else position.coerceAtLeast(0)

    @Synchronized
    fun start(context: Context, player: ExternalPlayerInteractor, main: Scheduler) {
        if (started) return
        started = true
        store = LearningStore(context.applicationContext)
        subscriptions.add(player.getCurrentSourceObservable().observeOn(main).subscribe({ source ->
            val external = source.value as? ExternalCompositionSource
            val uri = external?.uri?.toString()?.takeIf { it == store.trackUri }
            if (uri != activeUri) {
                activeUri?.let(::flush)
                activeUri = uri
                latest = null
                saved = null
            }
            duration = external?.duration ?: 0
        }, { activeUri = null }))
        subscriptions.add(player.getIsPlayingStateObservable().observeOn(main).subscribe({ value ->
            playing = value
            if (!playing) activeUri?.let(::flush)
        }, {}))
        subscriptions.add(player.getTrackPositionObservable().observeOn(main).subscribe({ position ->
            val uri = activeUri ?: return@subscribe
            latest = resumePosition(position)
            if (!playing || saved == null || latest == 0L || SystemClock.elapsedRealtime() - savedAt >= 5_000L) flush(uri)
        }, {}))
    }
}
