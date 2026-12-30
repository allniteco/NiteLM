package com.allniteco.nitelm.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allniteco.nitelm.core.PhoneAction
import com.allniteco.nitelm.core.Tool
import com.allniteco.nitelm.core.phoneAction
import com.allniteco.nitelm.core.whenText
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A short name for a file or an email, from the answer's first words. */
internal fun answerTitle(text: String): String {
    val line = markdownBlocks(text).firstOrNull { it.text.isNotBlank() }?.let { inlineMarkup(it.text.lineSequence().first { l -> l.isNotBlank() }).text.text }.orEmpty()
    return line.replace(Regex("""[\\/:*?"<>|\p{Cntrl}•]+"""), " ").replace(Regex("\\s+"), " ").trim()
        .let { if (it.length <= 50) it else it.take(51).substringBeforeLast(' ').take(50) }.trim().ifEmpty { "NiteLM answer" }
}

/** One item of a list, as [markdownBlocks] gives it: how deep it is, its bullet or number, its words. */
private val listItem = Regex("""^(\s*)(•|\d+[.)])\s+(.*)$""", RegexOption.DOT_MATCHES_ALL)

/** The answer as an email or a text message shows it: no marks, bullets kept. */
internal fun plainAnswer(text: String): String {
    var item = false
    return markdownBlocks(text).fold(StringBuilder()) { out, block ->
        val list = listItem.matchEntire(block.text)?.takeIf { block.kind == MarkdownKind.Paragraph }
        val plain = when (block.kind) {
            MarkdownKind.Table -> block.text.lines().filterIndexed { i, _ -> i != 1 }.joinToString("\n") { row -> tableCells(row).joinToString(" | ") { inlineMarkup(it).text.text } }
            MarkdownKind.Code, MarkdownKind.Math -> block.text
            MarkdownKind.Rule -> ""
            else -> list?.run { groupValues[1] + groupValues[2] + " " + inlineMarkup(groupValues[3]).text.text } ?: inlineMarkup(block.text).text.text
        }
        if (plain.isNotEmpty()) {
            if (out.isNotEmpty()) out.append(if (item && list != null) "\n" else "\n\n")
            out.append(plain)
        }
        item = list != null
        out
    }.toString().trim()
}

private fun xml(text: String) = text.filter { it == '\t' || it >= ' ' && it != '\uFFFE' && it != '\uFFFF' }
    .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

/** [text] as Word runs, bold, italic and code kept. */
private fun runs(text: AnnotatedString, size: Int = 0, bold: Boolean = false): String {
    val edges = (listOf(0, text.length) + text.spanStyles.flatMap { listOf(it.start, it.end) }).distinct().sorted()
    return edges.zipWithNext().joinToString("") { (from, to) ->
        val styles = text.spanStyles.filter { it.start <= from && it.end >= to }.map { it.item }
        val format = buildString {
            if (styles.any { it.fontFamily == FontFamily.Monospace }) append("<w:rFonts w:ascii=\"Courier New\" w:hAnsi=\"Courier New\"/>")
            if (bold || styles.any { it.fontWeight == FontWeight.Bold }) append("<w:b/>")
            if (styles.any { it.fontStyle == FontStyle.Italic }) append("<w:i/>")
            if (size > 0) append("<w:sz w:val=\"$size\"/>")
        }
        "<w:r><w:rPr>$format</w:rPr>" + text.text.substring(from, to).split('\n').joinToString("<w:br/>") { "<w:t xml:space=\"preserve\">${xml(it)}</w:t>" } + "</w:r>"
    }
}

/** The answer as a .docx, which is a few XML files in a zip: headings, lists, tables and code keep their form. */
internal fun wordDocument(text: String): ByteArray {
    fun paragraph(content: String, format: String = "<w:spacing w:after=\"120\"/>") = "<w:p><w:pPr>$format</w:pPr>$content</w:p>"
    val body = markdownBlocks(text).joinToString("") { block ->
        when (block.kind) {
            MarkdownKind.Heading -> paragraph(runs(inlineMarkup(block.text).text, 32, true), "<w:keepNext/><w:spacing w:before=\"240\" w:after=\"120\"/>")
            MarkdownKind.Code, MarkdownKind.Math -> paragraph("<w:r><w:rPr><w:rFonts w:ascii=\"Courier New\" w:hAnsi=\"Courier New\"/><w:sz w:val=\"20\"/></w:rPr>" +
                block.text.lines().joinToString("<w:br/>") { "<w:t xml:space=\"preserve\">${xml(it)}</w:t>" } + "</w:r>", "<w:spacing w:after=\"120\"/><w:ind w:left=\"360\"/>")
            MarkdownKind.Rule -> paragraph("")
            MarkdownKind.Table -> {
                val rows = block.text.lines().filterIndexed { i, _ -> i != 1 }.map(::tableCells)
                val border = listOf("top", "left", "bottom", "right", "insideH", "insideV").joinToString("") { "<w:$it w:val=\"single\" w:sz=\"4\" w:color=\"BFBFBF\"/>" }
                "<w:tbl><w:tblPr><w:tblW w:w=\"0\" w:type=\"auto\"/><w:tblBorders>$border</w:tblBorders></w:tblPr><w:tblGrid>" +
                    "<w:gridCol/>".repeat(rows.maxOf { it.size }) + "</w:tblGrid>" + rows.withIndex().joinToString("") { (i, row) ->
                    "<w:tr>" + row.joinToString("") { "<w:tc><w:p>${runs(inlineMarkup(it).text, bold = i == 0)}</w:p></w:tc>" } + "</w:tr>"
                } + "</w:tbl>" + paragraph("")
            }
            MarkdownKind.Paragraph, MarkdownKind.Quote -> {
                val item = listItem.matchEntire(block.text)
                if (item == null) paragraph(runs(inlineMarkup(block.text).text), if (block.kind == MarkdownKind.Quote) "<w:spacing w:after=\"120\"/><w:ind w:left=\"360\"/>" else "<w:spacing w:after=\"120\"/>")
                else paragraph(runs(AnnotatedString(item.groupValues[2] + "  ") + inlineMarkup(item.groupValues[3]).text),
                    "<w:spacing w:after=\"60\"/><w:ind w:left=\"${360 + item.groupValues[1].length * 180}\" w:hanging=\"300\"/>")
            }
        }
    }
    val head = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
    val office = "application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zip ->
        fun part(name: String, content: String) { zip.putNextEntry(ZipEntry(name)); zip.write((head + content).toByteArray()); zip.closeEntry() }
        part("[Content_Types].xml", "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
            "<Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/word/document.xml\" ContentType=\"$office\"/></Types>")
        part("_rels/.rels", "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" " +
            "Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/></Relationships>")
        part("word/document.xml", "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>$body<w:sectPr/></w:body></w:document>")
    }
    return out.toByteArray()
}

private fun Context.launch(intent: Intent, missing: String, notice: (String) -> Unit) {
    try { startActivity(intent) } catch (_: ActivityNotFoundException) { notice(missing) } catch (_: SecurityException) { notice(missing) }
}

/** Takes an answer out of the chat: into a file, or into the person's own email, messages or calendar app to finish there. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UseAnswerSheet(text: String, off: Set<Tool>, notice: (String) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun write(uri: Uri?, bytes: () -> ByteArray) {
        if (uri == null) return
        scope.launch {
            try {
                withContext(Dispatchers.IO) { (context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException()).use { it.write(bytes()) } }
                notice("Saved")
            } catch (_: IOException) { notice("Could not save the file. Choose another place and try again.") } catch (_: SecurityException) { notice("Could not save the file there.") }
            onClose()
        }
    }
    val word = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.wordprocessingml.document")) { write(it) { wordDocument(text) } }
    val markdown = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { write(it) { text.toByteArray() } }
    val plain = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { write(it) { plainAnswer(text).toByteArray() } }
    val title = remember(text) { answerTitle(text) }
    fun open(intent: Intent, missing: String) { onClose(); context.launch(intent, missing, notice) }
    NiteSheet(onClose) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Heading("Use this answer")
            Panel(tiles = true) {
                RowItem("Word document", "Headings, lists and tables included", NiteIcons.Description) { word.launch("$title.docx") }
                HorizontalDivider()
                RowItem("Markdown file", icon = NiteIcons.Description) { markdown.launch("$title.md") }
                HorizontalDivider()
                RowItem("Plain text file", icon = NiteIcons.Description) { plain.launch("$title.txt") }
            }
            if (Tool.Drafts !in off || Tool.Calendar !in off) Panel(tiles = true) {
                if (Tool.Drafts !in off) {
                RowItem("Draft an email", "Opens your email app. You choose who gets it.", NiteIcons.Send) {
                    open(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).putExtra(Intent.EXTRA_SUBJECT, title).putExtra(Intent.EXTRA_TEXT, plainAnswer(text).take(60_000)), "No email app was found")
                }
                HorizontalDivider()
                RowItem("Draft a text message", "Opens your messages app", NiteIcons.ChatBubbleOutline) {
                    open(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")).putExtra("sms_body", plainAnswer(text).take(10_000)), "No messages app was found")
                }
                }
                if (Tool.Drafts !in off && Tool.Calendar !in off) HorizontalDivider()
                if (Tool.Calendar !in off) RowItem("Add to calendar", "Opens a new event with this as its notes", NiteIcons.Checklist) {
                    open(Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).putExtra(CalendarContract.Events.TITLE, title)
                        .putExtra(CalendarContract.Events.DESCRIPTION, plainAnswer(text).take(8_000)), "No calendar app was found")
                }
            }
        }
    }
}

/** The alarm, timer or event [prompt] asked for at [asked], ready to be set with one tap. Gone once its time has passed. */
@Composable
internal fun PhoneActionCard(prompt: String, asked: Long, off: Set<Tool>, notice: (String) -> Unit) {
    val context = LocalContext.current
    val action = remember(prompt, asked) { phoneAction(prompt, LocalDateTime.ofInstant(Instant.ofEpochMilli(asked), ZoneId.systemDefault())) } ?: return
    if (action.tool in off) return
    val now = remember(prompt) { LocalDateTime.now() }
    var done by rememberSaveable(prompt, asked) { mutableStateOf(false) }
    val at = when (action) { is PhoneAction.Alarm -> action.at; is PhoneAction.Event -> action.at; is PhoneAction.Timer -> null }
    if (at != null && at < now) return
    val (kind, button) = when (action) { is PhoneAction.Timer -> "Timer" to "Start"; is PhoneAction.Alarm -> "Alarm" to "Set"; is PhoneAction.Event -> "Event" to "Add" }
    fun set() {
        val intent = when (action) {
            is PhoneAction.Timer -> Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, action.seconds)
            is PhoneAction.Alarm -> Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, action.at.hour).putExtra(AlarmClock.EXTRA_MINUTES, action.at.minute)
            is PhoneAction.Event -> {
                val start = action.at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).putExtra(CalendarContract.Events.TITLE, action.title)
                    .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, start + 3_600_000)
            }
        }
        if (action !is PhoneAction.Event && action.title.isNotEmpty()) intent.putExtra(AlarmClock.EXTRA_MESSAGE, action.title)
        done = true
        context.launch(intent, if (action is PhoneAction.Event) "No calendar app was found" else "No clock app was found") { done = false; notice(it) }
    }
    Panel(Modifier.padding(top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(horizontal = 6.dp)) {
            Icon(if (action is PhoneAction.Event) NiteIcons.Checklist else NiteIcons.History, null, Modifier.size(24.dp))
            Column(Modifier.weight(1f)) {
                Text(action.title.ifEmpty { kind }, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                Text((if (action.title.isEmpty() || action.title == kind) "" else "$kind · ") + action.whenText(now).replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(::set) { Text(if (done) "Open again" else button) }
        }
    }
}
