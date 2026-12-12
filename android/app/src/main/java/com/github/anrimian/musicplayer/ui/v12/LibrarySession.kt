package com.github.anrimian.musicplayer.ui.v12

import com.github.anrimian.musicplayer.core.library.VoiceRoots
import com.github.anrimian.musicplayer.data.listening.CatalogRepository
import com.github.anrimian.musicplayer.data.listening.FolderPositions
import com.github.anrimian.musicplayer.data.listening.ListeningRepository
import com.github.anrimian.musicplayer.data.listening.VoiceRootAccess
import com.github.anrimian.musicplayer.data.listening.toPlayerAudio
import com.github.anrimian.musicplayer.domain.interactors.player.LibraryPlayerInteractor
import com.github.anrimian.musicplayer.domain.interactors.player.MusicServiceInteractor
import com.github.anrimian.musicplayer.domain.interactors.storage.StorageScannerInteractor
import com.github.anrimian.musicplayer.domain.models.composition.Composition
import com.github.anrimian.musicplayer.domain.models.play_queue.PlayQueueItem
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.disposables.CompositeDisposable
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.rx3.await

/** Binds one library-player screen to the service. The service can outlive this binding. */
internal class LibrarySession(
    private val model: PlayerViewModel,
    private val catalog: CatalogRepository,
    private val documents: ListeningRepository,
    private val roots: VoiceRootAccess,
    private val positions: FolderPositions,
    private val player: LibraryPlayerInteractor,
    private val scanner: StorageScannerInteractor,
    private val service: MusicServiceInteractor,
    private val scope: CoroutineScope,
    private val mediaAllowed: () -> Boolean,
    private val onScanned: () -> Unit,
    private val notify: (String) -> Unit,
) {
    private val sources = CompositeDisposable()
    private val queueEvents = CompositeDisposable()
    private var scanJob: Job? = null
    private var observingMedia = false
    private var refreshing = false
    private var started = false
    private val state get() = model.state.value.library
    var tracks: Map<Long, Composition> = emptyMap()
        private set
    var queue: List<PlayQueueItem> = emptyList()
        private set
    private var selected: Long? = null
    val current get() = queue.find { it.itemId == selected }

    fun start() {
        val justGranted = mediaAllowed() && !observingMedia
        if (justGranted) {
            observingMedia = true
            scanner.runStorageObserver()
            scanner.rescanStorage()
        }
        if (started) {
            if (justGranted || state.error.isNotEmpty()) bindCatalog()
            return
        }
        started = true
        service.prepare()
        val main = AndroidSchedulers.mainThread()
        queueEvents.add(player.getPlayQueueObservable().observeOn(main).subscribe({
            queue = it
            publishQueue()
        }, { notify("播放队列读取失败") }))
        queueEvents.add(player.getCurrentQueueItemObservable().observeOn(main).subscribe({
            selected = it.playQueueItem?.itemId
            model.select(selected?.toString())
        }, { notify("当前音轨读取失败") }))
        bindCatalog()
    }

    private fun bindCatalog() {
        sources.clear()
        model.library { it.copy(loading = true, error = "") }
        val main = AndroidSchedulers.mainThread()
        sources.add(catalog.catalogs(mediaAllowed).observeOn(main).subscribe({ snapshot ->
            tracks = snapshot.compositions
            model.library { it.copy(catalog = snapshot.catalog, loading = false, error = "") }
            publishQueue()
        }, {
            model.library { it.copy(loading = false, error = "音乐库读取失败，请重新授权或刷新") }
        }))
        sources.add(catalog.playlists().observeOn(main).subscribe({ lists ->
            model.library { it.copy(playlists = lists) }
        }, { notify("歌单读取失败") }))
    }

    private fun publishQueue() = model.queue(queue.map {
        NativeQueueEntry(it.itemId.toString(), state.catalog.byId[it.id.toString()] ?: it.toPlayerAudio())
    }, selected?.toString())

    fun requireReady() {
        check((mediaAllowed() || state.roots.entries.any { it.error.isEmpty() }) &&
            !state.roots.scanning && started && !state.loading && state.error.isEmpty()) {
            "请先授权并等候曲库成功加载"
        }
    }

    fun scan() {
        scanJob?.cancel()
        val entries = roots.entries(state.roots.entries)
        model.library { it.copy(roots = VoiceRoots(entries, true)) }
        scanJob = scope.launch {
            try {
                val result = documents.scan(entries, positions)
                model.library { it.copy(roots = VoiceRoots(result), artworkRevision = it.artworkRevision + 1) }
                onScanned()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                model.library { it.copy(roots = VoiceRoots(entries.map { root -> root.copy(error = "扫描失败，请重试") })) }
                notify("音声目录扫描失败，请重试")
            }
        }
    }

    suspend fun refresh() {
        if (refreshing) return
        refreshing = true
        try {
            val hasRoots = state.roots.entries.isNotEmpty()
            check(mediaAllowed() || hasRoots) { "请先添加音声根目录或允许访问音乐库" }
            if (mediaAllowed()) {
                bindCatalog()
                scanner.runRescanStorage().timeout(30, TimeUnit.SECONDS).await()
            }
            if (hasRoots) {
                scan()
                val job = scanJob
                job?.join()
                if (job?.isCancelled == true || state.roots.entries.any { it.error.isNotBlank() }) return
            }
            if (state.error.isBlank()) notify("刷新完成")
        } catch (timeout: TimeoutException) {
            throw IllegalStateException("刷新超时，请重试", timeout)
        } finally {
            refreshing = false
        }
    }

    fun close() {
        scanJob?.cancel()
        sources.dispose()
        queueEvents.dispose()
    }
}
