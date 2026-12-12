package com.github.anrimian.musicplayer.ui.learning

import com.atilika.kuromoji.ipadic.Tokenizer
import com.github.anrimian.musicplayer.core.subtitles.ReadingSpan
import com.github.anrimian.musicplayer.core.subtitles.containsKanji
import com.github.anrimian.musicplayer.core.subtitles.hiragana
import com.github.anrimian.musicplayer.core.subtitles.validReading

internal object OfflineJapaneseReadings {
    const val VERSION = "kuromoji-ipadic-0.9.0-align-v1"
    private val tokenizer by lazy { Tokenizer() }

    @Synchronized
    fun spans(text: String): List<ReadingSpan> = tokenizer.tokenize(text).mapNotNull { token ->
        val start = token.position
        val surface = token.surface
        val reading = hiragana(token.reading.orEmpty())
        if (start < 0 || !text.startsWith(surface, start) || !containsKanji(surface) || !validReading(reading)) null
        else ReadingSpan(start, start + surface.length, reading)
    }
}
