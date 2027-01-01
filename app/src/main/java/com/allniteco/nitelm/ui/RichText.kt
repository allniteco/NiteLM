package com.allniteco.nitelm.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.allniteco.nitelm.core.SLOGAN
import java.io.File
import kotlin.math.max

internal enum class MarkdownKind { Paragraph, Heading, Quote, Code, Math, Table, Rule }
/** [level]: how deep a heading is, 0 for the top. */
internal data class MarkdownBlock(val kind: MarkdownKind, val text: String, val level: Int = 0)

private val fencePattern = Regex("^ {0,3}(`{3,}|~{3,})(.*)$")
private val headingPattern = Regex("^ {0,3}(#{1,6})\\s+(.+)$")
private val quotePattern = Regex("^ {0,3}> ?(.*)$")
private val bulletPattern = Regex("^(\\s*)[-*+]\\s+(.+)$")
private val orderedPattern = Regex("^(\\s*\\d+[.)])\\s+(.+)$")
private val rulePattern = Regex("^ {0,3}([-*_])( *\\1){2,} *$")
private val tableSeparator = Regex("^\\s*\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)*\\|?\\s*$")
private val mathEnvironment = Regex("^\\\\begin\\{(equation|align|gather|multline|eqnarray|displaymath)\\*?\\}")

internal fun markdownBlocks(text: String): List<MarkdownBlock> = buildList {
    val lines = text.lines()
    var fence: String? = null
    val buffer = mutableListOf<String>()
    fun flush(kind: MarkdownKind) {
        if (buffer.isNotEmpty()) add(MarkdownBlock(kind, buffer.joinToString("\n")))
        buffer.clear()
    }
    /** Collects display math up to [close] (or to the end while the answer is still streaming). */
    fun math(first: String, close: String, index: Int): Int {
        if (first.contains(close)) {
            add(MarkdownBlock(MarkdownKind.Math, first.substringBefore(close).trim()))
            first.substringAfter(close).trim().takeIf { it.isNotEmpty() }?.let(buffer::add)
            return index
        }
        val parts = mutableListOf(first)
        var k = index
        while (k < lines.size) {
            val line = lines[k++]
            if (line.contains(close)) { parts += line.substringBefore(close); break }
            parts += line
        }
        add(MarkdownBlock(MarkdownKind.Math, parts.joinToString("\n").trim()))
        return k
    }
    var k = 0
    while (k < lines.size) {
        val line = lines[k++]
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
        val trimmed = line.trim()
        if (first == '$' && trimmed.startsWith("$$")) {
            flush(MarkdownKind.Paragraph)
            k = math(trimmed.removePrefix("$$"), "$$", k)
            continue
        }
        if (first == '\\' && trimmed.startsWith("\\[")) {
            flush(MarkdownKind.Paragraph)
            k = math(trimmed.removePrefix("\\["), "\\]", k)
            continue
        }
        val environment = if (first == '\\') mathEnvironment.find(trimmed) else null
        if (environment != null) {
            flush(MarkdownKind.Paragraph)
            val end = "\\end{" + trimmed.substring(7, trimmed.indexOf('}')) + "}"
            val parts = mutableListOf(line)
            if (!line.contains(end)) while (k < lines.size) {
                parts += lines[k++]
                if (parts.last().contains(end)) break
            }
            add(MarkdownBlock(MarkdownKind.Math, parts.joinToString("\n").trim()))
            continue
        }
        if (first == '|' && k < lines.size && tableSeparator.matches(lines[k])) {
            flush(MarkdownKind.Paragraph)
            val rows = mutableListOf(line, lines[k++])
            while (k < lines.size && lines[k].trimStart().startsWith("|")) rows += lines[k++]
            add(MarkdownBlock(MarkdownKind.Table, rows.joinToString("\n")))
            continue
        }
        if ((first == '-' || first == '*' || first == '_') && rulePattern.matches(line)) {
            flush(MarkdownKind.Paragraph)
            add(MarkdownBlock(MarkdownKind.Rule, ""))
            continue
        }
        val heading = if (first == '#') headingPattern.matchEntire(line) else null
        val quote = if (first == '>') quotePattern.matchEntire(line) else null
        val bullet = if (first == '-' || first == '*' || first == '+') bulletPattern.matchEntire(line) else null
        val ordered = if (first != null && first in '0'..'9') orderedPattern.matchEntire(line) else null
        when {
            marker != null -> {
                flush(MarkdownKind.Paragraph)
                fence = marker.groupValues[1]
            }
            heading != null -> {
                flush(MarkdownKind.Paragraph)
                add(MarkdownBlock(MarkdownKind.Heading, heading.groupValues[2], heading.groupValues[1].length - 1))
            }
            quote != null -> {
                flush(MarkdownKind.Paragraph)
                add(MarkdownBlock(MarkdownKind.Quote, quote.groupValues[1]))
            }
            bullet != null -> {
                flush(MarkdownKind.Paragraph)
                add(MarkdownBlock(MarkdownKind.Paragraph, "${bullet.groupValues[1]}•  ${bullet.groupValues[2]}"))
            }
            ordered != null -> {
                flush(MarkdownKind.Paragraph)
                // Models pad the number ("1.  Step"); one space reads cleanly.
                add(MarkdownBlock(MarkdownKind.Paragraph, "${ordered.groupValues[1]} ${ordered.groupValues[2]}"))
            }
            first == null -> flush(MarkdownKind.Paragraph)
            else -> buffer.add(line)
        }
    }
    flush(if (fence == null) MarkdownKind.Paragraph else MarkdownKind.Code)
}

// ---------------------------------------------------------------- Inline text

/** Inline LaTeX the way models write it. A lone "$5" is money, not math: math needs a closing "$" hugging its text. */
private const val MATH = """\$\$(.+?)\$\$|\\\[(.+?)\\\]|\\\((.+?)\\\)|(?<![\\$\w])\$(?![\s$])((?:\\.|[^$\n\\])+?)(?<![\s\\])\$(?![\w$])"""
private val inlinePattern = Regex(
    """(`+)([^`\n]+?)\1|""" + MATH +
        // A star touching a letter or digit is multiplication ("7*23", "2**3"), not emphasis.
        """|(?<![\w*])\*\*(?!\s)(.+?)(?<!\s)\*\*|__(.+?)__|(?<![\w*])\*(?![\s*])([^*\n]+?)(?<![\s*])\*(?![\w*])|\[([^\]\n]+)\]\((https?://[^\s)]+)\)""" +
        """|<br\s*/?>|<(sup|sub|b|strong|i|em|code|u|mark|small)>(.*?)</(?:sup|sub|b|strong|i|em|code|u|mark|small)>""" +
        """|</?(?:span|div|p|font|center|big|script|style|section|ul|ol|li|table|tr|td|th|tbody|thead|hr|nobr)\b[^>]*>|\\\$""",
    RegexOption.IGNORE_CASE,
)
private val protectedPattern = Regex("""(`+)[^`\n]+?\1|$MATH""")

internal class MathSpan(val id: String, val tex: String, val display: Boolean)
/** The founder's slogan has its own font. Read from its file, as some phones swap [FontFamily.Serif] for their own sans font. */
private val sloganFont: FontFamily by lazy {
    File("/system/fonts/NotoSerif-Bold.ttf").takeIf { it.canRead() }?.let { FontFamily(Font(it, FontWeight.Bold)) } ?: FontFamily.Serif
}

internal class Markup(val text: AnnotatedString, val math: List<MathSpan>)

internal fun inlineMarkup(text: String): Markup {
    val math = mutableListOf<MathSpan>()
    return Markup(buildAnnotatedString { appendInline(text, math) }, math)
}

private fun AnnotatedString.Builder.appendInline(text: String, math: MutableList<MathSpan>) {
    var offset = 0
    fun math(tex: String, display: Boolean) {
        val id = "math${math.size}"
        math += MathSpan(id, tex.trim(), display)
        appendInlineContent(id, tex.trim())
    }
    inlinePattern.findAll(text).forEach { m ->
        append(entities(text.substring(offset, m.range.first)))
        val g = m.groupValues
        when {
            g[1].isNotEmpty() -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(g[2]) }
            g[3].isNotEmpty() -> math(g[3], true)
            g[4].isNotEmpty() -> math(g[4], true)
            g[5].isNotEmpty() -> math(g[5], false)
            g[6].isNotEmpty() -> math(g[6], false)
            g[7].isNotEmpty() || g[8].isNotEmpty() ->
                g[7].ifEmpty { g[8] }.let { bold ->
                    val font = sloganFont.takeIf { bold == "$SLOGAN." }
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontFamily = font)) { appendInline(bold, math) }
                }
            g[9].isNotEmpty() -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { appendInline(g[9], math) }
            g[10].isNotEmpty() -> append("${g[10]} (${g[11]})")
            g[12].isNotEmpty() -> withStyle(when (g[12].lowercase()) {
                "sup" -> SpanStyle(baselineShift = BaselineShift.Superscript, fontSize = .75.em)
                "sub" -> SpanStyle(baselineShift = BaselineShift.Subscript, fontSize = .75.em)
                "b", "strong" -> SpanStyle(fontWeight = FontWeight.Bold)
                "i", "em" -> SpanStyle(fontStyle = FontStyle.Italic)
                "code" -> SpanStyle(fontFamily = FontFamily.Monospace)
                "u" -> SpanStyle(textDecoration = TextDecoration.Underline)
                "small" -> SpanStyle(fontSize = .85.em)
                else -> SpanStyle()
            }) { appendInline(g[13], math) }
            m.value.startsWith("<br", ignoreCase = true) -> append("\n")
            m.value == "\\$" -> append("$")
            else -> Unit // other HTML tags: dropped, their text kept
        }
        offset = m.range.last + 1
    }
    append(entities(text.substring(offset)))
}

private val entityPattern = Regex("&(#\\d{1,6}|#x[0-9a-fA-F]{1,6}|[a-zA-Z]{2,8});")
private val namedEntities = mapOf(
    "nbsp" to " ", "lt" to "<", "gt" to ">", "amp" to "&", "quot" to "\"", "apos" to "'", "times" to "×",
    "divide" to "÷", "deg" to "°", "le" to "≤", "ge" to "≥", "ne" to "≠", "plusmn" to "±", "minus" to "−",
    "middot" to "·", "sup2" to "²", "sup3" to "³", "frac12" to "½", "infin" to "∞", "asymp" to "≈", "rarr" to "→",
    "larr" to "←", "harr" to "↔", "rArr" to "⇒", "hArr" to "⇔", "micro" to "µ", "sum" to "∑", "radic" to "√",
    "part" to "∂", "nabla" to "∇", "isin" to "∈", "prop" to "∝", "hellip" to "…", "ndash" to "–", "mdash" to "—",
    "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ", "epsilon" to "ε", "theta" to "θ", "lambda" to "λ",
    "mu" to "μ", "pi" to "π", "rho" to "ρ", "sigma" to "σ", "tau" to "τ", "phi" to "φ", "omega" to "ω",
    "Gamma" to "Γ", "Delta" to "Δ", "Theta" to "Θ", "Lambda" to "Λ", "Pi" to "Π", "Sigma" to "Σ", "Phi" to "Φ",
    "Omega" to "Ω",
)

private fun entities(text: String) = if ('&' !in text) text else entityPattern.replace(text) { m ->
    val name = m.groupValues[1]
    when {
        name.startsWith("#x") -> name.drop(2).toIntOrNull(16)?.let { String(Character.toChars(it)) }
        name.startsWith("#") -> name.drop(1).toIntOrNull()?.takeIf { it <= 0x10FFFF }?.let { String(Character.toChars(it)) }
        else -> namedEntities[name]
    } ?: m.value
}

/** Table cells, split on "|" except inside code or math (a norm, $|x|$, is not a column). */
internal fun tableCells(line: String): List<String> {
    var text = line.trim()
    if (text.startsWith("|")) text = text.drop(1)
    if (text.endsWith("|") && !text.endsWith("\\|")) text = text.dropLast(1)
    val guarded = protectedPattern.findAll(text).map { it.range }.toList()
    val cells = mutableListOf<String>()
    var start = 0
    text.forEachIndexed { k, c ->
        if (c == '|' && (k == 0 || text[k - 1] != '\\') && guarded.none { k in it }) {
            cells += text.substring(start, k)
            start = k + 1
        }
    }
    cells += text.substring(start)
    return cells.map { it.trim().replace("\\|", "|") }
}

// ---------------------------------------------------------------- Rendering

@Composable
internal fun RichText(
    text: String,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    color: Color = Color.Unspecified,
    compact: Boolean = false,
) {
    val blocks = remember(text) { markdownBlocks(text) }
    val ink = color.takeOrElse { style.color.takeOrElse { LocalContentColor.current } }
    Column(verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 12.dp)) {
        blocks.forEachIndexed { index, block ->
            when (block.kind) {
                MarkdownKind.Code -> {
                    val writing = rememberWritingInk(block.text, index)
                    Text(block.text, fontFamily = FontFamily.Monospace, color = ink,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(selectedChrome())
                            .horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp).then(writing?.modifier ?: Modifier),
                        style = MaterialTheme.typography.bodyMedium, softWrap = false, onTextLayout = writing?.onLayout)
                }
                MarkdownKind.Heading -> MarkupText(block.text,
                    if (compact) style.copy(fontWeight = FontWeight.SemiBold) else MaterialTheme.typography.titleLarge, color = ink, block = index)
                MarkdownKind.Quote -> MarkupText(block.text, style.copy(fontStyle = FontStyle.Italic), Modifier.padding(start = 12.dp),
                    color = if (color != Color.Unspecified) ink else MaterialTheme.colorScheme.onSurfaceVariant, block = index)
                MarkdownKind.Paragraph -> MarkupText(block.text, style, color = ink, block = index)
                MarkdownKind.Math -> MathBlock(block.text, style, ink)
                MarkdownKind.Table -> MarkdownTable(block.text, if (compact) style else MaterialTheme.typography.bodyMedium, ink)
                MarkdownKind.Rule -> HorizontalDivider(Modifier.padding(vertical = 4.dp))
            }
        }
    }
}

/** Text with markdown emphasis, simple HTML and inline math drawn in place. */
@Composable
internal fun MarkupText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    textAlign: TextAlign? = null,
    /** Its place in the answer, so an answer that has just ended goes on fading in. */
    block: Int? = null,
) {
    val markup = remember(text) { inlineMarkup(text) }
    val ink = color.takeOrElse { style.color.takeOrElse { LocalContentColor.current } }
    val inline = if (markup.math.isEmpty()) emptyMap() else mathContent(markup.math, style, ink)
    val writing = rememberWritingInk(markup.text.text, block)
    Text(markup.text, modifier.then(writing?.modifier ?: Modifier), color = ink, style = if (textAlign != null) style.copy(textAlign = textAlign) else style,
        inlineContent = inline, onTextLayout = writing?.onLayout ?: {})
}

@Composable
private fun mathContent(spans: List<MathSpan>, style: TextStyle, color: Color): Map<String, InlineTextContent> {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(spans, style, color, density) {
        val typesetter = Typesetter(measurer, style, density)
        spans.associate { span ->
            val level = if (span.display) 0 else 1
            val box = typesetter.layout(parseTex(span.tex), level)
            val axis = typesetter.axisOf(level)
            // Centred on the math axis, which sits where the text's middle is.
            val half = max(box.ascent - axis, box.descent + axis)
            val placeholder = with(density) {
                Placeholder(max(box.width + 2f, 1f).toSp(), (2 * half).toSp(), PlaceholderVerticalAlign.TextCenter)
            }
            span.id to InlineTextContent(placeholder) {
                Canvas(Modifier.fillMaxSize().semantics { contentDescription = span.tex }) {
                    box.paint(this, 1f, half + axis, color)
                }
            }
        }
    }
}

/** A displayed equation: centred, a little larger, and scrollable sideways when wider than the screen. */
@Composable
private fun MathBlock(tex: String, style: TextStyle, color: Color) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val box = remember(tex, style, density) {
        Typesetter(measurer, if (style.fontSize.isSp) style.copy(fontSize = style.fontSize * 1.08f) else style, density).layout(parseTex(tex), 0)
    }
    val pad = 6.dp
    val width = with(density) { (box.width + 8f).toDp() }
    val height = with(density) { (box.ascent + box.descent).toDp() } + pad * 2
    // Centred when it fits, scrolled sideways when it does not; no BoxWithConstraints, so intrinsic queries work.
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(Modifier.horizontalScroll(rememberScrollState())) {
            Canvas(Modifier.width(width).height(height).semantics { contentDescription = tex }) {
                box.paint(this, (size.width - box.width) / 2, pad.toPx() + box.ascent, color)
            }
        }
    }
}

@Composable
private fun MarkdownTable(raw: String, style: TextStyle, color: Color) {
    val rows = remember(raw) { raw.lines().map(::tableCells) }
    if (rows.size < 2) return
    val aligns = rows[1].map {
        when {
            it.startsWith(":") && it.endsWith(":") -> TextAlign.Center
            it.endsWith(":") -> TextAlign.End
            else -> TextAlign.Start
        }
    }
    val cells = listOf(rows[0]) + rows.drop(2)
    val columns = cells.maxOf { it.size }
    val line = MaterialTheme.colorScheme.outlineVariant
    val header = selectedChrome()
    val shape = RoundedCornerShape(12.dp)
    // The width on offer, read on the way down: horizontalScroll hands its child an unbounded width, and
    // BoxWithConstraints cannot be asked for intrinsic sizes (the reasoning timeline asks; that crashed).
    val available = remember { IntArray(1) { Int.MAX_VALUE } }
    run {
        Box(Modifier.layout { measurable, constraints ->
            available[0] = constraints.maxWidth
            val placeable = measurable.measure(constraints)
            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        }.clip(shape).border(1.dp, line, shape).horizontalScroll(rememberScrollState())) {
            Layout(content = {
                cells.forEachIndexed { r, row ->
                    for (c in 0 until columns) {
                        Box(Modifier.background(if (r == 0) header else Color.Transparent).drawBehind {
                            val w = 1.dp.toPx()
                            if (r < cells.lastIndex) drawLine(line, Offset(0f, size.height - w / 2), Offset(size.width, size.height - w / 2), w)
                            if (c < columns - 1) drawLine(line, Offset(size.width - w / 2, 0f), Offset(size.width - w / 2, size.height), w)
                        }.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            MarkupText(row.getOrElse(c) { "" }, if (r == 0) style.copy(fontWeight = FontWeight.SemiBold) else style,
                                Modifier.fillMaxWidth(), color, aligns.getOrElse(c) { TextAlign.Start })
                        }
                    }
                }
            }) { measurables, _ ->
                val widest = 280.dp.roundToPx()
                val narrowest = 56.dp.roundToPx()
                val colWidth = IntArray(columns) { c ->
                    cells.indices.maxOf { r -> measurables[r * columns + c].maxIntrinsicWidth(Constraints.Infinity) }
                        .coerceIn(narrowest, widest)
                }
                // Columns share the screen first, wrapping their text; the table scrolls sideways only when even
                // its narrowest readable columns do not fit.
                val floor = 104.dp.roundToPx()
                val excess = colWidth.sum() - available[0]
                val give = colWidth.sumOf { (it - floor).coerceAtLeast(0) }
                if (excess > 0 && give > 0) for (c in 0 until columns) {
                    colWidth[c] -= ((colWidth[c] - floor).coerceAtLeast(0) * minOf(1f, excess / give.toFloat())).toInt()
                }
                val rowHeight = IntArray(cells.size) { r ->
                    (0 until columns).maxOf { c -> measurables[r * columns + c].minIntrinsicHeight(colWidth[c]) }
                }
                val placeables = measurables.mapIndexed { k, m ->
                    m.measure(Constraints.fixed(colWidth[k % columns], rowHeight[k / columns]))
                }
                layout(colWidth.sum(), rowHeight.sum()) {
                    var y = 0
                    for (r in cells.indices) {
                        var x = 0
                        for (c in 0 until columns) { placeables[r * columns + c].place(x, y); x += colWidth[c] }
                        y += rowHeight[r]
                    }
                }
            }
        }
    }
}
