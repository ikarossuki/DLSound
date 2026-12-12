package com.github.anrimian.musicplayer.ui.v12

import com.github.anrimian.musicplayer.core.library.LibrarySort
import com.github.anrimian.musicplayer.core.subtitles.SubtitleMode

internal enum class LayoutMode(val id: String, val label: String, val sections: List<Section>) {
    Voice("voice","音声模式（默认）",listOf(Section.Works,Section.Folders,Section.Playlists,Section.Me)),
    Classic("classic","传统音乐库",listOf(Section.Folders,Section.Albums,Section.Artists,Section.Playlists,Section.Me));

    fun restored(preferences: org.json.JSONObject) =
        if(preferences.has("layoutMode")) from(preferences.getString("layoutMode")) else this
    fun visible(section: Section?) = section?.takeIf { it in sections } ?: sections.first()
    companion object { fun from(id: String?) = entries.find { it.id == id } ?: Voice }
}

internal enum class PlayerTheme(val id: String, val label: String) {
    System("system","跟随系统"), Light("light","浅色"), Dark("dark","深色");
    fun dark(systemDark: Boolean) = this == Dark || this == System && systemDark
    companion object { fun from(id: String?) = entries.find { it.id == id } ?: System }
}
internal enum class PlaybackRepeat(val id: String, val playerMode: Int) {
    Off("off",0), All("all",1), One("one",2);
    companion object { fun from(mode: Int) = entries.find { it.playerMode == mode } ?: Off }
}
internal val SubtitleMode.languageCode get() = when(this) {
    SubtitleMode.JAPANESE -> "ja"
    SubtitleMode.CHINESE -> "zh"
    SubtitleMode.BILINGUAL -> "both"
}
internal data class PlayerPreferences(
    val theme: PlayerTheme = PlayerTheme.System, val language: SubtitleMode = SubtitleMode.JAPANESE,
    val ruby: Boolean = true, val font: Int = 23, val rubyScale: Float = .42f, val depth: Boolean = true,
    val librarySort: LibrarySort = LibrarySort.Default, val speed: Float = 1f,
    val repeat: PlaybackRepeat = PlaybackRepeat.Off, val shuffle: Boolean = false, val layoutMode: LayoutMode = LayoutMode.Voice,
    val keepScreenOn: Boolean = false
)

internal fun keepLyricsScreenOn(enabled: Boolean, page: Page, tab: PlayerTab, playing: Boolean, resumed: Boolean) =
    enabled && page == Page.Player && tab == PlayerTab.Lyrics && playing && resumed

internal val LibrarySort.label get() = when (this) {
    LibrarySort.Default -> "默认顺序"
    LibrarySort.TitleAsc -> "曲名 · 升序"
    LibrarySort.TitleDesc -> "曲名 · 降序"
    LibrarySort.ArtistAsc -> "音乐人 · 升序"
    LibrarySort.ArtistDesc -> "音乐人 · 降序"
    LibrarySort.AlbumAsc -> "专辑 · 升序"
    LibrarySort.AlbumDesc -> "专辑 · 降序"
    LibrarySort.DurationAsc -> "时长 · 升序"
    LibrarySort.DurationDesc -> "时长 · 降序"
}
