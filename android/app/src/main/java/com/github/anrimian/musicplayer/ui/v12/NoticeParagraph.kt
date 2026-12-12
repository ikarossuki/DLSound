package com.github.anrimian.musicplayer.ui.v12

internal data class NoticeParagraph(val text: String, val heading: Boolean)

/** Reflow desktop margins for the phone. The bundled license files remain verbatim. */
internal fun noticeParagraphs(source: String): List<NoticeParagraph> {
    val headingPattern = Regex("""(?:Preamble|\d+\. .+|[A-Z][A-Z ,]+)""")
    val sections = source.trim().split(Regex("""\r?\n\s*\r?\n"""))
    return sections.filter(String::isNotBlank).mapIndexed { index, section ->
        val lines = section.lines().map(String::trim)
        val title = lines.first().startsWith("# ") || lines.first().startsWith("## ")
        val heading = title || index == 0 ||
            (lines.size == 1 && lines.first().length < 90 && headingPattern.matches(lines.first()))
        val preserveLines = heading || lines.any { it.startsWith("- ") }
        val text = lines.joinToString(if (preserveLines) "\n" else " ")
        NoticeParagraph(if (title) text.substringAfter(' ') else text, heading)
    }
}
