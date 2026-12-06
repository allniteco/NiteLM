package com.allniteco.nitelm.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

internal enum class MarkdownKind { Paragraph, Heading, Quote, Code }
internal data class MarkdownBlock(val kind: MarkdownKind, val text: String)

private val fencePattern = Regex("^ {0,3}(`{3,}|~{3,})(.*)$")
private val headingPattern = Regex("^ {0,3}#{1,6}\\s+(.+)$")
private val quotePattern = Regex("^ {0,3}> ?(.*)$")
private val bulletPattern = Regex("^(\\s*)[-*+]\\s+(.+)$")
private val orderedPattern = Regex("^\\s*\\d+[.)]\\s+.+$")
private val inlinePattern = Regex("""(`+)([^`\n]+?)\1|\*\*([^*\n]+)\*\*|__([^_\n]+)__|\*([^*\n]+)\*|\[([^\]\n]+)\]\((https?://[^\s)]+)\)""")

internal fun markdownBlocks(text: String): List<MarkdownBlock> = buildList {
    var fence: String? = null
    val buffer = mutableListOf<String>()
    fun flush(kind: MarkdownKind) {
        if (buffer.isNotEmpty()) add(MarkdownBlock(kind, buffer.joinToString("\n")))
        buffer.clear()
    }
    for (line in text.lineSequence()) {
        val first = line.firstOrNull { !it.isWhitespace() }
        val marker = if (first == '`' || first == '~') fencePattern.matchEntire(line) else null
        val activeFence = fence
        if (activeFence != null) {
            if (marker != null && marker.groupValues[1].first() == activeFence.first() &&
                marker.groupValues[1].length >= activeFence.length && marker.groupValues[2].isBlank()) {
                flush(MarkdownKind.Code)
                fence = null
            } else buffer.add(line)
            continue
        }
        val heading = if (first == '#') headingPattern.matchEntire(line) else null
        val quote = if (first == '>') quotePattern.matchEntire(line) else null
        val bullet = if (first == '-' || first == '*' || first == '+') bulletPattern.matchEntire(line) else null
        when {
            marker != null -> {
                flush(MarkdownKind.Paragraph)
                fence = marker.groupValues[1]
            }
            heading != null -> {
                flush(MarkdownKind.Paragraph)
                add(MarkdownBlock(MarkdownKind.Heading, heading.groupValues[1]))
            }
            quote != null -> {
                flush(MarkdownKind.Paragraph)
                add(MarkdownBlock(MarkdownKind.Quote, quote.groupValues[1]))
            }
            bullet != null -> {
                flush(MarkdownKind.Paragraph)
                add(MarkdownBlock(MarkdownKind.Paragraph, "${bullet.groupValues[1]}•  ${bullet.groupValues[2]}"))
            }
            first != null && first in '0'..'9' && orderedPattern.matches(line) -> {
                flush(MarkdownKind.Paragraph)
                add(MarkdownBlock(MarkdownKind.Paragraph, line))
            }
            first == null -> flush(MarkdownKind.Paragraph)
            else -> buffer.add(line)
        }
    }
    flush(if (fence == null) MarkdownKind.Paragraph else MarkdownKind.Code)
}

private fun inlineText(text: String) = buildAnnotatedString {
    var offset = 0
    inlinePattern.findAll(text).forEach { marker ->
        append(text.substring(offset, marker.range.first))
        val groups = marker.groupValues
        when {
            groups[1].isNotEmpty() -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(groups[2]) }
            groups[3].isNotEmpty() || groups[4].isNotEmpty() ->
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(groups[3].ifEmpty { groups[4] }) }
            groups[5].isNotEmpty() -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(groups[5]) }
            else -> append("${groups[6]} (${groups[7]})")
        }
        offset = marker.range.last + 1
    }
    append(text.substring(offset))
}

@Composable
internal fun RichText(text: String) {
    val blocks = remember(text) { markdownBlocks(text) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        blocks.forEach { block ->
            when (block.kind) {
                MarkdownKind.Code -> Text(block.text, fontFamily = FontFamily.Monospace,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(selectedChrome())
                        .horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.bodyMedium, softWrap = false)
                MarkdownKind.Heading -> Text(remember(block.text) { inlineText(block.text) }, style = MaterialTheme.typography.titleLarge)
                MarkdownKind.Quote -> Text(remember(block.text) { inlineText(block.text) }, Modifier.padding(start = 12.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontStyle = FontStyle.Italic)
                MarkdownKind.Paragraph -> Text(remember(block.text) { inlineText(block.text) }, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
