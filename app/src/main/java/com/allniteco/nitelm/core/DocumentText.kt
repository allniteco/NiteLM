package com.allniteco.nitelm.core

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.graphics.pdf.PdfRendererPreV
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.ext.SdkExtensions
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.StringReader
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler

/** Pages, slides and sheets are kept apart by form feeds, so a passage can name its page. */
internal const val PAGE_BREAK = '\u000C'
private const val MAX_FILE = 25 * 1024 * 1024
private const val MAX_XML = 32 * 1024 * 1024
private const val MAX_TEXT = 3_000_000

/** The words in a PDF, Word, PowerPoint, Excel, web or plain-text file, read on this device. A PDF is also kept at [pdf], to look at. */
internal fun documentText(context: Context, uri: Uri, pdf: File): String {
    // Only what the person picked or shared through Android; never a raw path, which could point into NiteLM's own files.
    if (uri.scheme != "content") throw IOException("NiteLM can't open that kind of link")
    val copy = File.createTempFile("document", null, context.cacheDir)
    try {
        val source = context.contentResolver.openInputStream(uri) ?: throw IOException("Could not open the file")
        source.use { input -> copy.outputStream().use { limited(input, MAX_FILE, "Choose a file smaller than 25 MB").copyTo(it) } }
        val head = copy.inputStream().use { input -> ByteArray(5).also { input.read(it) }.decodeToString() }
        val text = when {
            head.startsWith("%PDF") -> pdfText(copy)
            head.startsWith("PK") -> copy.inputStream().use(::officeText)
            else -> plainText(copy.readBytes()).let {
                if (Regex("(?i)<html|<!doctype html").containsMatchIn(it.take(2000)))
                    android.text.Html.fromHtml(it.replace(Regex("(?is)<(script|style)\\b.*?</\\1>"), " "), android.text.Html.FROM_HTML_MODE_COMPACT).toString()
                else it
            }
        }
        if (text.isBlank()) throw IOException("No text was found in this file. Scanned pages can't be read yet.")
        if (head.startsWith("%PDF")) try { copy.copyTo(pdf, overwrite = true) } catch (_: IOException) { pdf.delete() } // its text is enough to answer from
        return text.take(MAX_TEXT)
    } finally {
        copy.delete()
    }
}

private fun limited(input: InputStream, limit: Int, message: String) = object : InputStream() {
    var left = limit
    private fun count(n: Int): Int { if (n > 0) { left -= n; if (left < 0) throw IOException(message) }; return n }
    override fun read() = input.read().also { if (it >= 0) count(1) }
    override fun read(b: ByteArray, off: Int, len: Int) = count(input.read(b, off, len))
}

private fun pdfText(file: File): String = try {
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
        val pages = StringBuilder()
        fun add(index: Int, text: String) { if (index > 0) pages.append(PAGE_BREAK); pages.append(text.trim()) }
        // Android's own PDF reader; older phones got the same one through a system update.
        if (Build.VERSION.SDK_INT >= 35) PdfRenderer(descriptor).use { pdf ->
            for (i in 0 until pdf.pageCount) if (pages.length < MAX_TEXT) pdf.openPage(i).use { page -> add(i, page.textContents.joinToString("\n") { it.text }) }
        } else if (Build.VERSION.SDK_INT >= 31 && SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= 13) PdfRendererPreV(descriptor).use { pdf ->
            for (i in 0 until pdf.pageCount) if (pages.length < MAX_TEXT) pdf.openPage(i).use { page -> add(i, page.textContents.joinToString("\n") { it.text }) }
        } else throw IOException("This version of Android can't read PDF text. Try a Word or text file.")
        pages.toString().takeIf { text -> text.any { !it.isWhitespace() } }.orEmpty()
    }
} catch (_: SecurityException) {
    throw IOException("This PDF is locked with a password")
}

internal fun plainText(bytes: ByteArray): String {
    val charset = when {
        bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() -> Charsets.UTF_16LE
        bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() -> Charsets.UTF_16BE
        else -> Charsets.UTF_8
    }
    if (charset == Charsets.UTF_8 && bytes.any { it == 0.toByte() }) throw IOException("NiteLM can't read this kind of file")
    return try {
        charset.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
    } catch (_: CharacterCodingException) {
        String(bytes, charset("windows-1252")) // older Windows text files
    }
}

private val numbered = Regex("""\d+(?=\.xml$)""")

/** Word, PowerPoint and Excel files are zipped XML. */
internal fun officeText(input: InputStream): String {
    val parts = sortedMapOf<Int, ByteArray>()
    var kind = ""
    var strings: ByteArray? = null
    var left = MAX_XML
    try {
        ZipInputStream(input).use { zip ->
            while (true) {
                val name = (zip.nextEntry ?: break).name
                val found = when {
                    name == "word/document.xml" -> "word"
                    name.startsWith("ppt/slides/slide") && name.endsWith(".xml") -> "slides"
                    name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml") -> "sheets"
                    name == "xl/sharedStrings.xml" -> "strings"
                    else -> continue
                }
                val bytes = ByteArrayOutputStream().also { limited(zip, left, "This file is too large to read").copyTo(it) }.toByteArray()
                left -= bytes.size
                if (found == "strings") strings = bytes
                else { kind = found; parts[numbered.find(name)?.value?.toIntOrNull() ?: 0] = bytes }
            }
        }
        if (parts.isEmpty()) throw IOException("NiteLM can't read this kind of file")
        val shared = strings?.let { bytes -> mutableListOf<String>().also { list -> parse(bytes, Words(mark = "si", onMark = list::add)) } }.orEmpty()
        return parts.values.joinToString(PAGE_BREAK.toString()) { bytes ->
            if (kind == "sheets") Cells(shared).also { parse(bytes, it) }.out.toString().trim()
            else StringBuilder().also { out -> parse(bytes, Words(mark = "p") { out.append(it).append('\n') }) }.toString().trim()
        }
    } catch (_: SAXException) {
        throw IOException("This file is damaged")
    } catch (_: ZipException) {
        throw IOException("This file is damaged")
    }
}

private fun parse(bytes: ByteArray, handler: DefaultHandler) =
    SAXParserFactory.newInstance().newSAXParser().parse(ByteArrayInputStream(bytes), handler)

private fun local(name: String) = name.substringAfter(':')

/** Collects the text runs (`t`) inside each [mark] element. */
private class Words(private val mark: String, private val onMark: (String) -> Unit) : DefaultHandler() {
    private val text = StringBuilder()
    private var inRun = false
    override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes?) {
        when (local(qName)) { "t" -> inRun = true; "tab" -> text.append('\t'); "br" -> text.append('\n') }
    }
    override fun characters(ch: CharArray, start: Int, length: Int) { if (inRun) text.append(ch, start, length) }
    override fun endElement(uri: String?, localName: String?, qName: String) {
        when (local(qName)) { "t" -> inRun = false; mark -> { onMark(text.toString()); text.clear() } }
    }
    // A document never pulls in another file.
    override fun resolveEntity(publicId: String?, systemId: String?) = InputSource(StringReader(""))
}

/** One line per row, cells apart by bars. */
private class Cells(private val shared: List<String>) : DefaultHandler() {
    val out = StringBuilder()
    private val row = mutableListOf<String>()
    private val value = StringBuilder()
    private var type: String? = null
    private var inValue = false
    override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes?) {
        when (local(qName)) { "c" -> type = attributes?.getValue("t"); "v", "t" -> { inValue = true; value.clear() } }
    }
    override fun characters(ch: CharArray, start: Int, length: Int) { if (inValue) value.append(ch, start, length) }
    override fun endElement(uri: String?, localName: String?, qName: String) {
        when (local(qName)) {
            "v", "t" -> { inValue = false; row += if (type == "s") shared.getOrElse(value.toString().toIntOrNull() ?: -1) { "" } else value.toString() }
            "row" -> { if (row.any { it.isNotBlank() }) out.append(row.joinToString(" | ")).append('\n'); row.clear() }
        }
    }
    override fun resolveEntity(publicId: String?, systemId: String?) = InputSource(StringReader(""))
}
