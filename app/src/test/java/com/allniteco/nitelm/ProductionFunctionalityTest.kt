package com.allniteco.nitelm

import com.allniteco.nitelm.core.Message
import com.allniteco.nitelm.core.Mode
import com.allniteco.nitelm.core.Preferences
import com.allniteco.nitelm.core.inferenceHistory
import com.allniteco.nitelm.ui.MarkdownKind
import com.allniteco.nitelm.ui.markdownBlocks
import org.junit.Assert.*
import org.junit.Test

class ProductionFunctionalityTest {
    @Test fun liteChangesOnlyInferenceLimits() {
        val settings = Preferences(context = 4096, outputTokens = 1024, threads = 4, temperature = 0.8f)
        assertEquals(settings, Mode.Adaptive.limits(settings))
        assertEquals(settings.copy(context = 1024, outputTokens = 256, threads = 2), Mode.Lite.limits(settings))
        // A file needs room to be read, in Fast too, but never more than the person allowed.
        assertEquals(2048, Mode.Lite.limits(settings.copy(context = 4096), files = true).context)
        assertEquals(1500, Mode.Lite.limits(settings.copy(context = 1500), files = true).context)
    }

    @Test fun historyBudgetKeepsLatestCompleteTurnAndDropsOldOversizeTurns() {
        val latest = listOf(Message(user = true, text = "Latest request"), Message(user = false, text = "Partial answer"))
        val earlier = List(200) { listOf(Message(user = true, text = "x".repeat(1000)), Message(user = false, text = "Reply")) }.flatten()
        val result = inferenceHistory(earlier + latest, true, 1024)
        assertTrue(result.size < 128)
        assertTrue(result.first().user)
        assertEquals(latest, result.takeLast(2))
        assertEquals(latest, inferenceHistory(earlier + latest, false, 1024))
    }

    @Test fun markdownPreservesOpenFencesAndNestedCodeMarkers() {
        val fence = "```"
        val blocks = markdownBlocks("# Heading\n\n- item\n\n${fence}kotlin\n    # literal\n\n    a()")
        assertEquals(listOf(MarkdownKind.Heading, MarkdownKind.Paragraph, MarkdownKind.Code), blocks.map { it.kind })
        assertEquals("•  item", blocks[1].text)
        assertEquals("    # literal\n\n    a()", blocks[2].text)
    }
}
