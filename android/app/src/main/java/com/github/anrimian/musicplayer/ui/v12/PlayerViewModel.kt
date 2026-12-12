package com.github.anrimian.musicplayer.ui.v12

import androidx.lifecycle.ViewModel
import com.github.anrimian.musicplayer.domain.interactors.player.PlayerInteractor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal data class NativeAudio(
    val id: String, val title: String, val artist: String, val duration: Long,
    val album: String = "", val fileName: String = "", val comment: String = "",
    val folder: String = "local", val folderName: String = "本地音乐", val albumId: String = "",
    val albumArtist: String = "", val discNumber: Int = 1, val trackNumber: Int = Int.MAX_VALUE,
    val size: Long = 0, val coverRevision: Long = 0, val parentDocument: String = "",
    val voiceWork: String = "", val folderCover: String = "", val workCover: String = ""
)
internal data class NativeQueueEntry(val itemId: String, val audio: NativeAudio)
internal data class TransportState(
    val entries: List<NativeQueueEntry> = emptyList(), val index: Int = -1,
    val playing: Boolean = false, val preparing: Boolean = false
) {
    val current get() = entries.getOrNull(index)?.audio
    val itemId get() = entries.getOrNull(index)?.itemId
    val duration get() = current?.duration ?: 0L
}

internal data class BrowserLocation(val tree: Boolean = false, val path: String = "")
internal data class PlayerPlaylist(val id: String, val name: String, val trackIds: List<String>, val entryIds: List<String>)
internal enum class SleepMode { Off, Timer, End }
internal data class SleepSetting(val mode: SleepMode = SleepMode.Off, val minutes: Long = 0)
internal data class Environment(
    val mediaPermission: Boolean = false, val videoOptional: Boolean = false, val videoGranted: Boolean = false,
    val treeGranted: Boolean = false, val systemDark: Boolean = false, val reducedMotion: Boolean = false,
    val appVersion: String = "", val buildCode: Int = 0, val buildKind: String = ""
)
internal data class LibraryState(
    val catalog: NativeCatalog = NativeCatalog(emptyList()), val loading: Boolean = true,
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
internal class PlayerViewModel : ViewModel() {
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

internal data class Work(val key: String, val name: String, val actor: String = "", val circle: String = "", val version: String = "", val origin: String? = null)
internal data class Bookmark(val key: String, val source: String, val title: String, val name: String, val start: Long, val end: Long?, val created: Long)
internal data class StudyLibrary(val works: List<Work> = emptyList(), val bookmarks: List<Bookmark> = emptyList())
internal data class WorkPosition(val id: String, val ms: Long)
internal data class UpdateResult(val available: Boolean, val message: String)
