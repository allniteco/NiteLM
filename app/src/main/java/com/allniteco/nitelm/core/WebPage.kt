package com.allniteco.nitelm.core

import android.text.Html
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URISyntaxException
import java.net.URLEncoder
import org.json.JSONException
import org.json.JSONObject

private const val MAX_PAGE = 4_000_000

/** An https address in [text], or null when it is not the address of a public website. */
internal fun webAddress(text: String): String? {
    val words = text.trim()
    if (words.any { it.isWhitespace() }) return null
    val full = when {
        words.startsWith("https://", true) -> words
        words.startsWith("http://", true) -> "https://" + words.substring(7)
        ':' in words.substringBefore('/') -> return null
        else -> "https://$words"
    }
    val address = try { URI(full) } catch (_: URISyntaxException) { return null }
    val host = address.host ?: return null
    // A name with a real ending, so never this phone, the home network or a bare number.
    return full.takeIf { address.userInfo == null && address.port == -1 && Regex("""(?i)(?:[a-z0-9-]+\.)+[a-z]{2,24}""").matches(host) &&
        !host.endsWith(".local", true) && !host.endsWith(".internal", true) }
}

private val junk = setOf("script", "style", "nav", "header", "footer", "aside", "noscript", "svg", "form", "iframe", "template", "button", "head")

/**
 * The title of a web page, and its article without menus and scripts. Both are still HTML. One pass and no regular
 * expressions: those took minutes on a page full of tags that never close.
 */
internal fun readableHtml(html: String): Pair<String, String> {
    val lower = String(CharArray(html.length) { val c = html[it]; if (c in 'A'..'Z') c + 32 else c })
    val title = lower.indexOf("<title").takeIf { it >= 0 }?.let { lower.indexOf('>', it) + 1 }?.takeIf { it > 0 }?.let { from ->
        html.substring(from, lower.indexOf("</title", from).takeIf { it >= 0 } ?: from).trim().take(300)
    }.orEmpty()
    val out = StringBuilder()
    val unclosed = mutableSetOf<String>()
    var at = 0
    while (at < html.length) {
        val open = lower.indexOf('<', at).takeIf { it >= 0 } ?: html.length
        out.append(html, at, open)
        if (open == html.length) break
        val comment = lower.startsWith("<!--", open)
        val name = if (comment) "!--" else lower.substring(open + 1, minOf(open + 11, html.length)).takeWhile { it in 'a'..'z' }
        if (!comment && name !in junk) { out.append('<'); at = open + 1; continue }
        val close = if (name in unclosed) -1 else lower.indexOf(if (comment) "-->" else "</$name", open)
        // Never closed here means never closed later either, so it is looked for only once.
        if (close < 0) unclosed += name
        at = (lower.indexOf('>', if (close < 0) open else close) + 1).takeIf { it > 0 } ?: html.length
        out.append(' ')
    }
    val clean = out.toString()
    return title to (listOf("article", "main").firstNotNullOfOrNull { tag -> bodyOf(clean, tag)?.takeIf { it.length > 40 } } ?: bodyOf(clean, "body") ?: clean)
}

/** From the first <tag> to the last </tag>, or to the end when it never closes. */
private fun bodyOf(html: String, tag: String): String? {
    val from = Regex("<$tag\\b[^>]*>", RegexOption.IGNORE_CASE).find(html)?.range?.last?.plus(1) ?: return null
    return html.substring(from, html.lastIndexOf("</$tag", ignoreCase = true).takeIf { it >= from } ?: html.length)
}

/** Reads one page the person named, or the Wikipedia article on a topic they typed. Nothing else is sent. Blocking. */
internal fun readWeb(request: String): Pair<String, String> {
    val address = webAddress(request)
    val (name, text) = if (address != null) {
        val (title, body) = readableHtml(fetch(address))
        fun plain(html: String) = Html.fromHtml(html, Html.FROM_HTML_MODE_COMPACT).toString().replace('\uFFFC', ' ').replace(Regex("[ \\t\\u00A0]+"), " ").replace(Regex("\\n\\s*\\n\\s*"), "\n\n").trim()
        plain(title).ifEmpty { URI(address).host } to plain(body)
    } else article(request)
    if (text.length < 40) throw IOException("No text to read was found there")
    return name.replace(Regex("""[\p{Cntrl}\[\]]"""), " ").trim().take(80) to text
}

private fun article(topic: String): Pair<String, String> {
    val answer = fetch("https://en.wikipedia.org/w/api.php?action=query&format=json&formatversion=2&generator=search&gsrlimit=1&prop=extracts&explaintext=1&redirects=1&gsrsearch=" +
        URLEncoder.encode(topic.trim().take(120), "UTF-8"))
    try {
        val page = JSONObject(answer).optJSONObject("query")?.optJSONArray("pages")?.optJSONObject(0) ?: throw IOException("Wikipedia has no article on that")
        return "Wikipedia: ${page.getString("title")}" to page.optString("extract")
    } catch (_: JSONException) { throw IOException("Wikipedia sent an unexpected answer") }
}

/** All of [input], unless it is larger than any page of text. */
internal fun readAtMost(input: InputStream): ByteArray {
    val bytes = ByteArrayOutputStream()
    val buffer = ByteArray(32 * 1024)
    while (true) {
        val n = input.read(buffer)
        if (n < 0) return bytes.toByteArray()
        bytes.write(buffer, 0, n)
        if (bytes.size() > MAX_PAGE) throw IOException("That page is too large to read")
    }
}

private fun fetch(address: String): String {
    var next = address
    repeat(6) {
        val connection = URI(next).toURL().openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.setRequestProperty("User-Agent", "NiteLM (Android)")
            connection.setRequestProperty("Accept", "text/html,text/plain,application/json;q=0.9")
            val status = connection.responseCode
            if (status in 301..308 && status != 304) {
                next = webAddress(URI(next).resolve(connection.getHeaderField("Location") ?: throw IOException("That page could not be opened")).toString())
                    ?: throw IOException("That page leads somewhere NiteLM won't follow")
                return@repeat
            }
            if (status != 200) throw IOException(if (status == 404) "There is no page at that address" else "That page could not be opened ($status)")
            val type = connection.contentType.orEmpty().lowercase()
            if (type.isNotEmpty() && listOf("text/", "json", "xml").none { it in type }) throw IOException("That address is not a page of text. Download the file and add it instead.")
            return plainText(connection.inputStream.use(::readAtMost))
        } catch (e: IllegalArgumentException) {
            throw IOException("That page could not be opened", e)
        } finally {
            connection.disconnect()
        }
    }
    throw IOException("That page keeps moving to other addresses")
}
