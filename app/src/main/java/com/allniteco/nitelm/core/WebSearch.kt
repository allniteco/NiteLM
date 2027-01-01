package com.allniteco.nitelm.core

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.UnknownHostException
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONException
import org.json.JSONObject

// ---------------------------------------------------------------- When to search, and for what

private const val QUESTION = 300
private val day = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH)

private const val ASK = """(?:(?:please|can you|could you|would you|will you|help me|i want you to|i need you to)[,\s]+)*"""
private val asked = Regex("""(?is)^\s*$ASK(?:(?:search|look|browse|check)\s+(?:on\s+|in\s+)?(?:the\s+|up\s+)?(?:web|internet|online|google)(?:\s+(?:for|about|and find))?|search\s+(?:for|up)|look\s+up|google)\s+(.+?)(?:\s+(?:on the (?:web|internet)|online))?[\s.]*$""")
private val fresh = Regex("""(?i)\b(?:latest|newest|news|current(?:ly)?|today'?s?|tonight|yesterday|this (?:week|month|year)|price|weather|20[23]\d)\b""")
private val smallTalk = Regex("""(?i)^(?:hi+|hey+|hello+|yo|salam|assalamu ?alaikum|thanks?(?: you)?(?: (?:so|very) much| a lot)?|ok(?:ay)?|yes|no|yep|nope|sure|cool|great|nice|wow|good (?:morning|afternoon|evening|night)|(?:good)?bye|how are you(?: doing)?(?: today)?|what'?s up|sup)(?:[\s,]+(?:nitelm|there|friend))?[\s!.?]*$""")
/** Work on words the person gives or wants made up: the web has nothing to add. */
private val writing = Regex("""(?is)^\s*$ASK(?:write|rewrite|re-?phrase|paraphrase|draft|compose|translate|proofread|summari[sz]e|shorten|expand|continue|correct|fix|improve|edit|debug|refactor|roleplay|act as|pretend|imagine|brainstorm|tell (?:me )?(?:a|another) (?:joke|story|riddle)|make (?:it|this|that)|turn (?:it|this|that))\b.*""")
private val refersBack = Regex("""(?i)\b(?:he|she|him|his|her|hers|they|them|their|theirs|it|its|that|those|this one|these|there)\b""")
private val notBack = Regex("""(?i)\b(?:is it (?:in|now|today)|time is it|day is it|is there|are there|was there|were there|will there|it (?:is|was) true)\b""")
private val leadsOn = Regex("""(?i)^\s*(?:and|but|what about|how about|or|then|also|why|when|where|who else|what else|which one)\b""")
/** About a file the person added, which only this phone has. */
private val ownFile = Regex("""(?i)\b(?:this|these|my|attached|added)\s+(?:file|document|pdf|spreadsheet|presentation|slide|doc|cv|resume)s?\b""")
private val privateWords = Regex("""\S+@\S+\.\S+|\+?\d(?:[\s().-]?\d){7,}""")

private fun followsOn(text: String) = !notBack.containsMatchIn(text) &&
    (refersBack.containsMatchIn(text) || leadsOn.containsMatchIn(text) && text.trim().split(Regex("\\s+")).size <= 4)

/**
 * What to search the web for so [prompt] can be answered, or null when the web has nothing to add: a greeting, a sum, a
 * question about NiteLM, a text to write or change. Rules and not the model, because small models rarely ask for a search
 * when they need one. [earlier] are the person's own messages before it; one of them is added when [prompt] only makes
 * sense after it ("How old is he?"). [withFiles]: files were added to the chat, so only an outright request goes to the web. [outright]: the person asked for this search. Nothing else ever leaves the phone, and never an email address or a long number.
 */
internal fun webQuestion(prompt: String, earlier: List<String>, withFiles: Boolean = false, outright: Boolean = false): String? {
    val text = prompt.trim()
    if (text.isEmpty()) return null
    val plain = asked.matchEntire(text)?.groupValues?.get(1)
    fun inContext() = if (!followsOn(text)) text
        else earlier.lastOrNull { !followsOn(it) && webQuestion(it, emptyList()) != null }?.let { "${it.trim().take(QUESTION / 2)} $text" } ?: text
    val question = when {
        plain != null -> plain
        outright -> inContext()
        withFiles -> return null
        text.length > 600 || smallTalk.matches(text) || writing.matches(text) && !fresh.containsMatchIn(text) -> return null
        identityAnswer(text, null) != null || phoneAnswer(text) != null || fileAnswer(text) != null || identityFacts(text, null) != null || memoryIn(text) != null -> return null
        toolNotes(text).any { it.startsWith("Calculator") } || ownFile.containsMatchIn(text) -> return null
        else -> inContext()
    }
    return toSend(question)
}

/** [question] without email addresses and long numbers; null when nothing is left. */
private fun toSend(question: String) = question.replace(privateWords, " ").replace(Regex("\\s+"), " ").trim().take(QUESTION).trim().ifEmpty { null }

/** Asks the model for other ways to look [question] up. Without an example: the 0.8B copies it. */
internal fun askForSearches(question: String) = "Question: $question\n\nWhat are two different things to look up to answer this question? " +
    "Write each as three to six search words, one on each line, and nothing else."

/** The searches in what the model [wrote], and [question] itself first. A search that shares no word with the question has wandered off,
 *  and one for a single website is for one the model made up. There are always two: small models often only repeat the question. */
internal fun searchesIn(wrote: String, question: String): List<String> {
    val about = terms(question).toSet()
    val more = wrote.lines().map { it.trim().replace(Regex("""^(?:[-*•]|\d+[.)]|(?i:search \d+:))\s*"""), "").trim(' ', '"', '“', '”', '*', '`') }
        .filter { it.length in 6..150 && "site:" !in it && ContentSafety.allows(it) && terms(it).any { t -> t in about } }.mapNotNull(::toSend)
    return (listOf(question) + more + "${question.trimEnd('?', '.', '!', ' ')} explained in detail").distinctBy { terms(it).toSet() }.take(3)
}

/** Whether [prompt] is about something newer than any model knows. */
internal fun asksForNews(prompt: String) = fresh.containsMatchIn(prompt) && webQuestion(prompt, emptyList()) != null

private val news = Regex("""(?i)\b(?:news|headlines|(?:happened|happening|going on)\b.*\btoday)\b""")
private val notNews = Regex("""(?i)\b(?:(?:19|20)\d\d|who (?:owns|founded|runs)|fox news|news(?:paper|letter)s?)\b""")

/** News is asked for with the date: without it the search service answers "What happened today?" with stories weeks old. */
internal fun dated(question: String, today: LocalDate = LocalDate.now()) =
    if (news.containsMatchIn(question) && !notNews.containsMatchIn(question)) "$question ${today.format(day)}" else question

private val link = Regex("""(?i)\b(?:https?://|www\.)[^\s<>"]+""")

/** The first web page [text] names, for NiteLM to open. */
internal fun linkIn(text: String): String? = link.findAll(text).firstNotNullOfOrNull { webAddress(it.value.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '\'', '"')) }

// ---------------------------------------------------------------- What was found

/** A page the web search found, with the excerpt of it that fits the question. */
internal data class WebPage(val title: String, val url: String, val date: LocalDate?, val text: String) {
    private val host = URI(url).host.removePrefix("www.")
    /** How the page is named to the model. */
    val label = listOfNotNull(title, host.takeIf { it != title }, date?.format(day)).joinToString(", ")
    /** How the page is kept with the answer: a Markdown link, so it also reads well in an exported chat. */
    val source = "[$title](${url.replace("(", "%28").replace(")", "%29")})"

    companion object {
        /** The usable pages in the search service's [answer]. */
        fun parse(answer: String): List<WebPage> {
            val results = JSONObject(answer).optJSONArray("results") ?: return emptyList()
            return (0 until results.length()).mapNotNull(results::optJSONObject).mapNotNull { r ->
                val url = webAddress(r.optString("url")) ?: return@mapNotNull null
                val text = plainExcerpt(r.optString("snippet")).takeIf { it.length >= 20 } ?: return@mapNotNull null
                val date = try { OffsetDateTime.parse(r.optString("published_at")).toLocalDate() } catch (_: DateTimeParseException) { null }
                WebPage(named(r.optString("title"), url), url, date, text)
            }.distinctBy { it.text.take(200) }
        }

        fun named(title: String, url: String) = title.replace(Regex("""[\p{Cntrl}\[\]]"""), " ").replace(Regex("\\s+"), " ").trim().take(100).trim()
            .ifEmpty { URI(url).host.removePrefix("www.") }
    }
}

private val kept = Regex("""\[([^\[\]]+)]\((https://[^\s()]+)\)""")

/** The title and address of a [source] that is a web page; null for a file. */
internal fun webLink(source: String): Pair<String, String>? = kept.matchEntire(source)?.destructured?.let { (title, url) -> webAddress(url)?.let { title to it } }

/** An excerpt in plain words: no pictures, link addresses, tags, emphasis or table rules. */
internal fun plainExcerpt(markdown: String): String = markdown.take(8_000)
    .replace(Regex("""!\[[^\]]*]\([^)]*\)"""), " ").replace(Regex("""\[([^\]]*)]\([^)]*\)"""), "$1")
    .replace(Regex("""<[^<>]{1,200}>"""), " ").replace(Regex("""\*\*|__|`"""), "")
    .lines().map { line -> line.trim().trimStart('#').replace(Regex("""[ \t\u00A0]+"""), " ").trim().trim('|').trim() }
    .filter { line -> line.any { it.isLetterOrDigit() } }.joinToString("\n")

private val foreign = Regex("""(?i)\b(?:de|la|el|les|des|und|der|die|que|por|una|della|para|het|van)\b""")
private val english = Regex("""(?i)\b(?:the|is|are|what|who|how|when|where|which|of|in|and|for|to|today|news|latest)\b""")

/** Mostly in letters an English reader cannot read. */
private fun otherScript(text: String) = text.count { it.isLetter() && it.code >= 0x250 } * 2 > text.count { it.isLetter() }

/** What the web said about [question]. [linked]: it is the one page the person linked, not a search. [deep]: several searches, with [opened] pages read in full. */
internal data class WebAnswer(val question: String, val pages: List<WebPage>, val linked: Boolean = false, val deep: Boolean = false, val opened: Int = 0) {
    /**
     * The words to give the model, in at most [room] tokens: the opening of each page, best page first, then more of each.
     * In a small room (Fast mode) the best three share it, cut short. Measured with a 0.8B model on 24 questions about this
     * year: 3 right without them, 24 with three pages in 350 or 700 tokens, 22 in 210.
     */
    fun choose(room: Int): List<Pair<WebPage, String>> {
        val safe = pages.map { page -> page to passages(page.label, page.text).filter { ContentSafety.allows(page.title) && ContentSafety.allows(it.text) } }
            .filter { it.second.isNotEmpty() }
        val readable = if (!english.containsMatchIn(question)) safe else safe.filter { (_, parts) ->
            val text = parts.joinToString(" ") { it.text }
            !otherScript(text) && (foreign.findAll(text).count() < 4 || Regex("(?i)\\bthe\\b").findAll(text).count() > 2)
        }.ifEmpty { safe }
        val most = minOf(room, if (deep) MAX_DEEP else if (linked) MAX_PAGE else MAX_READING)
        if (deep) {
            var left = most
            val taken = mutableMapOf<WebPage, MutableList<Passage>>()
            val owner = readable.flatMap { (page, parts) -> parts.map { it to page } }.toMap()
            // The best of everything read, but never one page alone: others may see it differently.
            for (part in search(question, owner.keys.toList(), Int.MAX_VALUE)) {
                val page = owner.getValue(part)
                val mine = taken[page].orEmpty()
                val cost = tokens(part.text) + if (mine.isEmpty()) tokens(page.label) + 4 else 1
                if (mine.size < 3 && cost <= left) { left -= cost; taken.getOrPut(page) { mutableListOf() } += part }
            }
            return readable.mapNotNull { (page, parts) -> taken[page]?.let { mine -> page to parts.filter { it in mine }.joinToString("\n") { it.text } } }
        }
        if (linked) {
            var left = most
            return readable.flatMap { (page, parts) -> relevant(question, parts, parts.toSet(), most).map { page to it.text } }
                .takeWhile { (page, text) -> left -= tokens(text) + tokens(page.label) + 4; left >= 0 }
        }
        val wanted = (0 until 2).flatMap { nth -> readable.mapNotNull { (page, parts) -> parts.getOrNull(nth)?.let { page to it.text } } }
        val sharing = minOf(3, readable.size)
        var left = most
        val best = wanted.take(sharing).mapIndexedNotNull { i, (page, text) ->
            val label = tokens(page.label) + 4
            answering(page, text, left / (sharing - i) - label)?.let { left -= tokens(it) + label; page to it }
        }
        return best + wanted.drop(sharing).takeWhile { (page, text) -> left -= tokens(text) + tokens(page.label) + 4; left >= 0 }
    }

    /** What the pages say of [side], and not only of [other], in at most [room] tokens: best first, never from one page alone. */
    fun about(side: String, other: String, topic: String, room: Int): List<Pair<WebPage, String>> {
        val parts = pages.filter { ContentSafety.allows(it.title) && !otherScript(it.text) }.flatMap { page ->
            val named = speaksOf(page.title, side, other) && !speaksOf(page.title, other, side)
            passages(page.label, page.text).filter { ContentSafety.allows(it.text) && (named && !speaksOf(it.text, other, side) || speaksOf(it.text, side, other)) }.map { it to page }
        }.toMap()
        var left = room
        val taken = mutableListOf<Pair<WebPage, String>>()
        for (part in search("$side $topic", parts.keys.toList(), Int.MAX_VALUE).sortedBy { speaksOf(it.text, other, side) }) {
            val page = parts.getValue(part)
            val cost = tokens(part.text) + tokens(page.label) + 4
            if (taken.count { it.first == page } < 2 && cost <= left) { left -= cost; taken += page to part.text }
        }
        return taken
    }

    /** [opening] when it fits in [room]; else its start, or the part of the page that says more of what was asked. */
    private fun answering(page: WebPage, opening: String, room: Int): String? {
        val start = shorten(opening, room) ?: return null
        if (start == opening && start.length >= page.text.trim().length) return start
        val asked = terms(question).toSet()
        fun said(text: String) = terms(text).toSet().count { it in asked }
        val best = passages(page.label, page.text, room * 3).map { it.text }.filter { tokens(it) <= room && ContentSafety.allows(it) }.maxByOrNull(::said)
        return if (best != null && said(best) > said(start)) best else start
    }

    fun heading(today: LocalDate = LocalDate.now()): String {
        val date = today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH))
        return if (linked) "The web page in the request, opened just now, on $date. Answer from it. If the answer is not in it, say so."
        else if (deep) "Parts of web pages found by several searches made just now, on $date. They are newer than what you know. " +
            "Answer every part of the question in at most 200 words, in short paragraphs or bullets, using only what the pages say, with names, numbers and full dates copied exactly. Where pages disagree, say so. A figure belongs only to the thing its page gives it for. If something asked is not in them, say so."
        else "Results of a web search made just now, on $date. They are newer than what you know. " +
            "Answer in one or two full sentences, using only what the results say, with names, numbers and full dates copied exactly. If the answer is not in them, say so."
    }

    private companion object {
        /** A phone reads about this much in the time a person will wait. */
        const val MAX_READING = 800
        /** One page the person asked about is worth a longer wait. */
        const val MAX_PAGE = 1_400
        /** The person chose to wait for it. With 1,600 a comparison had figures for one side only, and the model gave them to both. */
        const val MAX_DEEP = 2_400
    }
}

/** The pages of [read] that say what [answer] says, best first as read; all of them when words cannot tell (another language). */
internal fun drawnOn(answer: String, read: List<Pair<WebPage, String>>): List<WebPage> {
    val said = terms(answer).toSet()
    val shared = read.groupBy({ it.first }, { it.second }).mapValues { (page, texts) -> terms(page.title + " " + texts.joinToString(" ")).toSet().count { it in said } }
    val most = shared.values.maxOrNull() ?: 0
    return shared.filterValues { it * 3 >= most }.keys.toList()
}

// ---------------------------------------------------------------- Asking

private const val SERVICE = "https://api.keenable.ai/v1/search/public"

/** Looks [question] up on the web. Sends only those words. Blocking. */
internal fun searchWeb(question: String): WebAnswer {
    val pages = try { search(question) } catch (e: UnknownHostException) { throw e } catch (_: IOException) { emptyList() } catch (_: JSONException) { emptyList() }
    // The search service is busy, over its limit or found nothing: Wikipedia still answers a good part of what people ask.
    return WebAnswer(question, bestFirst(question, pages).ifEmpty { listOf(wikipedia(question)) })
}

/**
 * The pages in the order to read them: the service's first, then those that both it and the words of the question put
 * high. On 25 questions with two parts this held one more answer than the service's own six, on 76 simple ones as many.
 * What changes by the day keeps the service's order: the words alone also fit last week's price.
 */
internal fun bestFirst(question: String, pages: List<WebPage>): List<WebPage> {
    if (pages.size < 4 || fresh.containsMatchIn(question)) return pages
    val byWords = search(question, pages.flatMap { page -> passages(page.url, page.text).map { it.copy(text = page.title + "\n" + it.text) } }, Int.MAX_VALUE).map { it.document }.distinct()
    return pages.take(1) + pages.drop(1).sortedByDescending { page -> 1.0 / (11 + pages.indexOf(page)) + (byWords.indexOf(page.url).takeIf { it >= 0 }?.let { 1.0 / (11 + it) } ?: 0.0) }
}

/** Pages found by several searches, those found high up and by more of them first. */
internal fun merged(found: List<List<WebPage>>): List<WebPage> = found.flatten().distinctBy { it.url }
    .sortedByDescending { page -> found.sumOf { pages -> pages.indexOfFirst { it.url == page.url }.takeIf { it >= 0 }?.let { 1.0 / (11 + it) } ?: 0.0 } }

/**
 * Makes all [searches], the first being the question, and opens the best pages in full. [scope] outlives this call: a
 * page that is slow to open is left behind, not waited for.
 */
internal suspend fun searchDeep(searches: List<String>, scope: CoroutineScope): WebAnswer {
    val question = searches.first()
    val found = searches.map { scope.async(Dispatchers.IO) { runCatching { search(it) } } }.awaitAll()
    if (found.all { it.exceptionOrNull() is UnknownHostException }) throw found.first().exceptionOrNull()!!
    val pages = merged(found.map { it.getOrDefault(emptyList()) })
    if (pages.isEmpty()) return withContext(Dispatchers.IO) { WebAnswer(question, listOf(wikipedia(question)), deep = true) }
    val opening = pages.take(OPENED).map { page -> scope.async(Dispatchers.IO) { runCatching { readWeb(page.url).second.take(60_000) }.getOrNull() } }
    withTimeoutOrNull(OPEN_MS) { opening.joinAll() }
    val asked = terms(question).toSet()
    fun said(text: String) = terms(text).toSet().count { it in asked }
    var opened = 0
    val read = pages.mapIndexed { i, page ->
        val whole = opening.getOrNull(i)?.let { if (it.isCompleted) it.await() else null.also { _ -> it.cancel() } }
        // A page that only asks to accept cookies or to sign in says less than what the search found in it.
        if (whole != null && said(whole) >= said(page.text)) { opened++; page.copy(text = whole) } else page
    }
    return WebAnswer(question, read, deep = true, opened = opened)
}
private const val OPENED = 5
private const val OPEN_MS = 12_000L

/** Opens the page the person linked. Blocking. */
internal fun openLink(address: String, request: String): WebAnswer {
    val (title, text) = readWeb(address)
    return WebAnswer(request.replace(link, " ").trim(), listOf(WebPage(WebPage.named(title, address), address, null, text)), linked = true)
}

private fun wikipedia(question: String): WebPage {
    val (name, text) = readWeb(question)
    val title = name.removePrefix("Wikipedia: ")
    val best = search(question, passages(title, text), 400).ifEmpty { passages(title, text).take(1) }
    return WebPage(WebPage.named(name.replace(":", " –"), "https://en.wikipedia.org"),
        "https://en.wikipedia.org/wiki/" + java.net.URLEncoder.encode(title.replace(' ', '_'), "UTF-8"), null, best.joinToString("\n") { it.text })
}

private fun search(question: String): List<WebPage> {
    val connection = URI(SERVICE).toURL().openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 6_000
        connection.readTimeout = 8_000
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json")
        connection.setRequestProperty("User-Agent", "NiteLM (Android)")
        // The service asks each app that uses it without an account to name itself.
        connection.setRequestProperty("X-Keenable-Title", "NiteLM")
        connection.outputStream.use { it.write(JSONObject().put("query", dated(question)).put("max_results", 20).toString().encodeToByteArray()) }
        if (connection.responseCode != 200) throw IOException("The search service answered ${connection.responseCode}")
        return WebPage.parse(connection.inputStream.use(::readAtMost).decodeToString())
    } finally {
        connection.disconnect()
    }
}
