package com.github.anrimian.musicplayer.core.subtitles

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class SubtitleTimingTest {
    @Test fun earlyOffsetKeepsTheLastCaptionVisibleUntilAudioActuallyEnds() {
        val cue = SubtitleCue("1", 9000, 12500)
        val timeline = LyricTimeline(listOf(RenderedCue(cue, emptyList())), false, "both")
        val doc = SubtitleDocument("test", "fingerprint", listOf(cue))
        val expected = 8000L..10000L
        assertEquals(expected, cue.audioRange(10000, -1000))
        assertEquals(listOf(expected), doc.practiceSentences(9800, 10000, -1000))
        assertTrue(cue.activeAt(9999, 10000, -1000))
        assertEquals(setOf(0), timeline.focus(9999, 10000, -1000).rows)
        assertFalse(cue.activeAt(10000, 10000, -1000))
        assertTrue(timeline.focus(10000, 10000, -1000).rows.isEmpty())
    }

    @Test fun openEndedCaptionsFollowTheAudioEndRegardlessOfOffset() {
        val cue = SubtitleCue("1", 100)
        assertEquals(0L..3000L, cue.audioRange(3000, -500))
        assertEquals(600L..3000L, cue.audioRange(3000, 500))
        assertFalse(cue.activeAt(599, 3000, 500))
        assertTrue(cue.activeAt(600, 3000, 500))
    }

    @Test fun clippedLinesCannotStartAnEmptyExercise() {
        val cue = SubtitleCue("1", 100, 300)
        assertNull(cue.audioRange(2000, -300))
        assertNull(cue.audioRange(2000, 1900))
        assertNull(cue.audioRange(0, 20))
        assertEquals(0L..100L, cue.audioRange(2000, -200))
        assertEquals(150L..2000L, cue.copy(endMs = Long.MAX_VALUE).audioRange(2000, 50))
    }
}
