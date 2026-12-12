package com.github.anrimian.musicplayer.core.library

data class AudioTrack(
    val id: String, val title: String, val artist: String, val duration: Long,
    val album: String = "", val fileName: String = "", val comment: String = "",
    val folder: String = "local", val folderName: String = "本地音乐", val albumId: String = "",
    val albumArtist: String = "", val discNumber: Int = 1, val trackNumber: Int = Int.MAX_VALUE,
    val size: Long = 0, val coverRevision: Long = 0, val parentDocument: String = "",
    val voiceWork: String = "", val folderCover: String = "", val workCover: String = ""
)

data class Work(val key: String, val name: String, val actor: String = "", val circle: String = "", val version: String = "", val origin: String? = null)
data class Bookmark(val key: String, val source: String, val title: String, val name: String, val start: Long, val end: Long?, val created: Long)
data class StudyLibrary(val works: List<Work> = emptyList(), val bookmarks: List<Bookmark> = emptyList())
data class WorkPosition(val id: String, val ms: Long)

data class BrowserLocation(val tree: Boolean = false, val path: String = "")

data class PlayerPlaylist(val id: String, val name: String, val trackIds: List<String>, val entryIds: List<String>)

data class VoiceRoot(val uri: String, val name: String, val error: String = "")
data class VoiceRoots(val entries: List<VoiceRoot> = emptyList(), val scanning: Boolean = false)


enum class LibrarySort(val id: String) {
    Default("default"),
    TitleAsc("title-asc"),
    TitleDesc("title-desc"),
    ArtistAsc("artist-asc"),
    ArtistDesc("artist-desc"),
    AlbumAsc("album-asc"),
    AlbumDesc("album-desc"),
    DurationAsc("duration-asc"),
    DurationDesc("duration-desc");

    companion object {
        fun from(id: String?) = entries.find { it.id == id } ?: Default
    }
}
