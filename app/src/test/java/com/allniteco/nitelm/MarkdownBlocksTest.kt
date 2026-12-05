package com.allniteco.nitelm

import com.allniteco.nitelm.ui.MarkdownBlock
import com.allniteco.nitelm.ui.MarkdownKind
import com.allniteco.nitelm.ui.markdownBlocks
import org.junit.Assert.assertEquals
import org.junit.Test

class MarkdownBlocksTest {
    @Test
    fun preservesPlainLinesAndRecognizesIndentedMarkers() {
        val text = "First line\r\nsecond line\r\n\r\n  # Heading\r\n > Quote\r\n\t- Bullet\r\n  2) Item\r\n    # Plain text"

        assertEquals(
            listOf(
                MarkdownBlock(MarkdownKind.Paragraph, "First line\nsecond line"),
                MarkdownBlock(MarkdownKind.Heading, "Heading"),
                MarkdownBlock(MarkdownKind.Quote, "Quote"),
                MarkdownBlock(MarkdownKind.Paragraph, "\t•  Bullet"),
                MarkdownBlock(MarkdownKind.Paragraph, "  2) Item"),
                MarkdownBlock(MarkdownKind.Paragraph, "    # Plain text"),
            ),
            markdownBlocks(text),
        )
    }

    @Test
    fun keepsMarkdownMarkersInsideFencedCode() {
        val text = "~~~text\n# heading\n- item\n```\n~~~\nlast line"

        assertEquals(
            listOf(
                MarkdownBlock(MarkdownKind.Code, "# heading\n- item\n```"),
                MarkdownBlock(MarkdownKind.Paragraph, "last line"),
            ),
            markdownBlocks(text),
        )
    }
}
