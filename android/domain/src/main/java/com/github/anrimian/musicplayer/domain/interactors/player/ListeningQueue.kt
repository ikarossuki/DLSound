package com.github.anrimian.musicplayer.domain.interactors.player

import com.github.anrimian.musicplayer.domain.Constants.PLAY_QUEUE_MAX_ITEMS_COUNT
import com.github.anrimian.musicplayer.domain.interactors.sleep_timer.SleepTimerInteractor
import com.github.anrimian.musicplayer.domain.models.composition.Composition
import com.github.anrimian.musicplayer.domain.models.play_queue.PlayQueueItem
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.rx3.await

/** Commands use queue-entry IDs for editing and audio IDs for changing sources. */
class ListeningQueue(
    private val player: LibraryPlayerInteractor,
    private val coordinator: PlayerCoordinatorInteractor,
    private val timer: SleepTimerInteractor,
) {
    suspend fun play(ids: List<Long>, index: Int, position: Long?, available: Map<Long, Composition>) {
        require(index in ids.indices && ids.size <= PLAY_QUEUE_MAX_ITEMS_COUNT && ids.all(available::containsKey)) {
            "音轨不可用或队列过长，请刷新音乐库"
        }
        val selected = available.getValue(ids[index])
        timer.cancelEndOfTrack()
        player.setQueueAndPlay(ids, index).await()
        if (position != null) {
            awaitSource(selected.id)
            player.onSeekFinished(position.coerceIn(0, selected.duration.coerceAtLeast(0)))
        }
    }

    suspend fun append(track: Composition, next: Boolean) {
        if (next) player.addCompositionsToPlayNext(listOf(track)).await()
        else player.addCompositionsToEnd(listOf(track)).await()
    }

    /** Opening a bookmark must keep unrelated queue entries and any duplicates in place. */
    suspend fun openBookmark(track: Composition, queue: List<PlayQueueItem>) {
        val item = queue.firstOrNull { it.id == track.id } ?: run {
            append(track, false)
            player.getPlayQueueObservable()
                .filter { items -> items.any { it.id == track.id } }
                .firstOrError().timeout(8, TimeUnit.SECONDS).await()
                .first { it.id == track.id }
        }
        player.skipToItem(item.itemId)
        awaitSource(track.id)
        player.play()
    }

    private suspend fun awaitSource(id: Long) {
        coordinator.waitForLibrarySource(id).timeout(8, TimeUnit.SECONDS).await()
    }

    fun jumpTo(itemId: Long) {
        timer.cancelEndOfTrack()
        player.skipToItem(itemId)
    }

    suspend fun remove(entry: PlayQueueItem) = player.removeQueueItem(entry).await()
    suspend fun move(id: Long, target: Long) = player.moveItem(id, target).await()
    suspend fun clear() {
        timer.cancelEndOfTrack()
        player.clearPlayQueue().await()
    }
}
