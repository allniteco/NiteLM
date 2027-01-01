package com.allniteco.nitelm.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.text.LineBreaker
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.SubscriptSpan
import android.text.style.SuperscriptSpan
import android.text.style.TypefaceSpan
import android.text.style.UnderlineSpan
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import com.allniteco.nitelm.core.FileType
import com.allniteco.nitelm.core.madeType
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.ceil
import kotlin.math.max

/*
 * Files made from an answer, on this phone and without a library: PDF through Android's own writer; Word, PowerPoint and
 * Excel files as the few XML parts they are. Only the answer's text is kept, so a file is made anew whenever it is needed.
 */

/** The file an answer becomes. */
internal fun makeFile(text: String, type: FileType): ByteArray = when (type) {
    FileType.pdf -> pdfDocument(text)
    FileType.docx -> wordDocument(text)
    FileType.pptx -> presentation(text)
    FileType.xlsx -> spreadsheet(text)
    FileType.csv -> commaSeparated(text).toByteArray()
    FileType.md -> unwrapped(text).toByteArray()
    FileType.txt -> plainAnswer(unwrapped(text)).toByteArray()
    FileType.html -> (codeIn(text)?.takeIf { '<' in it } ?: webPage(text)).toByteArray()
    else -> ((codeIn(text) ?: text.trim()) + "\n").toByteArray()
}

/** What the file is called: the person's own name for it, or its title. */
internal fun madeName(text: String, made: String): String {
    if ('.' in made) return made
    val type = madeType(made)
    val blocks = fileBlocks(text)
    return (type.stem ?: blocks.firstOrNull { it.kind == MarkdownKind.Heading }?.let { answerTitle(it.text) }
        // A table without a title is called after its first column.
        ?: blocks.firstOrNull()?.takeIf { it.kind == MarkdownKind.Table }?.let { answerTitle(it.text.lineSequence().first().trim().trim('|').substringBefore('|') + " table") } ?: answerTitle(unwrapped(text))) + "." + type.name
}

/** The longest code block: a model may show how to run its code in a second, shorter one. */
private fun codeIn(text: String) = Regex("""(?ms)^ {0,3}```[^\n]*\n(.*?)(?:^ {0,3}```|\z)""").findAll(text).map { it.groupValues[1].trimEnd() }.maxByOrNull { it.length }

/** "# Climate Change as a Word Document": small models copy the request into the title. */
private val copiedKind = Regex("""(?i)^(#+ (?!.*\b(?:sav|export|convert|open|print|turn)).+?) as an? (?:word (?:document|file)|pdf(?: file)?|document|powerpoint(?: presentation)?|presentation|spreadsheet|excel (?:file|spreadsheet)|csv(?: file)?)(?=\s*(?:\n|$))""")

/** Without the fence some models put around a whole document. */
private fun unwrapped(text: String) = (Regex("""(?s)^\s*```(?:markdown|md|text|txt|plaintext)?\s*\n(.*?)(?:\n\s*```)?\s*$""").matchEntire(text)?.groupValues?.get(1)?.takeUnless { "```" in it } ?: text.trim()).replaceFirst(copiedKind, "$1")

private val greeting = Regex("""(?i)^(?:sure|certainly|of course|absolutely|okay|ok|here(?:['’]s| is| are))\b.{0,200}$""")
private val goodbye = Regex("""(?i)^(?:let me know|i hope|feel free|would you like|if you (?:need|want|have|would))\b.*$""")
private val boldLine = Regex("""^\*\*([^*\n]+)\*\*:?$""")

/** The document in [text]: what the model says to the person around it is left out, and a bold line stands for a heading where there are none. */
internal fun fileBlocks(text: String): List<MarkdownBlock> {
    val all = markdownBlocks(unwrapped(text))
    val own = all.filterIndexed { i, b -> all.size == 1 || b.kind != MarkdownKind.Paragraph || !(i == 0 && greeting.matches(b.text) || i == all.lastIndex && goodbye.matches(b.text)) }
    return if (own.any { it.kind == MarkdownKind.Heading }) own
        else own.mapIndexed { i, b -> boldLine.matchEntire(b.text)?.takeIf { b.kind == MarkdownKind.Paragraph }?.let { MarkdownBlock(MarkdownKind.Heading, it.groupValues[1], if (i == 0) 0 else 1) } ?: b }
}

private fun words(text: String) = inlineMarkup(text).text
private fun MarkdownBlock.rows() = text.lines().filterIndexed { i, _ -> i != 1 }.map(::tableCells)
private val MarkdownBlock.item get() = if (kind == MarkdownKind.Paragraph) listItem.matchEntire(text) else null

/** Whether it is read from right to left, as Arabic, Hebrew and Urdu are. */
private fun rightToLeft(text: CharSequence): Boolean {
    val first = text.firstOrNull { Character.getDirectionality(it).let { d -> d == Character.DIRECTIONALITY_LEFT_TO_RIGHT || d == Character.DIRECTIONALITY_RIGHT_TO_LEFT || d == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC } }
    return first != null && Character.getDirectionality(first) != Character.DIRECTIONALITY_LEFT_TO_RIGHT
}

private fun xml(text: String) = text.filter { it == '\t' || it >= ' ' && it != '\uFFFE' && it != '\uFFFF' }
    .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

private const val XML = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
private const val OFFICE = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
private const val PARTS = "application/vnd.openxmlformats-officedocument."

/** An Office file: its [parts] with what kind each is ("" for links between parts), the first being the document itself. */
private fun office(parts: List<Triple<String, String, String>>): ByteArray {
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zip ->
        fun part(name: String, content: String) { zip.putNextEntry(ZipEntry(name)); zip.write((XML + content).toByteArray()); zip.closeEntry() }
        part("[Content_Types].xml", "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
            "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" + parts.filter { it.second.isNotEmpty() }.joinToString("") { "<Override PartName=\"/${it.first}\" ContentType=\"$PARTS${it.second}+xml\"/>" } + "</Types>")
        part("_rels/.rels", links("officeDocument" to parts.first().first))
        parts.forEach { part(it.first, it.third) }
    }
    return out.toByteArray()
}
private fun links(vararg to: Pair<String, String>) = "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
    to.withIndex().joinToString("") { (i, link) -> "<Relationship Id=\"rId${i + 1}\" Type=\"$OFFICE/${link.first}\" Target=\"${link.second}\"/>" } + "</Relationships>"

/** [text] in pieces that each look the same. */
private fun pieces(text: AnnotatedString, piece: (text: String, bold: Boolean, italic: Boolean, code: Boolean) -> String): String {
    val edges = (listOf(0, text.length) + text.spanStyles.flatMap { listOf(it.start, it.end) }).distinct().sorted()
    return edges.zipWithNext().joinToString("") { (from, to) ->
        val styles = text.spanStyles.filter { it.start <= from && it.end >= to }.map { it.item }
        piece(text.text.substring(from, to), styles.any { it.fontWeight == FontWeight.Bold }, styles.any { it.fontStyle == FontStyle.Italic }, styles.any { it.fontFamily == FontFamily.Monospace })
    }
}

// ---------------------------------------------------------------- Word

private fun wordRuns(text: AnnotatedString, bold: Boolean = false, code: Boolean = false) = pieces(text) { words, strong, italic, mono ->
    val format = (if (code || mono) "<w:rFonts w:ascii=\"Courier New\" w:hAnsi=\"Courier New\" w:cs=\"Courier New\"/>" else "") + (if (bold || strong) "<w:b/>" else "") +
        (if (italic) "<w:i/>" else "") + (if (code) "<w:sz w:val=\"19\"/>" else "")
    "<w:r><w:rPr>$format</w:rPr>" + words.split('\n').joinToString("<w:br/>") { "<w:t xml:space=\"preserve\">${xml(it)}</w:t>" } + "</w:r>"
}

/** Headings, lists, tables and code keep their form; headings are Word's own, so its outline and contents work. */
internal fun wordDocument(text: String): ByteArray {
    fun paragraph(content: AnnotatedString, style: String = "", format: String = "", bold: Boolean = false, code: Boolean = false) = "<w:p><w:pPr>" + (if (style.isEmpty()) "" else "<w:pStyle w:val=\"$style\"/>") +
        (if (rightToLeft(content)) "<w:bidi/>" else "") + format + "</w:pPr>${wordRuns(content, bold, code)}</w:p>"
    val blocks = fileBlocks(text)
    val title = blocks.indexOfFirst { it.kind == MarkdownKind.Heading }.takeIf { it == 0 }
    val body = blocks.withIndex().joinToString("") { (i, block) ->
        when (block.kind) {
            MarkdownKind.Heading -> paragraph(words(block.text), if (i == title) "Title" else "Heading${block.level.coerceIn(1, 3)}")
            MarkdownKind.Code, MarkdownKind.Math -> paragraph(AnnotatedString(block.text), format = "<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"F5F5F7\"/><w:ind w:left=\"240\" w:right=\"240\"/>", code = true)
            MarkdownKind.Rule -> ""
            MarkdownKind.Quote -> paragraph(words(block.text), format = "<w:ind w:left=\"480\"/>")
            MarkdownKind.Table -> {
                val rows = block.rows()
                val columns = rows.maxOf { it.size }
                val border = listOf("top", "left", "bottom", "right", "insideH", "insideV").joinToString("") { "<w:$it w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"D2D2D7\"/>" }
                "<w:tbl><w:tblPr><w:tblW w:w=\"5000\" w:type=\"pct\"/><w:tblBorders>$border</w:tblBorders><w:tblCellMar><w:top w:w=\"60\" w:type=\"dxa\"/><w:left w:w=\"110\" w:type=\"dxa\"/><w:bottom w:w=\"60\" w:type=\"dxa\"/><w:right w:w=\"110\" w:type=\"dxa\"/></w:tblCellMar></w:tblPr><w:tblGrid>" +
                    "<w:gridCol w:w=\"${9026 / columns}\"/>".repeat(columns) + "</w:tblGrid>" + rows.withIndex().joinToString("") { (r, row) ->
                    "<w:tr>" + (if (r == 0) "<w:trPr><w:tblHeader/></w:trPr>" else "") + (0 until columns).joinToString("") { c ->
                        "<w:tc><w:tcPr><w:tcW w:w=\"${9026 / columns}\" w:type=\"dxa\"/>" + (if (r == 0) "<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"F5F5F7\"/>" else "") + "</w:tcPr>" +
                            paragraph(words(row.getOrElse(c) { "" }), format = "<w:spacing w:after=\"0\"/>", bold = r == 0) + "</w:tc>"
                    } + "</w:tr>"
                } + "</w:tbl>" + paragraph(AnnotatedString(""))
            }
            MarkdownKind.Paragraph -> block.item?.let { item ->
                paragraph(AnnotatedString(item.groupValues[2] + "\t") + words(item.groupValues[3]), format = (360 + item.groupValues[1].length * 180).let { "<w:tabs><w:tab w:val=\"left\" w:pos=\"$it\"/></w:tabs>" }.takeUnless { rightToLeft(item.groupValues[3]) }.orEmpty() +
                    "<w:spacing w:after=\"60\"/><w:ind w:left=\"${360 + item.groupValues[1].length * 180}\" w:hanging=\"360\"/>")
            } ?: paragraph(words(block.text))
        }
    }
    val main = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
    fun style(id: String, name: String, size: Int, before: Int, outline: Int?) = "<w:style w:type=\"paragraph\" w:styleId=\"$id\"><w:name w:val=\"$name\"/><w:basedOn w:val=\"Normal\"/><w:next w:val=\"Normal\"/><w:qFormat/>" +
        "<w:pPr><w:keepNext/><w:spacing w:before=\"$before\" w:after=\"120\" w:line=\"240\" w:lineRule=\"auto\"/>" + (if (outline == null) "" else "<w:outlineLvl w:val=\"$outline\"/>") + "</w:pPr><w:rPr><w:b/><w:bCs/><w:sz w:val=\"$size\"/><w:szCs w:val=\"$size\"/></w:rPr></w:style>"
    return office(listOf(
        Triple("word/document.xml", "wordprocessingml.document.main", "<w:document xmlns:w=\"$main\"><w:body>$body<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"1440\" w:right=\"1440\" w:bottom=\"1440\" w:left=\"1440\" w:header=\"708\" w:footer=\"708\" w:gutter=\"0\"/></w:sectPr></w:body></w:document>"),
        Triple("word/_rels/document.xml.rels", "", links("styles" to "styles.xml")),
        Triple("word/styles.xml", "wordprocessingml.styles", "<w:styles xmlns:w=\"$main\"><w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii=\"Calibri\" w:hAnsi=\"Calibri\" w:eastAsia=\"Calibri\" w:cs=\"Calibri\"/><w:color w:val=\"1D1D1F\"/><w:sz w:val=\"22\"/><w:szCs w:val=\"22\"/></w:rPr></w:rPrDefault>" +
            "<w:pPrDefault><w:pPr><w:spacing w:after=\"140\" w:line=\"276\" w:lineRule=\"auto\"/></w:pPr></w:pPrDefault></w:docDefaults><w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/><w:qFormat/></w:style>" +
            style("Title", "Title", 52, 0, null) + style("Heading1", "heading 1", 32, 320, 0) + style("Heading2", "heading 2", 26, 240, 1) + style("Heading3", "heading 3", 23, 200, 2) + "</w:styles>"),
    ))
}

// ---------------------------------------------------------------- Slides

internal class Slide(val title: String, val blocks: List<MarkdownBlock>)
internal class Deck(val title: String, val subtitle: String, val slides: List<Slide>)

/** Lines of text a slide holds at its usual size, and about how many letters fit on one. */
private const val SLIDE_LINES = 13.0
private const val SLIDE_LETTERS = 78.0
/** Fuller slides have smaller letters, in hundredths of a point. */
private fun slideSize(slide: Slide) = slide.blocks.sumOf(::lines).let { if (it <= 6) 2800 else if (it <= 9) 2400 else if (it <= 11) 2000 else 1800 }
private fun lines(block: MarkdownBlock): Double = when (block.kind) {
    MarkdownKind.Table -> block.text.lines().size - 1.0
    MarkdownKind.Code, MarkdownKind.Math -> block.text.lines().sumOf { max(1.0, ceil(it.length / 70.0)) } * .9
    else -> ceil(block.text.length / SLIDE_LETTERS) + .25
}

/** "Slide 2: Types", as a heading, in bold or as a plain line: models write all three. */
private val slideLine = Regex("""(?im)^[ #*"]*slide\s*(\d+)\s*(?:[:.–—-]\s*(.*?))?[\s*"]*$""")
private val named = Regex("""(?i)^(?:[\s#"*]+|(?:slide\s*\d+|title|(?:power ?point )?presentation|power ?point)\s*[:–—-]\s*)+""")

/** The answer as slides: one for each heading, and more where one would be too full. */
internal fun deck(text: String): Deck {
    val lines = unwrapped(text).lines()
    val marked = lines.withIndex().joinToString("\n") { (i, line) ->
        val m = slideLine.matchEntire(line) ?: return@joinToString line
        // A bare "Slide 2:" gives way to the heading right under it.
        val title = m.groupValues[2].ifEmpty { if (lines.drop(i + 1).firstOrNull { it.isNotBlank() }?.trimStart()?.startsWith("#") == true) return@joinToString "" else "Slide ${m.groupValues[1]}" }
        "\n## $title\n"
    }
    val blocks = fileBlocks(marked).filterNot { it.kind == MarkdownKind.Rule || Regex("""(?i)^\**(?:bullet|key) points:?\**:?$""").matches(it.text) }
        // "- - point": the second mark is not part of the words.
        .map { b -> b.item?.let { b.copy(text = b.text.dropLast(it.groupValues[3].length) + it.groupValues[3].replace(Regex("""^(?:[-*•]\s+)+"""), "")) } ?: b }
    val first = blocks.indexOfFirst { it.kind == MarkdownKind.Heading }
    fun name(heading: String) = words(heading).text.replace(named, "").trim().let { if (it.count { c -> c == '"' } % 2 == 1) it.trim('"') else it }.ifEmpty { words(heading).text }
    val title = if (first < 0) answerTitle(unwrapped(text)) else name(blocks[first].text)
    val rest = blocks.filterIndexed { i, _ -> i != first }
    val top = rest.filter { it.kind == MarkdownKind.Heading }.minOfOrNull { it.level }
    val groups = mutableListOf(title to mutableListOf<MarkdownBlock>())
    for (block in rest) {
        if (block.kind == MarkdownKind.Heading && block.level == top) groups += name(block.text) to mutableListOf()
        else groups.last().second += if (block.kind == MarkdownKind.Heading) MarkdownBlock(MarkdownKind.Paragraph, "**${block.text.replace("*", "")}**") else block
    }
    val opening = groups.first().second.singleOrNull()?.takeIf { it.kind == MarkdownKind.Paragraph && it.item == null && it.text.length <= 160 }
    return Deck(title, opening?.let { words(it.text).text.replace(Regex("(?i)^subtitle:\\s*"), "") }.orEmpty(), groups.filterIndexed { i, g -> i > 0 || opening == null && g.second.isNotEmpty() }.flatMap { (name, content) ->
        val pages = mutableListOf(mutableListOf<MarkdownBlock>())
        for (block in content.flatMap(::slideSized)) {
            if (pages.last().isNotEmpty() && pages.last().sumOf(::lines) + lines(block) > SLIDE_LINES) pages += mutableListOf<MarkdownBlock>()
            pages.last() += block
        }
        pages.mapIndexed { i, page -> Slide(if (i == 0) name else "$name (continued)", page) }
    })
}

/** [block] in parts that each fit on a slide. */
private fun slideSized(block: MarkdownBlock): List<MarkdownBlock> = when {
    lines(block) <= SLIDE_LINES -> listOf(block)
    block.kind == MarkdownKind.Table -> block.text.lines().let { rows -> rows.drop(2).chunked(SLIDE_LINES.toInt() - 1).map { MarkdownBlock(block.kind, (rows.take(2) + it).joinToString("\n")) } }
    block.kind == MarkdownKind.Code || block.kind == MarkdownKind.Math -> block.text.lines().chunked(SLIDE_LINES.toInt()).map { MarkdownBlock(block.kind, it.joinToString("\n")) }
    // Between sentences, or between words where a sentence is that long itself.
    else -> block.text.split(Regex("""(?<=[.!?।。])\s+""")).flatMap { s -> if (s.length < 500) listOf(s) else s.split(' ').chunked(60).map { it.joinToString(" ") } }
        .fold(mutableListOf("")) { parts, s -> if (parts.last().isNotEmpty() && parts.last().length + s.length > 500) parts += s else parts[parts.lastIndex] = (parts.last() + " " + s).trim(); parts }.map { MarkdownBlock(block.kind, it) }
}

private const val DRAWING = "xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" xmlns:r=\"$OFFICE\" xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\""
private const val LEFT = 838200
private const val ACROSS = 10515600

/** A PowerPoint file of plain, wide slides: a dark one with the title, then white ones. */
internal fun presentation(text: String): ByteArray {
    val deck = deck(text)
    fun runs(text: AnnotatedString, size: Int, color: String = "", bold: Boolean = false, code: Boolean = false) = pieces(text) { words, strong, italic, mono ->
        val look = "<a:rPr lang=\"en-US\" sz=\"$size\"" + (if (bold || strong) " b=\"1\"" else "") + (if (italic) " i=\"1\"" else "") + " dirty=\"0\">" + (if (color.isEmpty()) "" else "<a:solidFill><a:srgbClr val=\"$color\"/></a:solidFill>") +
            (if (code || mono) "<a:latin typeface=\"Courier New\"/>" else "") + "</a:rPr>"
        words.split('\n').joinToString("<a:br>$look</a:br>") { if (it.isEmpty()) "" else "<a:r>$look<a:t>${xml(it)}</a:t></a:r>" }
    }
    fun paragraph(text: AnnotatedString, size: Int, look: String = "", marks: String = "<a:buNone/>", color: String = "", bold: Boolean = false, code: Boolean = false) =
        "<a:p><a:pPr${if (rightToLeft(text)) " algn=\"r\" rtl=\"1\"" else ""}$look>$marks</a:pPr>${runs(text, size, color, bold, code)}</a:p>"
    fun frame(tag: String, y: Int, height: Int) = "<$tag:xfrm><a:off x=\"$LEFT\" y=\"$y\"/><a:ext cx=\"$ACROSS\" cy=\"$height\"/></$tag:xfrm>"
    fun box(id: Int, name: String, place: String, y: Int, height: Int, content: String, anchor: String = "t") =
        "<p:sp><p:nvSpPr><p:cNvPr id=\"$id\" name=\"$name\"/><p:cNvSpPr>${if (place.isEmpty()) "" else "<a:spLocks noGrp=\"1\"/>"}</p:cNvSpPr><p:nvPr>$place</p:nvPr></p:nvSpPr><p:spPr>${frame("a", y, height)}<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></p:spPr>" +
            "<p:txBody><a:bodyPr wrap=\"square\" lIns=\"0\" tIns=\"0\" rIns=\"0\" bIns=\"0\" anchor=\"$anchor\"><a:normAutofit/></a:bodyPr><a:lstStyle/>$content</p:txBody></p:sp>"
    fun slide(shapes: String, dark: Boolean = false) = "<p:sld $DRAWING><p:cSld>" + (if (dark) "<p:bg><p:bgPr><a:solidFill><a:srgbClr val=\"0B0B0C\"/></a:solidFill><a:effectLst/></p:bgPr></p:bg>" else "") +
        "<p:spTree>$GROUP$shapes</p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sld>"
    fun title(text: String, y: Int, height: Int, size: Int, anchor: String, color: String = "") = box(2, "Title", "<p:ph type=\"title\"/>", y, height, paragraph(AnnotatedString(text), size, color = color, bold = true), anchor)

    val slides = listOf(slide(title(deck.title, 1900000, 1900000, if (deck.title.length > 45) 4000 else 5400, "b", "FFFFFF") +
        (if (deck.subtitle.isEmpty()) "" else box(3, "Subtitle", "", 4000000, 1200000, paragraph(AnnotatedString(deck.subtitle), 2200, color = "A1A1A6"))), dark = true)) + deck.slides.mapIndexed { n, slide ->
        val size = slideSize(slide)
        var y = 1620000
        var id = 3
        val parts = mutableListOf<MutableList<MarkdownBlock>>()
        for (block in slide.blocks) if (block.kind == MarkdownKind.Table || parts.isEmpty() || parts.last().first().kind == MarkdownKind.Table) parts += mutableListOf(block) else parts.last() += block
        slide(title(slide.title, 500000, 900000, if (slide.title.length > 50) 2800 else 3400, "b") + parts.joinToString("") { part ->
            val table = part.first().takeIf { it.kind == MarkdownKind.Table }?.rows()
            if (table != null) {
                val columns = table.maxOf { it.size }
                val height = 400000
                val letters = if (columns > 5) 1200 else 1600
                "<p:graphicFrame><p:nvGraphicFramePr><p:cNvPr id=\"$id\" name=\"Table ${id++}\"/><p:cNvGraphicFramePr><a:graphicFrameLocks noGrp=\"1\"/></p:cNvGraphicFramePr><p:nvPr/></p:nvGraphicFramePr>${frame("p", y, height * table.size)}" +
                    "<a:graphic><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/table\"><a:tbl><a:tblPr firstRow=\"1\"/><a:tblGrid>" + "<a:gridCol w=\"${ACROSS / columns}\"/>".repeat(columns) + "</a:tblGrid>" +
                    table.withIndex().joinToString("") { (r, row) ->
                        "<a:tr h=\"$height\">" + (0 until columns).joinToString("") { c ->
                            val line = listOf("lnL", "lnR", "lnT").joinToString("") { "<a:$it w=\"0\"><a:noFill/></a:$it>" } + "<a:lnB w=\"9525\"><a:solidFill><a:srgbClr val=\"D2D2D7\"/></a:solidFill></a:lnB>"
                            "<a:tc><a:txBody><a:bodyPr/><a:lstStyle/>${paragraph(words(row.getOrElse(c) { "" }), letters, bold = r == 0)}</a:txBody><a:tcPr anchor=\"ctr\">$line" +
                                (if (r == 0) "<a:solidFill><a:srgbClr val=\"F5F5F7\"/></a:solidFill>" else "<a:noFill/>") + "</a:tcPr></a:tc>"
                        } + "</a:tr>"
                    } + "</a:tbl></a:graphicData></a:graphic></p:graphicFrame>".also { y += height * table.size + 200000 }
            } else {
                val height = minOf((part.sumOf(::lines) * size * 12700 / 100 * 1.45).toInt() + 200000, 6250000 - y).coerceAtLeast(400000)
                box(id++, "Text", if (part === parts.firstOrNull { it.first().kind != MarkdownKind.Table }) "<p:ph type=\"body\" idx=\"1\"/>" else "", y, height, part.joinToString("") { block ->
                    val item = block.item
                    val space = "<a:spcAft><a:spcPts val=\"900\"/></a:spcAft>"
                    when {
                        block.kind == MarkdownKind.Code || block.kind == MarkdownKind.Math -> paragraph(AnnotatedString(block.text), 1400, code = true)
                        item == null -> paragraph(words(block.text), size, marks = "$space<a:buNone/>")
                        else -> {
                            val deep = (item.groupValues[1].length / 2).coerceIn(0, 3)
                            val number = item.groupValues[2].dropLast(1).toIntOrNull()
                            paragraph(words(item.groupValues[3]), if (deep == 0) size else size - 200, " marL=\"${342900 * (deep + 1)}\" indent=\"-342900\" lvl=\"$deep\"",
                                space + if (number != null) "<a:buFont typeface=\"+mj-lt\"/><a:buAutoNum type=\"arabicPeriod\" startAt=\"${number.coerceIn(1, 32767)}\"/>" else "<a:buFont typeface=\"Arial\"/><a:buChar char=\"•\"/>")
                        }
                    }
                }).also { y += height + 100000 }
            }
        } + "<p:sp><p:nvSpPr><p:cNvPr id=\"${id + 1}\" name=\"Number\"/><p:cNvSpPr txBox=\"1\"/><p:nvPr/></p:nvSpPr><p:spPr><a:xfrm><a:off x=\"10553800\" y=\"6350000\"/><a:ext cx=\"800000\" cy=\"260000\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom><a:noFill/></p:spPr>" +
            "<p:txBody><a:bodyPr wrap=\"square\" lIns=\"0\" tIns=\"0\" rIns=\"0\" bIns=\"0\"/><a:lstStyle/><a:p><a:pPr algn=\"r\"><a:buNone/></a:pPr>${runs(AnnotatedString("${n + 2}"), 1100, "8E8E93")}</a:p></p:txBody></p:sp>")
    }

    fun place(id: Int, type: String, name: String, y: Int, height: Int) = box(id, name, "<p:ph type=\"$type\"${if (type == "body") " idx=\"1\"" else ""}/>", y, height, "<a:p><a:r><a:rPr lang=\"en-US\"/><a:t>$name</a:t></a:r></a:p>")
    val places = GROUP + place(2, "title", "Title", 500000, 900000) + place(3, "body", "Text", 1620000, 4600000)
    fun level(tag: String, size: Int, bold: Boolean) = "<a:$tag algn=\"l\"><a:buNone/><a:defRPr sz=\"$size\"${if (bold) " b=\"1\"" else ""}><a:solidFill><a:schemeClr val=\"tx1\"/></a:solidFill><a:latin typeface=\"+mn-lt\"/><a:ea typeface=\"+mn-ea\"/><a:cs typeface=\"+mn-cs\"/></a:defRPr></a:$tag>"
    return office(listOf(
        Triple("ppt/presentation.xml", "presentationml.presentation.main", "<p:presentation $DRAWING><p:sldMasterIdLst><p:sldMasterId id=\"2147483648\" r:id=\"rId1\"/></p:sldMasterIdLst><p:sldIdLst>" +
            slides.indices.joinToString("") { "<p:sldId id=\"${256 + it}\" r:id=\"rId${it + 3}\"/>" } + "</p:sldIdLst><p:sldSz cx=\"12192000\" cy=\"6858000\"/><p:notesSz cx=\"6858000\" cy=\"9144000\"/></p:presentation>"),
        Triple("ppt/_rels/presentation.xml.rels", "", links("slideMaster" to "slideMasters/slideMaster1.xml", "theme" to "theme/theme1.xml", *slides.indices.map { "slide" to "slides/slide${it + 1}.xml" }.toTypedArray())),
        Triple("ppt/theme/theme1.xml", "theme", THEME),
        Triple("ppt/slideMasters/slideMaster1.xml", "presentationml.slideMaster", "<p:sldMaster $DRAWING><p:cSld><p:bg><p:bgPr><a:solidFill><a:schemeClr val=\"bg1\"/></a:solidFill><a:effectLst/></p:bgPr></p:bg><p:spTree>$places</p:spTree></p:cSld>" +
            "<p:clrMap bg1=\"lt1\" tx1=\"dk1\" bg2=\"lt2\" tx2=\"dk2\" accent1=\"accent1\" accent2=\"accent2\" accent3=\"accent3\" accent4=\"accent4\" accent5=\"accent5\" accent6=\"accent6\" hlink=\"hlink\" folHlink=\"folHlink\"/>" +
            "<p:sldLayoutIdLst><p:sldLayoutId id=\"2147483649\" r:id=\"rId1\"/></p:sldLayoutIdLst><p:txStyles><p:titleStyle>${level("lvl1pPr", 3400, true)}</p:titleStyle><p:bodyStyle>${(1..4).joinToString("") { level("lvl${it}pPr", 2000, false) }}</p:bodyStyle><p:otherStyle>${level("lvl1pPr", 1800, false)}</p:otherStyle></p:txStyles></p:sldMaster>"),
        Triple("ppt/slideMasters/_rels/slideMaster1.xml.rels", "", links("slideLayout" to "../slideLayouts/slideLayout1.xml", "theme" to "../theme/theme1.xml")),
        Triple("ppt/slideLayouts/slideLayout1.xml", "presentationml.slideLayout", "<p:sldLayout $DRAWING type=\"obj\" preserve=\"1\"><p:cSld name=\"Title and text\"><p:spTree>$places</p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sldLayout>"),
        Triple("ppt/slideLayouts/_rels/slideLayout1.xml.rels", "", links("slideMaster" to "../slideMasters/slideMaster1.xml")),
    ) + slides.flatMapIndexed { i, slide -> listOf(Triple("ppt/slides/slide${i + 1}.xml", "presentationml.slide", slide), Triple("ppt/slides/_rels/slide${i + 1}.xml.rels", "", links("slideLayout" to "../slideLayouts/slideLayout1.xml"))) })
}

private const val GROUP = "<p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"0\" cy=\"0\"/><a:chOff x=\"0\" y=\"0\"/><a:chExt cx=\"0\" cy=\"0\"/></a:xfrm></p:grpSpPr>"
private val THEME = listOf("dk1" to "1D1D1F", "lt1" to "FFFFFF", "dk2" to "3A3A3C", "lt2" to "F5F5F7", "accent1" to "1D1D1F", "accent2" to "6E6E73", "accent3" to "8E8E93", "accent4" to "0A84FF", "accent5" to "30B0C7", "accent6" to "FF9F0A", "hlink" to "0066CC", "folHlink" to "6E6E73").let { colors ->
    fun font(tag: String) = "<a:$tag><a:latin typeface=\"Calibri\"/><a:ea typeface=\"\"/><a:cs typeface=\"\"/></a:$tag>"
    val fill = "<a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill>"
    "<a:theme xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" name=\"NiteLM\"><a:themeElements><a:clrScheme name=\"NiteLM\">" + colors.joinToString("") { (name, color) -> "<a:$name><a:srgbClr val=\"$color\"/></a:$name>" } + "</a:clrScheme>" +
        "<a:fontScheme name=\"NiteLM\">${font("majorFont")}${font("minorFont")}</a:fontScheme><a:fmtScheme name=\"NiteLM\"><a:fillStyleLst>${fill.repeat(3)}</a:fillStyleLst><a:lnStyleLst>" + "<a:ln w=\"9525\">$fill</a:ln>".repeat(3) +
        "</a:lnStyleLst><a:effectStyleLst>" + "<a:effectStyle><a:effectLst/></a:effectStyle>".repeat(3) + "</a:effectStyleLst><a:bgFillStyleLst>${fill.repeat(3)}</a:bgFillStyleLst></a:fmtScheme></a:themeElements></a:theme>"
}

// ---------------------------------------------------------------- Tables

/** The answer's tables, each with the heading it stands under, and then any words around them. Without a table, its lines are the rows. */
private fun tables(text: String): List<Pair<String, List<List<String>>>> {
    val blocks = fileBlocks(text)
    var heading = ""
    val found = mutableListOf<Pair<String, List<List<String>>>>()
    val notes = mutableListOf<List<String>>()
    for (block in blocks) when (block.kind) {
        MarkdownKind.Heading -> heading = words(block.text).text
        MarkdownKind.Table -> found += heading to block.rows().map { row -> row.map { words(it).text } }
        MarkdownKind.Rule -> Unit
        else -> block.text.lines().forEach { notes += (listItem.matchEntire(it)?.groupValues?.get(3) ?: it).let { line -> words(line).text.split(": ", limit = 2) } }
    }
    return if (notes.isEmpty()) found else found + ((if (found.isEmpty()) heading else "Notes") to notes)
}

private val currencies = listOf("$", "€", "£", "৳", "₹", "¥")
private val number = Regex("""^([-−(]?)\s*([$€£৳₹¥]?)\s?(-?)((?:\d{1,3}(?:,\d{2,3})+|\d{1,15})(?:\.\d{1,10})?)\s?(%?)\)?$""")
/** Only sums Excel surely understands: with one it does not, it calls the whole file damaged. */
private val formula = Regex("""^=(?:(?:SUM|AVERAGE|MIN|MAX|COUNT)\([A-Z]{1,2}\d{1,5}(?::[A-Z]{1,2}\d{1,5})?\)|[A-Z]{1,2}\d{1,5}(?:[-+*/][A-Z]{1,2}\d{1,5})+)$""")

/** [said] as an Excel cell: a number it can add up, with the look it had, or words. */
private fun cell(at: String, said: String): String {
    val text = said.trim()
    if (formula.matches(text)) return "<c r=\"$at\"><f>${xml(text.drop(1))}</f></c>"
    val m = number.matchEntire(text)
    // "007" is a name, not seven.
    if (m == null || Regex("""^0\d""").containsMatchIn(m.groupValues[4]) || (m.groupValues[1] == "(") != text.endsWith(")")) return "<c r=\"$at\" t=\"inlineStr\"${if ('\n' in text) " s=\"${6 + currencies.size}\"" else ""}><is><t>${text.split('\n').joinToString("\n") { xml(it) }}</t></is></c>"
    val digits = m.groupValues[4]
    val value = digits.replace(",", "").toBigDecimal().let { if (m.groupValues[5].isEmpty()) it else it.movePointLeft(2) }.let { if (m.groupValues[1].isEmpty() && m.groupValues[3].isEmpty()) it else it.negate() }
    val whole = '.' !in digits
    val style = when {
        m.groupValues[2].isNotEmpty() -> 6 + currencies.indexOf(m.groupValues[2])
        m.groupValues[5].isNotEmpty() -> if (whole) 2 else 3
        ',' in digits -> if (whole) 4 else 5
        else -> 0
    }
    return "<c r=\"$at\" s=\"$style\"><v>${value.toPlainString()}</v></c>"
}

private fun column(index: Int): String = (if (index >= 26) column(index / 26 - 1) else "") + ('A' + index % 26)

/** An Excel file: each table a sheet, with its first row kept in view, and numbers that can be added up. */
internal fun spreadsheet(text: String): ByteArray {
    val sheets = tables(text).ifEmpty { listOf("" to listOf(listOf(""))) }
    val names = mutableListOf<String>()
    for ((i, sheet) in sheets.withIndex()) {
        val name = sheet.first.replace(Regex("""[\[\]:*?/\\\p{Cntrl}]"""), " ").trim().trim('\'').take(31).trim().ifEmpty { "Sheet${i + 1}" }
        names += if (names.none { it.equals(name, true) }) name else "${name.take(27)} ${i + 1}"
    }
    val main = "xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\""
    val notes = sheets.size > 1 || text.contains('|')
    return office(listOf(
        Triple("xl/workbook.xml", "spreadsheetml.sheet.main", "<workbook $main xmlns:r=\"$OFFICE\"><sheets>" + names.withIndex().joinToString("") { (i, name) -> "<sheet name=\"${xml(name)}\" sheetId=\"${i + 1}\" r:id=\"rId${i + 1}\"/>" } + "</sheets><calcPr fullCalcOnLoad=\"1\"/></workbook>"),
        Triple("xl/_rels/workbook.xml.rels", "", links(*sheets.indices.map { "worksheet" to "worksheets/sheet${it + 1}.xml" }.toTypedArray(), "styles" to "styles.xml")),
        Triple("xl/styles.xml", "spreadsheetml.styles", "<styleSheet $main><numFmts count=\"${currencies.size}\">" + currencies.withIndex().joinToString("") { (i, c) -> "<numFmt numFmtId=\"${164 + i}\" formatCode=\"&quot;$c&quot;#,##0.00\"/>" } + "</numFmts>" +
            "<fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font><font><b/><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts>" +
            "<fills count=\"3\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill><fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFF0F0F2\"/><bgColor indexed=\"64\"/></patternFill></fill></fills>" +
            "<borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders><cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>" +
            (listOf(0, -1, 9, 10, 3, 4) + currencies.indices.map { 164 + it } + -2).let { formats -> "<cellXfs count=\"${formats.size}\">" + formats.joinToString("") {
                when (it) {
                    -1 -> "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"0\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\"/>"
                    -2 -> "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyAlignment=\"1\"><alignment vertical=\"top\" wrapText=\"1\"/></xf>"
                    else -> "<xf numFmtId=\"$it\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyNumberFormat=\"1\"/>"
                }
            } + "</cellXfs>" } + "<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles></styleSheet>"),
    ) + sheets.mapIndexed { i, (name, rows) ->
        val columns = rows.maxOf { it.size }
        // The words around the tables have no first row that names the others.
        val headed = notes && !(name == "Notes" && i == sheets.lastIndex && i > 0) && rows.size > 1
        Triple("xl/worksheets/sheet${i + 1}.xml", "spreadsheetml.worksheet", "<worksheet $main>" + (if (headed) "<sheetViews><sheetView workbookViewId=\"0\"><pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/></sheetView></sheetViews>" else "") +
            "<cols>" + (0 until columns).joinToString("") { c -> "<col min=\"${c + 1}\" max=\"${c + 1}\" width=\"${(rows.maxOf { row -> row.getOrElse(c) { "" }.lines().maxOf { it.length } } + 3).coerceIn(9, 60)}\" customWidth=\"1\"/>" } + "</cols><sheetData>" +
            rows.withIndex().joinToString("") { (r, row) -> "<row r=\"${r + 1}\">" + row.withIndex().joinToString("") { (c, said) ->
                val at = column(c) + (r + 1)
                if (headed && r == 0) "<c r=\"$at\" t=\"inlineStr\" s=\"1\"><is><t>${xml(said.trim())}</t></is></c>" else cell(at, said)
            } + "</row>" } + "</sheetData></worksheet>")
    })
}

/** The answer's tables as comma-separated values. */
internal fun commaSeparated(text: String): String {
    val all = tables(text)
    val rows = (if (text.contains('|')) all.filterNot { it.first == "Notes" && it !== all.first() } else all).joinToString("\r\n\r\n") { (_, rows) ->
        rows.joinToString("\r\n") { row -> row.joinToString(",") { if (it.any { c -> c == ',' || c == '"' || c == '\n' }) "\"${it.replace("\"", "\"\"")}\"" else it } }
    } + "\r\n"
    // Excel reads other scripts only with this mark in front; plain files are better without it.
    return if (rows.any { it.code > 127 }) "\uFEFF$rows" else rows
}

// ---------------------------------------------------------------- Web page

internal fun webPage(text: String): String {
    val blocks = fileBlocks(text)
    fun inline(text: String, br: Boolean = true) = pieces(words(text)) { words, bold, italic, code ->
        var out = xml(words).let { if (br) words.split('\n').joinToString("<br>") { l -> xml(l) } else it }
        if (code) out = "<code>$out</code>"; if (italic) out = "<em>$out</em>"; if (bold) out = "<strong>$out</strong>"
        out
    }
    val title = blocks.firstOrNull { it.kind == MarkdownKind.Heading }?.let { words(it.text).text } ?: answerTitle(unwrapped(text))
    val body = blocks.withIndex().joinToString("\n") { (i, block) ->
        val item = block.item
        when (block.kind) {
            MarkdownKind.Heading -> "h${(block.level + 1).coerceIn(1, 6)}".let { "<$it>${inline(block.text)}</$it>" }
            MarkdownKind.Code, MarkdownKind.Math -> "<pre>${block.text.lines().joinToString("\n") { xml(it) }}</pre>"
            MarkdownKind.Rule -> "<hr>"
            MarkdownKind.Quote -> "<blockquote>${inline(block.text)}</blockquote>"
            MarkdownKind.Table -> "<table>" + block.rows().withIndex().joinToString("") { (r, row) -> "<tr>" + row.joinToString("") { if (r == 0) "<th>${inline(it)}</th>" else "<td>${inline(it)}</td>" } + "</tr>" } + "</table>"
            MarkdownKind.Paragraph -> if (item == null) "<p>${inline(block.text)}</p>" else {
                fun list(b: MarkdownBlock?) = b?.item?.let { if (it.groupValues[2] == "•") "ul" else "ol" }
                val tag = list(block)
                (if (list(blocks.getOrNull(i - 1)) != tag) "<$tag>" else "") + "<li${if (item.groupValues[1].length > 1) " style=\"margin-left:${item.groupValues[1].length * .7}em\"" else ""}${item.groupValues[2].dropLast(1).toIntOrNull()?.let { " value=\"$it\"" }.orEmpty()}>${inline(item.groupValues[3])}</li>" +
                    (if (list(blocks.getOrNull(i + 1)) != tag) "</$tag>" else "")
            }
        }
    }
    return "<!DOCTYPE html>\n<html dir=\"auto\">\n<head>\n<meta charset=\"utf-8\">\n<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n<title>${xml(title)}</title>\n<style>\n" +
        "body{font:17px/1.6 system-ui,-apple-system,\"Segoe UI\",Roboto,sans-serif;color:#1d1d1f;background:#fff;max-width:720px;margin:0 auto;padding:48px 20px}\nh1{font-size:2.2em;line-height:1.15}h2{margin-top:1.6em}\n" +
        "table{border-collapse:collapse;width:100%}th,td{text-align:start;padding:8px 12px;border-bottom:1px solid #d2d2d7}th{background:#f5f5f7}\npre{background:#f5f5f7;padding:16px;border-radius:12px;overflow:auto}blockquote{margin:0;padding-left:16px;border-left:3px solid #d2d2d7}\n" +
        "@media(prefers-color-scheme:dark){body{color:#f5f5f7;background:#000}th,pre{background:#1c1c1e}th,td{border-color:#38383a}}\n</style>\n</head>\n<body>\n$body\n</body>\n</html>\n"
}

// ---------------------------------------------------------------- PDF

private const val INK = 0xFF1D1D1F.toInt()
private const val GREY = 0xFF6E6E73.toInt()

private fun spanned(text: AnnotatedString): CharSequence = SpannableString(text.text).apply {
    for (range in text.spanStyles) {
        val style = range.item
        fun span(what: Any) = setSpan(what, range.start, range.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (style.fontWeight == FontWeight.Bold) span(StyleSpan(Typeface.BOLD))
        if (style.fontStyle == FontStyle.Italic) span(StyleSpan(Typeface.ITALIC))
        if (style.fontFamily == FontFamily.Monospace) span(TypefaceSpan("monospace"))
        if (style.textDecoration == TextDecoration.Underline) span(UnderlineSpan())
        if (style.baselineShift == BaselineShift.Superscript || style.baselineShift == BaselineShift.Subscript) {
            span(if (style.baselineShift == BaselineShift.Superscript) SuperscriptSpan() else SubscriptSpan()); span(RelativeSizeSpan(.7f))
        }
    }
}

/** Pages of [width] by [height] points, filled from the top; what does not fit goes on to the next. */
private class PdfPaper(val width: Int, val height: Int, val margin: Float) {
    private val document = PdfDocument()
    private var page: PdfDocument.Page? = null
    private var count = 0
    var y = 0f
    val across = width - 2 * margin
    private val bottom = height - margin
    private val canvas: Canvas get() = (page ?: start()).canvas
    private val fresh get() = page == null || y <= margin

    fun paint(size: Float, bold: Boolean = false, color: Int = INK, mono: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        textSize = size; this.color = color; hinting = Paint.HINTING_OFF
        typeface = if (mono) Typeface.MONOSPACE else if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }
    private fun start(dark: Boolean = false): PdfDocument.Page = document.startPage(PdfDocument.PageInfo.Builder(width, height, ++count).create()).also {
        page = it
        y = margin
        if (dark) it.canvas.drawColor(0xFF0B0B0C.toInt())
        else if (count > 1) it.canvas.drawText("$count", width / 2f, height - margin / 2, paint(9f, color = GREY).apply { textAlign = Paint.Align.CENTER })
    }
    fun turn(dark: Boolean = false) { page?.let(document::finishPage); start(dark) }
    fun gap(size: Float) { if (!fresh) y += size }
    /** Starts a new page unless [size] is left on this one. */
    fun keep(size: Float) { if (!fresh && y + size > bottom) turn() }

    fun layout(text: CharSequence, paint: TextPaint, across: Float, loose: Float = 1.3f): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, across.toInt().coerceAtLeast(1)).setLineSpacing(0f, loose).setIncludePad(false).setBreakStrategy(LineBreaker.BREAK_STRATEGY_HIGH_QUALITY).build()

    fun text(text: CharSequence, paint: TextPaint, indent: Float = 0f, mark: String? = null, loose: Float = 1.3f) {
        canvas
        val layout = layout(text, paint, across - indent, loose)
        val right = layout.getParagraphDirection(0) == Layout.DIR_RIGHT_TO_LEFT
        val x = if (right) margin else margin + indent
        var line = 0
        while (line < layout.lineCount) {
            val top = layout.getLineTop(line)
            var end = line
            while (end < layout.lineCount && y + layout.getLineBottom(end) - top <= bottom) end++
            if (end == line) { if (!fresh) { turn(); continue }; end++ }
            if (line == 0 && mark != null) canvas.drawText(mark, if (right) width - margin - indent + paint.textSize * .5f else x - paint.textSize * .5f, y + layout.getLineBaseline(0), paint(paint.textSize).apply { textAlign = if (right) Paint.Align.LEFT else Paint.Align.RIGHT })
            canvas.save()
            canvas.translate(x, y - top)
            canvas.clipRect(-20f, top.toFloat(), layout.width + 20f, layout.getLineBottom(end - 1).toFloat())
            layout.draw(canvas)
            canvas.restore()
            y += layout.getLineBottom(end - 1) - top
            line = end
            if (line < layout.lineCount) turn()
        }
    }

    fun table(rows: List<List<CharSequence>>, size: Float) {
        val columns = rows.maxOf { it.size }
        val wants = (0 until columns).map { c -> rows.maxOf { it.getOrElse(c) { "" }.length }.coerceIn(5, 45).toFloat() }
        val widths = wants.map { across * it / wants.sum() }
        fun cells(row: List<CharSequence>, bold: Boolean) = (0 until columns).map { c -> layout(row.getOrElse(c) { "" }, paint(size, bold), widths[c] - 14, 1.2f) }
        val head = cells(rows[0], true)
        fun draw(row: List<StaticLayout>, first: Boolean) {
            val high = row.maxOf { it.height } + 12f
            if (first) canvas.drawRect(margin, y, margin + across, y + high, Paint().apply { color = 0xFFF5F5F7.toInt() })
            var x = margin
            row.forEachIndexed { c, cell -> canvas.save(); canvas.translate(x + 7, y + 6); cell.draw(canvas); canvas.restore(); x += widths[c] }
            y += high
            canvas.drawLine(margin, y, margin + across, y, Paint().apply { color = 0xFFD2D2D7.toInt(); strokeWidth = .6f })
        }
        val room = height - 2 * margin
        rows.drop(1).map { cells(it, false) }.forEachIndexed { r, row ->
            val high = row.maxOf { it.height } + 12f
            val headed = head.maxOf { it.height } + 12f
            if (r == 0) { keep(headed + minOf(high, room - headed)); draw(head, true) }
            if (high + headed > room) { // taller than a page: as text, so that nothing is cut off
                row.forEachIndexed { c, cell -> text(android.text.TextUtils.concat(rows[0].getOrElse(c) { "" }, ": ", cell.text), paint(size)) }
            } else {
                if (y + high > bottom) { turn(); draw(head, true) }
                draw(row, false)
            }
        }
        if (rows.size == 1) { keep(40f); draw(head, true) }
    }

    fun rule() { keep(20f); canvas.drawLine(margin, y + 6, margin + across, y + 6, Paint().apply { color = 0xFFD2D2D7.toInt(); strokeWidth = .6f }); y += 12 }

    /** [block] in letters of [size]. */
    fun block(block: MarkdownBlock, size: Float, title: Boolean = false) {
        val item = block.item
        when {
            title -> { text(spanned(words(block.text)), paint(size * 2.3f, true), loose = 1.1f); y += size }
            block.kind == MarkdownKind.Heading -> {
                val big = size * when (block.level) { 0, 1 -> 1.5f; 2 -> 1.25f; else -> 1.1f }
                gap(size); keep(big * 3.5f); text(spanned(words(block.text)), paint(big, true), loose = 1.15f); y += size * .5f
            }
            block.kind == MarkdownKind.Table -> { gap(size * .3f); table(block.rows().map { row -> row.map { spanned(words(it)) } }, size * .9f); y += size }
            block.kind == MarkdownKind.Code || block.kind == MarkdownKind.Math -> { text(block.text, paint(size * .85f, mono = true), 12f); y += size * .8f }
            block.kind == MarkdownKind.Rule -> rule()
            block.kind == MarkdownKind.Quote -> { text(spanned(words(block.text)), paint(size, color = GREY), 16f); y += size * .7f }
            item != null -> { text(spanned(words(item.groupValues[3])), paint(size), size * 1.8f + item.groupValues[1].length * size * .8f, item.groupValues[2]); y += size * .4f }
            else -> { text(spanned(words(block.text)), paint(size)); y += size * .75f }
        }
    }

    fun finish(): ByteArray {
        page ?: start()
        page?.let(document::finishPage)
        return try { ByteArrayOutputStream().also(document::writeTo).toByteArray() } finally { document.close() }
    }
}

/** The answer on A4 pages; its words can be searched and copied. */
internal fun pdfDocument(text: String): ByteArray = PdfPaper(595, 842, 60f).run {
    fileBlocks(text).forEachIndexed { i, block -> block(block, 11.5f, title = i == 0 && block.kind == MarkdownKind.Heading) }
    finish()
}

/** What the slides of [presentation] look like, to show them here: phones rarely have an app that can. */
internal fun slidePages(text: String): ByteArray = PdfPaper(960, 540, 60f).run {
    val deck = deck(text)
    turn(dark = true)
    y = 190f
    text(deck.title, paint(if (deck.title.length > 45) 40f else 54f, true, 0xFFFFFFFF.toInt()), loose = 1.05f)
    if (deck.subtitle.isNotEmpty()) { y += 14; text(deck.subtitle, paint(22f, color = 0xFFA1A1A6.toInt())) }
    for (slide in deck.slides) {
        turn()
        text(slide.title, paint(if (slide.title.length > 50) 28f else 34f, true), loose = 1.05f)
        y += 22
        slide.blocks.forEach { block(it, slideSize(slide) / 100f) }
    }
    finish()
}
