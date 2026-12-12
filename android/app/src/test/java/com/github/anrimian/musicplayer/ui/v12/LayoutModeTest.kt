package com.github.anrimian.musicplayer.ui.v12

import org.json.JSONObject
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class LayoutModeTest {
    @Test fun layoutNavigationPreservesCommonTabsAndRehomesHiddenTabs() {
        assertEquals(listOf("作品","文件夹","歌单","我的"),LayoutMode.Voice.sections.map {it.title})
        assertEquals(listOf("文件夹","专辑","音乐人","歌单","我的"),LayoutMode.Classic.sections.map {it.title})
        assertEquals(Section.Works,LayoutMode.Voice.visible(Section.Artists))
        assertEquals(Section.Folders,LayoutMode.Classic.visible(Section.Works))
        assertEquals(Section.Playlists,LayoutMode.Classic.visible(Section.Playlists))
    }
    @Test fun layoutIsOptionalInPortablePreferences() {
        assertEquals(LayoutMode.Voice,LayoutMode.from(null))
        assertEquals(LayoutMode.Classic,LayoutMode.Classic.restored(JSONObject("""{"font":24}""")))
        LayoutMode.entries.forEach {mode->
            val json=PlayerPreferences(layoutMode=mode).backup()
            assertEquals(mode.id,json.getString("layoutMode"))
            assertEquals(mode,LayoutMode.Voice.restored(json))
        }
    }
}
