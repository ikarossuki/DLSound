package com.github.anrimian.musicplayer.ui.v12

import com.github.anrimian.musicplayer.R
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class NativeOptionsTest {
    @Test fun playlistWithCommandNameKeepsItsOwnIconAndHandler() {
        val hits = mutableListOf<String>()
        val options = Options("加入歌单", listOf(
            SheetAction("新建歌单", R.drawable.dls_add) { hits += "create" },
            SheetAction("新建歌单", R.drawable.dls_queue) { hits += "insert" }
        ))
        assertTrue(options.useIconColumn)
        assertNull(options.selected)
        assertEquals(R.drawable.dls_queue, options.actions[1].icon)
        options.actions[1].run()
        assertEquals(listOf("insert"), hits)
    }

    @Test fun radioChoicesSelectByIndexEvenWithRepeatedLabels() {
        val indices = mutableListOf<Int>()
        val options = Options("偏好版本", listOf("WAV", "WAV"), 0) { indices.add(it) }
        assertFalse(options.useIconColumn)
        assertEquals(0, options.selected)
        options.actions[1].run()
        assertEquals(listOf(1), indices)
    }

    @Test fun readingSelectionIsIndependentOfMenuLabels() {
        val words = Options("选择要修正的词语", listOf(SheetAction("作品库") {}, SheetAction("本曲字幕") {}))
        assertFalse(words.useIconColumn)
        assertNull(words.selected)
    }
}
