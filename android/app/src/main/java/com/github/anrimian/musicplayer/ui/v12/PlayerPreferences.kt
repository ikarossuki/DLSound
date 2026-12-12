package com.github.anrimian.musicplayer.ui.v12

import com.github.anrimian.musicplayer.ui.learning.SubtitleMode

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
internal enum class LibrarySort(val id: String,val label: String) {
    Default("default","默认顺序"), TitleAsc("title-asc","曲名 · 升序"), TitleDesc("title-desc","曲名 · 降序"),
    ArtistAsc("artist-asc","音乐人 · 升序"), ArtistDesc("artist-desc","音乐人 · 降序"),
    AlbumAsc("album-asc","专辑 · 升序"), AlbumDesc("album-desc","专辑 · 降序"),
    DurationAsc("duration-asc","时长 · 升序"), DurationDesc("duration-desc","时长 · 降序");
    companion object { fun from(id: String?) = entries.find { it.id == id } ?: Default }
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
