package com.github.anrimian.musicplayer.ui.v12

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.anrimian.musicplayer.core.library.AudioTrack
import com.github.anrimian.musicplayer.core.library.Bookshelf
import com.github.anrimian.musicplayer.core.library.BrowserLocation
import com.github.anrimian.musicplayer.core.library.LibraryCatalog
import com.github.anrimian.musicplayer.core.library.PlayerPlaylist
import com.github.anrimian.musicplayer.core.library.ResolveResumePoint
import com.github.anrimian.musicplayer.core.library.StudyLibrary
import com.github.anrimian.musicplayer.core.library.VoiceRoots
import com.github.anrimian.musicplayer.core.library.WorkPosition
import com.github.anrimian.musicplayer.data.listening.BackupMatches
import com.github.anrimian.musicplayer.data.listening.RestoreSession
import com.github.anrimian.musicplayer.domain.interactors.player.PlayerInteractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

internal data class NativeQueueEntry(val itemId: String, val audio: AudioTrack)
internal data class TransportState(
    val entries: List<NativeQueueEntry> = emptyList(), val index: Int = -1,
    val playing: Boolean = false, val preparing: Boolean = false
) {
    val current get() = entries.getOrNull(index)?.audio
    val itemId get() = entries.getOrNull(index)?.itemId
    val duration get() = current?.duration ?: 0L
}

internal enum class SleepMode { Off, Timer, End }
internal data class SleepSetting(val mode: SleepMode = SleepMode.Off, val minutes: Long = 0)
internal data class Environment(
    val mediaPermission: Boolean = false, val videoOptional: Boolean = false, val videoGranted: Boolean = false,
    val treeGranted: Boolean = false, val systemDark: Boolean = false, val reducedMotion: Boolean = false,
    val appVersion: String = "", val buildCode: Int = 0, val buildKind: String = ""
)
internal data class LibraryState(
    val catalog: LibraryCatalog = LibraryCatalog(emptyList()), val loading: Boolean = true,
    val error: String = "", val playlists: List<PlayerPlaylist> = emptyList(), val favorites: Set<String> = emptySet(),
    val browser: BrowserLocation = BrowserLocation(), val roots: VoiceRoots = VoiceRoots(), val artworkRevision: Int = 0
)
internal data class SubtitleControls(val key: String = "", val offset: Long = 0, val manual: Boolean = false, val pairRule: Boolean = false)
internal data class PlayerUiState(
    val library: LibraryState = LibraryState(), val environment: Environment = Environment(),
    val prefs: PlayerPreferences = PlayerPreferences(), val subtitles: SubtitleControls = SubtitleControls(),
    val sleep: SleepSetting = SleepSetting(), val range: PlayerInteractor.ListeningRange? = null,
    val audioFailed: Boolean = false, val restore: BackupMatches? = null, val study: StudyLibrary = StudyLibrary()
)
internal class PlayerViewModel(private val resume: ResolveResumePoint) : ViewModel() {
    private val pages = MutableStateFlow(PlayerNavigation.start(false,false,false))
    val navigation = pages.asStateFlow()
    private var initialized = false
    fun restoreNavigation(initial: PlayerNavigation) {
        if (!initialized) {
            pages.value = initial
            initialized = true
        }
    }
    fun go(destination: Destination) = pages.update { it.push(destination) }
    fun pop(): Boolean {
        if (pages.value.stack.size == 1) return false
        pages.update(PlayerNavigation::pop)
        return true
    }
    fun returnToLyrics() = pages.update(PlayerNavigation::lyrics)
    fun libraryRoot() { pages.value = PlayerNavigation.start(false,false,false) }

    internal var restoreSession: RestoreSession? = null
    private val mutable = MutableStateFlow(PlayerUiState())
    val state = mutable.asStateFlow()
    // Library I/O, metadata edits and playback ticks have different lifetimes.
    // Build the index off the main thread and never rebuild it for a clock tick.
    val shelf by lazy {
        state.map { it.library.catalog to it.study.works }
            .distinctUntilChanged()
            .mapLatest { (catalog, works) ->
                withContext(Dispatchers.Default) { Bookshelf.build(catalog, works) }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Bookshelf.Empty)
    }

    suspend fun workPosition(ids: List<Long>): WorkPosition? {
        val active = transport.value.takeIf { it.playing }?.current?.let { WorkPosition(it.id, position.value) }
        val aliases = state.value.library.catalog.aliases
        return withContext(Dispatchers.Default) { resume(ids, aliases, active) }
    }

    private val playback = MutableStateFlow(TransportState())
    val transport = playback.asStateFlow()
    private val clock = MutableStateFlow(0L)
    val position = clock.asStateFlow()
    fun update(change: (PlayerUiState) -> PlayerUiState) = mutable.update(change)
    fun library(change: (LibraryState) -> LibraryState) = update { it.copy(library = change(it.library)) }
    fun queue(entries: List<NativeQueueEntry>, selected: String?) = playback.update { state ->
        state.copy(entries = entries, index = entries.indexOfFirst { it.itemId == selected })
    }
    fun select(selected: String?) = playback.update { state ->
        state.copy(index = state.entries.indexOfFirst { it.itemId == selected })
    }
    fun playback(playing: Boolean, preparing: Boolean) = playback.update { it.copy(playing = playing, preparing = preparing) }
    fun position(ms: Long) { clock.value = ms.coerceAtLeast(0) }
}
