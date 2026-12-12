package com.github.anrimian.musicplayer.core.subtitles

import java.security.MessageDigest

enum class SubtitleMode(val japanese: Boolean, val chinese: Boolean) {
    JAPANESE(true, false), CHINESE(false, true), BILINGUAL(true, true);

    companion object {
        fun restore(value: String?): SubtitleMode = entries.firstOrNull { it.name == value } ?: JAPANESE
    }
}

enum class CueKind { DIALOGUE, SCENE, CLEAR }
enum class ReadingOrigin { NONE, SUBTITLE, AUTOMATIC, CORRECTION }
data class WrittenPiece(val text: String, val reading: String? = null)
data class ReadingPiece(
    val text: String,
    val start: Int,
    val reading: String? = null,
    val origin: ReadingOrigin = ReadingOrigin.NONE,
) {
    val end: Int get() = start + text.length
}

data class SubtitleCue(
    val id: String,
    val startMs: Long,
    val endMs: Long? = null,
    val kind: CueKind = CueKind.DIALOGUE,
    val japanese: List<WrittenPiece> = emptyList(),
    val chinese: String? = null,
    val allowAutomaticReading: Boolean = true,
    val unlabelledText: Boolean = false,
) {
    val japaneseText: String get() = japanese.joinToString("") { it.text }
    /** Validity is checked in audio time, before translating to the subtitle clock. */
    fun activeAt(positionMs: Long, audioDuration: Long = Long.MAX_VALUE, offsetMs: Long = 0): Boolean {
        if (positionMs < 0 || positionMs >= audioDuration) return false
        val caption = subtitleTime(positionMs, offsetMs)
        return caption >= startMs && (endMs == null || caption < endMs)
    }

    /** Both single-line and continuous practice use these audio bounds. The end is exclusive. */
    fun audioRange(duration: Long, offset: Long): LongRange? {
        if (duration <= 0) return null
        fun clip(ms: Long): Long = when {
            offset > 0 && ms > Long.MAX_VALUE - offset -> duration
            else -> (ms + offset).coerceIn(0, duration)
        }
        val from = clip(startMs)
        val until = endMs?.let(::clip) ?: duration
        return if (from < until) from..until else null
    }
}

internal fun subtitleTime(position: Long, offset: Long): Long =
    if (offset < 0 && position >= Long.MAX_VALUE + offset) Long.MAX_VALUE - 1 else position - offset

data class SubtitleDocument(
    val id: String,
    val fingerprint: String,
    val cues: List<SubtitleCue>,
    val warningCount: Int = 0,
)

data class RenderedCue(val cue: SubtitleCue, val pieces: List<ReadingPiece>)

/** Use the original dialogue clock for bilingual pairs, even when only the translation is shown. */
fun SubtitleDocument.practiceSentences(position: Long, duration: Long, offset: Long): List<LongRange> {
    if (duration <= 0) return emptyList()
    val bounds = cues.asSequence()
        .filter { it.kind == CueKind.DIALOGUE && (id != "parallel" || it.japaneseText.isNotBlank()) }
        .mapNotNull { it.audioRange(duration, offset) }
        .groupBy { it.first }.toSortedMap().map { (_, group) -> group.maxBy { it.last } }
    val current = bounds.indexOfLast { position >= it.first && position < it.last }
    val first = if (current >= 0) current else bounds.indexOfFirst { it.first >= position }
    return if (first < 0) emptyList() else bounds.drop(first)
}
class SubtitleFormatException(val problem: String) : IllegalArgumentException(problem)

fun textFingerprint(text: String): String = MessageDigest.getInstance("SHA-256")
    .digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

fun normalizeCueTimes(cues: List<SubtitleCue>): List<SubtitleCue> {
    val ordered = cues.withIndex().sortedWith(compareBy<IndexedValue<SubtitleCue>> { it.value.startMs }.thenBy { it.index })
        .map { it.value }
    val dialogueTimes = ordered.filter { it.kind != CueKind.SCENE }.map { it.startMs }.distinct()
    return ordered.map { cue ->
        if (cue.endMs != null) cue else {
            val end = if (cue.kind == CueKind.SCENE) {
                (cue.startMs + 4_000).coerceAtLeast(cue.startMs)
            } else {
                dialogueTimes.getOrNull(dialogueTimes.binarySearch(cue.startMs) + 1) ?: Long.MAX_VALUE
            }
            cue.copy(endMs = end)
        }
    }
}

fun containsKanji(text: String): Boolean = text.codePoints().anyMatch {
    Character.UnicodeScript.of(it) == Character.UnicodeScript.HAN || it == 0x3005
}

fun hasJapaneseKana(text: String): Boolean = text.any { it in 'ぁ'..'ゖ' || it in 'ァ'..'ヺ' }

fun hiragana(text: String): String = buildString {
    text.forEach { append(if (it in 'ァ'..'ヶ') (it.code - 0x60).toChar() else it) }
}

fun validReading(reading: String): Boolean = reading.length in 1..256 &&
    reading.any { it in 'ぁ'..'ゖ' } &&
    reading.all { it in 'ぁ'..'ゖ' || it in "゙゚ー・" || it.isWhitespace() }
