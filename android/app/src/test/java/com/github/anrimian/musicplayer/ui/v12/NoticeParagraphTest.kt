package com.github.anrimian.musicplayer.ui.v12

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class NoticeParagraphTest {
    @Test fun reflowOnlyFormattingAndKeepParagraphs() {
        val source = "      First line\r\n         Version 1\r\n  \r\n  Terms and\r\nconditions.\r\n\r\n  1. Scope."
        assertEquals(listOf(
            NoticeParagraph("First line\nVersion 1", true),
            NoticeParagraph("Terms and conditions.", false),
            NoticeParagraph("1. Scope.", true)
        ), noticeParagraphs(source))
    }

    @Test fun noticeHeadingsAndListsKeepTheirStructure() {
        assertEquals(listOf(
            NoticeParagraph("Notice", true),
            NoticeParagraph("- One\n- Two", false),
            NoticeParagraph("Author", true),
            NoticeParagraph("Copyright #10", false)
        ), noticeParagraphs("# Notice\n\n- One\n- Two\n\n## Author\n\nCopyright #10"))
    }

    @Test fun emptyFileHasNoPhantomParagraph() {
        assertTrue(noticeParagraphs("  \r\n").isEmpty())
    }
}
