package com.github.anrimian.musicplayer.ui.v12

import com.github.anrimian.musicplayer.core.subtitles.RenderedCue
import com.github.anrimian.musicplayer.core.subtitles.containsKanji
import com.github.anrimian.musicplayer.core.subtitles.validReading

internal fun NativePlayerScreen.editReading(cue: RenderedCue, save: (Int, String?) -> Unit) {
    val words = cue.pieces.withIndex().filter { containsKanji(it.value.text) }
    if (words.isEmpty()) {
        host.error("当前句没有可修正的汉字词语")
        return
    }
    fun edit(index: Int) {
        val piece = cue.pieces[index]
        prompts.input(
            "修正「${piece.text}」读音", "平假名读音", piece.reading.orEmpty(),
            validate = { if (validReading(it)) null else "请输入有效的平假名读音" },
            resetReading = { save(index, null) }
        ) { reading -> save(index, reading) }
    }
    if (words.size == 1) edit(words.single().index)
    else menu("选择要修正的词语", words.map { (index, piece) ->
        SheetAction(listOfNotNull(piece.text, piece.reading).joinToString("  ")) { edit(index) }
    })
}
