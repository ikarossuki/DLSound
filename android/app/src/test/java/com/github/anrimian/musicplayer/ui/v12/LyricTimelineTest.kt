package com.github.anrimian.musicplayer.ui.v12

import com.github.anrimian.musicplayer.ui.learning.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class LyricTimelineTest {
    private fun cue(text: String, start: Long, end: Long) =
        SubtitleCue(text, start, end, japanese = listOf(WrittenPiece(text)))
    private fun pair(ja: List<SubtitleCue>, zh: List<SubtitleCue>) =
        SubtitlePair.combine(SubtitleDocument("vtt", "a", ja), SubtitleDocument("srt", "b", zh))
    private fun SubtitleDocument.timeline(lang: String = "both") = LyricTimeline(cues.map {
        RenderedCue(it, it.japanese.map { part -> ReadingPiece(part.text, 0, part.reading) })
    }, id == "parallel", lang)
    private fun LyricTimeline.current(at: Long): Pair<String, String?>? {
        val focus = focus(at, 10000)
        if (focus.rows.isEmpty()) return null
        val index = focus.rows.single()
        return rows[index].cue.japaneseText to translation(index, focus)
    }

    @Test fun exactPairRemainsOneRow() {
        val timeline = pair(listOf(cue("日本語", 0, 900)), listOf(cue("中文", 0, 900))).timeline()
        assertEquals(1, timeline.rows.size)
        assertEquals("日本語" to "中文", timeline.current(0))
        assertNull(timeline.current(900))
    }

    @Test fun staggeredTranslationsSwitchWithinOneCardAndKeepGapNarration() {
        val doc = pair(listOf(cue("原文", 1000, 3000)),
            listOf(cue("片头", 0, 500), cue("前半", 1150, 2000), cue("后半", 2000, 3300), cue("旁白", 3500, 4000)))
        val timeline = doc.timeline()
        assertEquals(3, timeline.rows.size)
        assertEquals("" to "片头", timeline.current(0))
        assertNull(timeline.current(500))
        assertEquals("原文" to null, timeline.current(1149))
        assertEquals("原文" to "前半", timeline.current(1150))
        assertEquals("原文" to "后半", timeline.current(2000))
        assertEquals("原文" to "后半", timeline.current(3299))
        assertNull(timeline.current(3300))
        assertEquals("" to "旁白", timeline.current(3500))
        assertEquals(timeline.focus(1150, 10000).rows, timeline.focus(2000, 10000).rows)
    }

    @Test fun translationSpanningTwoOriginalsFollowsBothWithoutDuplicatePreview() {
        val doc = pair(listOf(cue("一", 1000, 2000), cue("二", 2000, 3000)), listOf(cue("连译", 1500, 2500)))
        val timeline = doc.timeline()
        assertEquals("一" to "连译", timeline.current(1999))
        assertEquals("二" to "连译", timeline.current(2000))
        assertNull(timeline.translation(0, timeline.focus(2000, 10000)))
        assertEquals("二" to null, timeline.current(2500))
    }

    @Test fun searchAndSingleLanguageModesKeepSourceTimesAndPracticeUsesOriginal() {
        val doc = pair(listOf(cue("明日", 1000, 2000)), listOf(cue("明天", 850, 1700)))
        val ja = doc.timeline("ja")
        val zh = doc.timeline("zh")
        assertNull(ja.current(850))
        assertEquals("明日", ja.current(1999)?.first)
        assertEquals("明天", zh.current(850)?.second)
        assertNull(zh.current(1700))
        val hit = DialogueSearch(doc).find("明天").single().cue
        val offset = 250L
        assertEquals(1100L, hit.startMs + offset)
        assertEquals("明日" to "明天", doc.timeline().current(hit.startMs))
        assertEquals(1000L, DialogueSearch(doc).find("明日").single().cue.startMs)
        assertEquals(listOf(1250L..2250L), doc.practiceSentences(1100, 5000, offset))
    }

    @Test fun integratedOverlapsRetainIndependentHighlights() {
        val doc = SubtitleDocument("vtt", "v", listOf(cue("一", 0, 400), cue("二", 200, 500)))
        assertEquals(setOf(0, 1), doc.timeline().focus(250, 500).rows)
    }
}
