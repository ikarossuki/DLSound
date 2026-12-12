package com.github.anrimian.musicplayer.ui.v12

import com.github.anrimian.musicplayer.ui.learning.CueKind
import com.github.anrimian.musicplayer.ui.learning.RenderedCue

/** Sorted by start, with a prefix maximum so a long cue can enclose several shorter ones. */
private class CueIntervals(val lines: List<RenderedCue>) {
    private val ends = LongArray(lines.size)
    init {
        for (i in lines.indices) ends[i] = maxOf(ends.getOrElse(i - 1) { 0L }, lines[i].cue.endMs ?: Long.MAX_VALUE)
    }

    fun overlapping(start: Long, end: Long): List<Int> {
        var low = 0
        var high = lines.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (lines[mid].cue.startMs < end) low = mid + 1 else high = mid
        }
        val hits = mutableListOf<Int>()
        var i = low - 1
        while (i >= 0 && ends[i] > start) {
            if ((lines[i].cue.endMs ?: Long.MAX_VALUE) > start) hits.add(i)
            i--
        }
        hits.reverse()
        return hits
    }
}

internal data class LyricFocus(val rows: Set<Int> = emptySet(), val translations: List<Int> = emptyList(),
    val originalActive: Boolean = false)

/** Display associations only. Seek, ruby corrections and practice keep using the source cues. */
internal class LyricTimeline(rendered: List<RenderedCue>, parallel: Boolean, language: String) {
    val paired = parallel && language == "both"
    private val source = CueIntervals(rendered.filter { it.cue.kind == CueKind.DIALOGUE && when {
        !parallel || paired -> true
        language == "zh" -> !it.cue.chinese.isNullOrBlank()
        else -> it.pieces.isNotEmpty()
    } })
    private val owner: IntArray
    val rows: List<RenderedCue>
    private val preview: Map<Int, List<Int>>

    init {
        val lines = source.lines
        val anchors = IntArray(lines.size) { it }
        if (paired) {
            val originals = lines.indices.filter { lines[it].pieces.isNotEmpty() }
            val japanese = CueIntervals(originals.map(lines::get))
            for (i in lines.indices) {
                if (lines[i].pieces.isNotEmpty()) continue
                val cue = lines[i].cue
                val end = cue.endMs ?: Long.MAX_VALUE
                val best = japanese.overlapping(cue.startMs, end).maxByOrNull { j ->
                    val original = japanese.lines[j].cue
                    minOf(end, original.endMs ?: Long.MAX_VALUE) - maxOf(cue.startMs, original.startMs)
                }
                if (best != null) anchors[i] = originals[best]
            }
        }
        val visible = lines.indices.filter { anchors[it] == it }
        val rowIndex = visible.withIndex().associate { it.value to it.index }
        rows = visible.map(lines::get)
        owner = IntArray(lines.size) { rowIndex.getValue(anchors[it]) }
        preview = if (paired) lines.indices.filter { !lines[it].cue.chinese.isNullOrBlank() }.groupBy { owner[it] }
            else emptyMap()
    }

    fun focus(at: Long, duration: Long): LyricFocus {
        if (at < 0 || at >= duration) return LyricFocus()
        val active = source.overlapping(at, at + 1)
        if (!paired) return LyricFocus(active.toSet())
        val original = active.firstOrNull { source.lines[it].pieces.isNotEmpty() }
        val primary = original ?: active.firstOrNull()
            ?: return LyricFocus()
        return LyricFocus(setOf(owner[primary]), active.filter { !source.lines[it].cue.chinese.isNullOrBlank() }, original != null)
    }

    fun translation(row: Int, focus: LyricFocus): String? {
        if (!paired) return rows[row].cue.chinese
        val ids = if (row in focus.rows) focus.translations
            else preview[row].orEmpty().filterNot { it in focus.translations }
        return ids.takeIf { it.isNotEmpty() }?.joinToString("\n") { source.lines[it].cue.chinese.orEmpty() }
    }

    fun affected(focus: LyricFocus) = focus.rows + focus.translations.map { owner[it] }
}
