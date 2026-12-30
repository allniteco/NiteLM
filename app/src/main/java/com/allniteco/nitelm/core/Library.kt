package com.allniteco.nitelm.core

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ln
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Something the person asked NiteLM to keep in mind, everywhere or in one [project]. */
data class Memory(val id: String, val text: String, val project: String? = null)

/** A file whose text NiteLM can look things up in: for one [project], or for the [chats] it was added to. */
data class Document(val id: String, val name: String, val project: String?, val chats: Set<String>, val characters: Int) { val picture get() = isPicture(name) }

/** A prompt the person reuses, offered when they type "/". */
data class SavedPrompt(val name: String, val text: String)

/**
 * A way of helping that the person picks for a chat: standing [instructions], questions to start with, and files of its
 * own (documents whose project is [files]).
 */
data class Skill(val id: String, val name: String, val instructions: String, val starters: List<String> = emptyList(), val about: String = "") {
    val files get() = "skill:$id"
    val builtIn get() = builtInSkills.any { it.id == id }
}

data class LibraryData(
    val memories: List<Memory> = emptyList(),
    val documents: List<Document> = emptyList(),
    /** What NiteLM should know or do in each project. */
    val instructions: Map<String, String> = emptyMap(),
    val prompts: List<SavedPrompt> = emptyList(),
    /** The person's own, besides [builtInSkills]. */
    val skills: List<Skill> = emptyList(),
    /** The file being read right now. */
    val reading: String? = null,
) {
    /** Null when there is none, or when it was deleted. */
    fun skill(id: String?) = id?.let { (builtInSkills + skills).firstOrNull { s -> s.id == it } }
    /** The fixed part of what the model is told in [chat]: how to speak, when it is spoken, and its skill. */
    fun style(chat: Conversation, voice: String? = null) = listOfNotNull(voice, skill(chat.skill)?.instructions).joinToString("\n\n").ifEmpty { null }
    /** Files added to [chat] that go with its next message. */
    fun waitingFor(chat: Conversation?) = documents.filter { d -> chat != null && chat.id in d.chats && chat.messages.none { m -> m.files.any { it.id == d.id } } }
    /** Files with text to look things up in; pictures go to the model itself. */
    fun documentsFor(chat: Conversation) = documents.filter { !it.picture }.filter { chat.id in it.chats || (it.project != null && (it.project == chat.project || it.project == skill(chat.skill)?.files)) }
    fun memoriesFor(project: String) = memories.filter { it.project == null || it.project == project }
    /** Without the chats that [keep] refuses, and without files only they used. */
    fun withoutChats(keep: (String) -> Boolean) = copy(documents = documents.mapNotNull { d ->
        d.copy(chats = d.chats.filterTo(mutableSetOf(), keep)).takeIf { it.project != null || it.chats.isNotEmpty() }
    })
}

/** This library with what [saved] adds: its files whose text came along ([texts]), and nothing that is already here twice. */
internal fun LibraryData.withRestored(saved: LibraryData, texts: Set<String>): LibraryData {
    val theirs = saved.documents.associateBy { it.id }
    return copy(
        memories = memories + saved.memories.filter { m -> memories.none { it.id == m.id || (it.text.equals(m.text, true) && it.project == m.project) } },
        documents = documents.map { d -> theirs[d.id]?.let { d.copy(chats = d.chats + it.chats) } ?: d } +
            theirs.values.filter { d -> d.id in texts && documents.none { it.id == d.id } },
        instructions = saved.instructions + instructions,
        prompts = prompts + saved.prompts.filter { p -> prompts.none { it.name.equals(p.name, true) } },
        skills = skills + saved.skills.filter { s -> skills.none { it.id == s.id } })
}

/** The prompts "/" always offers. Each ends where the person's own text begins. */
internal val builtInPrompts = listOf(
    SavedPrompt("summarize", "Summarize this in a few short points:\n"),
    SavedPrompt("explain", "Explain this simply, with an example:\n"),
    SavedPrompt("rewrite", "Rewrite this so it reads clearly and naturally:\n"),
    SavedPrompt("fix", "Fix the spelling and grammar, and change nothing else:\n"),
    SavedPrompt("shorten", "Make this shorter and keep the meaning:\n"),
    SavedPrompt("email", "Write a short, friendly email about:\n"),
)

/** Worded on the 0.8B model: short, and saying what to do rather than what not to. */
internal val builtInSkills = listOf(
    Skill("study", "Study helper", "You are a patient study helper. Explain the topic in simple words and short steps, and give one everyday example. " +
        "End every answer with one short question that checks whether the user understood. When the user answers it, say whether that is right and why.",
        listOf("Explain photosynthesis to me", "What is the difference between speed and velocity?", "Help me plan for an exam"), "Explains step by step, then checks that you understood"),
    Skill("email", "Email writer", "You are an email writer. Turn whatever the user says into a finished email that the user can send: a line that starts with \"Subject:\", a greeting, a short clear message, and a closing. " +
        "The user is the sender, so write as \"I\". Use only facts the user gave. Greet with [Name] and sign with [Your name] when the names are not known. Reply with the email only.",
        listOf("Ask my manager for this Friday off", "Thank a client for the meeting", "Say no to an invitation politely"), "Turns a few words into a finished email"),
)

/** What the home screen offers for a file that waits to be sent. Tables are not among them: small models mix their numbers up. */
internal val fileStarters = listOf(
    SavedPrompt("Create a short brief", "Write a short brief of this file: what it is for, the situation it describes, and what has to be done by when. Use only what the file says."),
    SavedPrompt("Find the deadlines", "What are the deadlines and dates in this file?"),
    SavedPrompt("Make it concise", "Sum up this file in one short paragraph. Use only what it says."),
)

/** What it offers for a picture that waits. */
internal val pictureStarters = listOf(
    SavedPrompt("Read the text in it", "Copy out all the text in this picture, exactly as written."),
    SavedPrompt("Describe it", "Describe this picture in two or three sentences."),
    SavedPrompt("Explain it", "What does this picture show, and what does it mean?"),
)

// ---------------------------------------------------------------- Looking things up

internal data class Passage(val document: String, val page: Int?, val text: String) {
    val source get() = if (page == null) document else "$document · page $page"
}

private const val PASSAGE = 700
/** Tokens for files below which they are looked through in shorter passages: 10 of 12 questions about a real file were answered right, against 9 with whole ones. */
private const val SMALL_ROOM = 900
/** What Fast mode reads of files for one question: about six seconds on a mid-range phone. */
private const val QUICK_ROOM = 450

/**
 * [text] without what only decorates its pages: letters set apart are joined ("D E A D L I N E"), and lines that head or
 * end three pages or more are dropped, as are page numbers.
 */
internal fun tidy(text: String): String {
    val pages = text.split(PAGE_BREAK).map { page ->
        page.lines().map { line ->
            val words = line.split(' ').filter { it.isNotEmpty() }
            if (words.count { it.length == 1 && it[0].isUpperCase() } >= 6 && words.all { it.length == 1 }) words.joinToString("") else line
        }
    }
    if (pages.size < 3) return pages.joinToString(PAGE_BREAK.toString()) { it.joinToString("\n") }
    fun edges(page: List<String>) = page.indices.filter { page[it].isNotBlank() }.let { it.take(2) + it.takeLast(2) }.toSet()
    val repeated = pages.flatMap { page -> edges(page).map { page[it].trim() }.distinct() }.groupingBy { it }.eachCount().filterValues { it >= 3 }.keys
    return pages.mapIndexed { index, page ->
        val edges = edges(page)
        page.filterIndexed { i, line -> i !in edges || line.trim().let { it !in repeated && it != "${index + 1}" } }.joinToString("\n")
    }.joinToString(PAGE_BREAK.toString())
}

/** The document cut into passages of a few sentences, each knowing its page. */
internal fun passages(name: String, text: String, size: Int = PASSAGE): List<Passage> {
    val pages = text.split(PAGE_BREAK)
    return pages.flatMapIndexed { index, page ->
        val out = mutableListOf<Passage>()
        var start = 0
        while (start < page.length) {
            var end = minOf(start + size, page.length)
            if (end < page.length) {
                // Ends at a paragraph, a sentence or at least a word.
                val room = page.substring(start, end)
                val cut = listOf(room.lastIndexOf("\n\n"), room.lastIndexOfAny(charArrayOf('.', '!', '?', '।', '\n')), room.lastIndexOf(' '))
                    .firstOrNull { it > size / 2 }
                if (cut != null) end = start + cut + 1
                else if (page[end - 1].isHighSurrogate()) end--
            }
            page.substring(start, end).trim().takeIf { it.isNotEmpty() }?.let { out += Passage(name, if (pages.size > 1) index + 1 else null, it) }
            start = end
        }
        out
    }
}

/** A safe guess at the tokens in [text]: about 3.5 plain letters each, one for each letter of other scripts. */
internal fun tokens(text: String): Int = text.count { it.code < 128 } * 2 / 7 + text.count { it.code >= 128 } + 1

/** The start of [text] in at most [room] tokens, ending after a sentence or a word; null when too little would be left. */
internal fun shorten(text: String, room: Int): String? {
    if (tokens(text) <= room) return text
    if (room < 25) return null
    var cut = text.take(room * 7 / 2)
    while (tokens(cut) > room) cut = cut.dropLast(4)
    val end = cut.lastIndexOfAny(charArrayOf('.', '!', '?', '।', '\n')).takeIf { it > cut.length / 2 }?.plus(1) ?: cut.lastIndexOf(' ')
    return (if (end > 0) cut.take(end) else cut.trimEnd { it.isHighSurrogate() }).trim()
}

private val word = Regex("""[\p{L}\p{M}\p{N}]+""")
private val common = ("a an and are as at be by can could did do does for from had has have how i in is it its me my of on or " +
    "that the their them there these they this to was we were what when where which who why will with would you your tell about please").split(' ').toSet()

// shortcut: matches words, not meaning, so "car" does not find "vehicle"; an embedding model is the step up when that is not enough.
internal fun terms(text: String): List<String> = word.findAll(text.lowercase()).map { it.value }.filter { it !in common }.map { w ->
    if (w.length < 5 || w.last() !in 'a'..'z') w
    else listOf("ing", "ed", "es", "e", "s").firstOrNull { w.endsWith(it) && w.length - it.length >= 3 }?.let(w::removeSuffix) ?: w
}.toList()

/** A question whose answer is a number: an amount, a count, a time or a date. */
private val asksForNumber = Regex("""(?i)\b(how (much|many|long|old|far|big|tall|often)|when|what (time|date|year|day)|cost|price|fee|salary|deadlines?|dates?|budget|total|percent(age)?)\b""")
/** A number in a sentence, not one that heads a line ("7. About lost cards"). */
private val number = Regex("""(?m)(?<!^)(?<![\p{L}\d])\p{Nd}+(?!\.\s)""")

/** The passages that best match [query] (BM25), best first, as many as fit in [budget] tokens. */
internal fun search(query: String, passages: List<Passage>, budget: Int): List<Passage> {
    val wanted = terms(query).toSet()
    if (wanted.isEmpty() || passages.isEmpty()) return emptyList()
    val counts = passages.map { p -> terms(p.text + " " + p.document).groupingBy { it }.eachCount() }
    val lengths = counts.map { it.values.sum() }
    val average = lengths.average().coerceAtLeast(1.0)
    val rarity = wanted.associateWith { t -> counts.count { t in it }.let { n -> ln(1 + (passages.size - n + .5) / (n + .5)) } }
    val counted = asksForNumber.containsMatchIn(query)
    val scored = passages.indices.map { i ->
        i to (if (counted && number.containsMatchIn(passages[i].text)) 1.6 else 1.0) * wanted.sumOf { t ->
            val n = counts[i][t] ?: 0
            rarity.getValue(t) * n * 2.2 / (n + 1.2 * (.25 + .75 * lengths[i] / average))
        }
    }.filter { it.second > 0 }.sortedByDescending { it.second }
    val floor = (scored.firstOrNull()?.second ?: 0.0) * .35
    return fit(scored.filter { it.second >= floor }.map { passages[it.first] }, budget)
}

/** What to give the model from files too long to give whole. [own] are the passages of files added to this very chat. */
internal fun relevant(query: String, passages: List<Passage>, own: Set<Passage>, budget: Int): List<Passage> {
    if (own.isNotEmpty() && asksForWhole(query)) return sample(passages.filter { it in own }, budget)
    if (budget >= SMALL_ROOM) return pick(query, passages, own, budget)
    // Whole passages would fill the room with one page or two; shorter ones leave some for the opening and the answer.
    val finer = passages.associateWith { p ->
        passages(p.document, p.text, if (tokens(p.text) * 2 > p.text.length) 80 else if (budget < 400) 230 else 400).map { it.copy(page = p.page) }
    }
    return pick(query, passages.flatMap(finer::getValue), own.flatMapTo(mutableSetOf()) { finer[it].orEmpty() }, budget)
}

private fun pick(query: String, passages: List<Passage>, own: Set<Passage>, budget: Int): List<Passage> =
    passages.firstOrNull { it in own }.let { opening ->
        // Files say what they are about at the start, in words the question may not use ("Where is it?").
        val start = fit(listOfNotNull(opening), budget)
        val found = search(query, passages, budget - start.sumOf { tokens(it.text) + 12 }).filter { it !in start }
        // "Summarize this" names nothing to look for: the files added to this chat are what is meant.
        if (found.isEmpty()) sample(passages.filter { it in own }, budget) else start + found
    }

/** Words that speak of a file as a whole, not of anything in it. */
private val whole = terms("file document pdf page attachment book report letter it all whole entire everything content summary summarize summarise " +
    "sum up overview outline gist tldr brief short long main key important point paragraph sentence bullet concise shorten explain describe " +
    "read review write give create make list say one two three four five few word simple simply idea want need here").toSet()

/** Whether [prompt] is about a whole file ("Summarize this"): its first sentence names nothing to look for in it. */
internal fun asksForWhole(prompt: String) = terms(prompt.trim().split('.', '?', '!', ':', '\n').first()).all { it in whole }

/**
 * The opening of every page, sharing [budget] tokens: a page shorter than its share leaves the rest to the others. When
 * there are too many pages for an opening worth reading, those taken are spread from the first to the last.
 */
internal fun sample(passages: List<Passage>, budget: Int): List<Passage> {
    val parts = passages.distinct().groupBy { it.document to it.page }.flatMap { (key, cut) ->
        if (key.second == null) cut else listOf(cut.first().copy(text = cut.joinToString("\n") { it.text }))
    }
    val most = (budget / 90).coerceAtLeast(1)
    val chosen = if (parts.size <= most) parts else List(most) { parts[it * parts.size / most] }
    var left = budget
    val given = arrayOfNulls<Passage>(chosen.size)
    chosen.indices.sortedBy { tokens(chosen[it].text) }.forEachIndexed { done, i ->
        val text = shorten(chosen[i].text, left / (chosen.size - done) - 12) ?: return@forEachIndexed
        given[i] = chosen[i].copy(text = text)
        left -= tokens(text) + 12
    }
    return given.filterNotNull()
}

/** The leading [passages] that fit in [budget] tokens together. */
internal fun fit(passages: List<Passage>, budget: Int): List<Passage> {
    var left = budget
    return passages.takeWhile { left -= tokens(it.text) + 12; left >= 0 }
}

private val firstPerson = listOf("I'm|I am" to "the user is", "I've|I have" to "the user has", "I'll" to "the user will", "I'd" to "the user would",
    "I was" to "the user was", "my|mine" to "the user's", "myself|me|I" to "the user").map { (from, to) -> Regex("""(?i)\b(?:$from)\b""") to to }

/** A memory as told to the model. "My dog is Rex" would leave a small model thinking the dog is its own. */
internal fun aboutUser(memory: String) = firstPerson.fold(memory.replace('’', '\'')) { text, (from, to) -> from.replace(text, to) }

/** What goes in front of the person's request. */
internal data class Grounding(val memories: List<String> = emptyList(), val instructions: String = "",
    val notes: List<String> = emptyList(), val passages: List<Passage> = emptyList(),
    /** What to name under the answer. */
    val sources: List<String> = emptyList(),
    /** Words from web pages, and [found] to say what they are. */
    val web: List<Pair<WebPage, String>> = emptyList(), val found: String = "") {
    fun preface(): String? = buildString {
        if (instructions.isNotBlank()) append("Project instructions: ").appendLine(instructions.trim())
        if (memories.isNotEmpty()) { appendLine("Facts about the user, for you to use:"); memories.forEach { append("- ").appendLine(aboutUser(it)) } }
        notes.forEach { appendLine(it) }
        if (web.isNotEmpty()) {
            appendLine(found)
            web.forEach { (page, text) -> append("[").append(page.label).appendLine("]"); appendLine(text) }
        }
        if (passages.isNotEmpty()) {
            appendLine("Passages from the person's files. Answer from them when they help; if the answer is not in them, say so.")
            passages.forEach { append("[").append(it.source).appendLine("]"); appendLine(it.text) }
        }
    }.trim().ifEmpty { null }
}

// ---------------------------------------------------------------- Storage

/** Memories, files, project instructions and saved prompts, all in NiteLM's private storage on this phone. */
class Library(private val context: Context, private val scope: CoroutineScope, private val notice: (String) -> Unit) {
    private val file = AtomicFile(File(context.filesDir, "nitelm-library-v1.json"))
    private val texts = File(context.filesDir, "library")
    private val mutable = MutableStateFlow(LibraryData())
    private val saving = Mutex()
    private val cut = ConcurrentHashMap<String, List<Passage>>()
    @Volatile private var readable = false
    val state = mutable.asStateFlow()

    suspend fun load() = withContext(Dispatchers.IO) {
        try {
            mutable.value = read()
            readable = true
        } catch (_: FileNotFoundException) {
            readable = true
        } catch (e: CancellationException) { throw e } catch (_: Exception) {
            notice("Memories and files could not be read. They were left untouched.")
        }
    }

    fun change(transform: (LibraryData) -> LibraryData) {
        if (!readable) { notice("Memories and files are unavailable right now."); return }
        val before = mutable.value
        mutable.update(transform)
        scope.launch(Dispatchers.IO) {
            saving.withLock {
                try {
                    write(mutable.value)
                    // A file's text goes only once the list without it is safely stored.
                    val kept = mutable.value.documents.mapTo(mutableSetOf()) { it.id }
                    before.documents.filter { it.id !in kept }.forEach { File(texts, it.id).delete(); File(texts, "${it.id}.pdf").delete(); File(texts, "${it.id}.jpg").delete(); cut.remove(it.id) }
                } catch (_: IOException) { notice("Could not save. Free some storage and try again.") }
            }
        }
    }

    fun remember(text: String, project: String? = null) = text.trim().take(300).takeIf { it.isNotEmpty() }?.let { t ->
        change { d -> if (d.memories.any { it.text.equals(t, true) && it.project == project }) d else d.copy(memories = d.memories + Memory(UUID.randomUUID().toString(), t, project)) }
    }

    /** Drops the files of deleted conversations. */
    internal fun forget(deleted: (String) -> Boolean) {
        if (mutable.value.documents.any { it.chats.any(deleted) }) change { it.withoutChats { id -> !deleted(id) } }
    }

    /** A copy of a conversation keeps its files. */
    internal fun share(chat: String, copy: String) {
        if (mutable.value.documents.any { chat in it.chats }) change { d ->
            d.copy(documents = d.documents.map { if (chat in it.chats) it.copy(chats = it.chats + copy) else it })
        }
    }

    /** The person's own standing instructions and memories, for the safety check. */
    internal fun personal(chat: Conversation) = mutable.value.let { d ->
        (listOf(d.instructions[chat.project].orEmpty(), d.style(chat).orEmpty()) + d.memoriesFor(chat.project).map { it.text }).joinToString(" ")
    }

    /** Reads [uri] and keeps its text for [chat] or [project]. */
    fun add(uri: Uri, chat: String?, project: String?) {
        val name = try { displayName(uri) } catch (_: Exception) { "File" }
        // Only a chat can use a picture: a project's files are looked through as text.
        if (chat != null && isImage(context, uri)) add(name, chat, null) { id ->
            savePicture(context, uri, File(texts, "$id.jpg"))
            // The camera's own copy, with place and time in it, does not stay.
            if (uri.authority == "${context.packageName}.camera") context.contentResolver.delete(uri, null, null)
            name.substringBeforeLast('.') + ".jpg" to ""
        } else add(name, chat, project) { id -> name to documentText(context, uri, File(texts, "$id.pdf")) }
    }

    /** The text kept of a file; null when it is gone. */
    internal suspend fun text(id: String): String? = withContext(Dispatchers.IO) { try { File(texts, id).readText() } catch (_: IOException) { null } }
    /** The PDF itself, to look at; null for other files and for those added before it was kept. */
    internal fun pdf(id: String): File? = File(texts, "$id.pdf").takeIf { it.isFile }
    /** A picture as NiteLM keeps it; null when it is gone. */
    internal fun picture(id: String): File? = File(texts, "$id.jpg").takeIf { it.isFile }
    fun remove(id: String) = change { d -> d.copy(documents = d.documents.filter { it.id != id }) }

    /** One web page, or the Wikipedia article on a topic, kept as a file on this phone. */
    fun addFromWeb(request: String, chat: String) = add(request.trim().take(60), chat, null) { readWeb(request) }

    private fun add(name: String, chat: String?, project: String?, read: (id: String) -> Pair<String, String>) {
        if (!readable || mutable.value.reading != null) return
        mutable.update { it.copy(reading = name) }
        scope.launch {
            try {
                val id = UUID.randomUUID().toString()
                val (title, text) = withContext(Dispatchers.IO) {
                    if (!texts.isDirectory && !texts.mkdirs()) throw IOException("Could not open private storage")
                    read(id).also { File(texts, id).writeText(it.second) }
                }
                change { it.copy(documents = it.documents + Document(id, title, project, setOfNotNull(chat), text.length)) }
            } catch (e: CancellationException) { throw e } catch (e: IOException) {
                notice(e.message ?: "Could not read the file")
            } catch (_: Exception) {
                notice("Could not read the file")
            } finally {
                mutable.update { it.copy(reading = null) }
            }
        }
    }

    private fun displayName(uri: Uri) = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null }?.replace(Regex("""[\p{Cntrl}\[\]]"""), " ")?.trim()?.take(80)?.ifEmpty { null } ?: "File"

    /** Everything known that helps with [prompt] in [chat], in about [room] tokens. [quick]: a question about something in a file gets only the best passages. */
    internal suspend fun ground(chat: Conversation, prompt: String, room: Int, files: Boolean = true, web: WebAnswer? = null, quick: Boolean = false, off: Set<Tool> = emptySet()): Grounding = withContext(Dispatchers.IO) {
        val data = mutable.value
        val instructions = data.instructions[chat.project].orEmpty().take(room)
        var left = room - tokens(instructions)
        // The newest memories first, and never so many that the files are crowded out.
        val limit = left / 2
        val memories = if (chat.temporary) emptyList() else data.memoriesFor(chat.project).map { it.text }.takeLastWhile { left -= tokens(it) + 2; left >= limit }
        val notes = toolNotes(prompt, off = off)
        // [room] keeps a third for earlier messages; what the web said matters more, and the oldest messages go first anyway.
        val pages = web?.choose(minOf(left, room) + room / 2 - 80).orEmpty()
        // The person asked for the web: files get the room its pages leave.
        // In a small room they may also use the third kept for earlier messages.
        val whole = minOf(left, room) - 80
        val budget = (maxOf(whole, minOf(whole + room / 2, 350)) - pages.sumOf { (page, text) -> tokens(page.label) + tokens(text) + 4 }).coerceAtLeast(0)
            .let { if (quick && !asksForWhole(prompt)) minOf(it, QUICK_ROOM) else it }
        val documents = if (files) data.documentsFor(chat) else emptyList()
        val all = documents.map { d ->
            d to cut.getOrPut(d.id) { try { passages(d.name, tidy(File(texts, d.id).readText())) } catch (_: IOException) { emptyList() } }
        }
        // A file added twice is read once.
        val everything = all.flatMap { it.second }.distinct().filter { ContentSafety.allows(it.text) }
        val found = if (everything.sumOf { tokens(it.text) + 12 } <= budget) everything // short files go in whole
        else relevant(prompt, everything, all.filter { chat.id in it.first.chats }.flatMap { it.second }.toSet(), budget)
        val matched = search(prompt, found, Int.MAX_VALUE)
        val sources = if (asksForWhole(prompt)) found.map { it.document } else if (matched.isEmpty() && everything.sumOf { tokens(it.text) + 12 } > budget) found.map { it.document } else matched.map { it.source }
        Grounding(memories, instructions, notes, found, (pages.map { it.first.source } + sources).distinct().take(5), pages, web?.heading().orEmpty())
    }

    /** The list of memories and files, and the text of each file, for a backup. */
    internal fun backup(): Pair<ByteArray, List<Pair<String, File>>> {
        if (!readable) throw IOException("Memories and files are unavailable")
        val data = mutable.value
        return encode(data) to data.documents.flatMap { d -> listOfNotNull(d.id, "${d.id}.jpg".takeIf { d.picture }) }.map { it to File(texts, it) }.filter { it.second.isFile }
    }

    /** Adds what [saved] has and this phone does not; [files] holds its files' texts by id. Nothing here is overwritten. */
    internal fun restore(saved: LibraryData, files: Map<String, File>) {
        if (!readable || (!texts.isDirectory && !texts.mkdirs())) throw IOException("Memories and files are unavailable")
        val here = mutable.value.documents.mapTo(mutableSetOf()) { it.id }
        saved.documents.forEach { d -> if (d.id !in here) listOf(d.id, "${d.id}.jpg").forEach { name -> files[name]?.copyTo(File(texts, name), overwrite = true) } }
        change { it.withRestored(saved, files.keys) }
    }

    private fun read() = decode(file.readFully())

    internal fun decode(bytes: ByteArray): LibraryData {
        val root = JSONObject(bytes.decodeToString())
        fun list(key: String) = root.optJSONArray(key).let { a -> (0 until (a?.length() ?: 0)).map { a!!.getJSONObject(it) } }
        fun JSONObject.text(key: String) = optString(key).ifEmpty { null }
        val instructions = root.optJSONObject("instructions") ?: JSONObject()
        return LibraryData(
            list("memories").map { Memory(it.getString("id"), it.getString("text"), it.text("project")) },
            list("documents").map { d ->
                val chats = d.getJSONArray("chats")
                Document(d.getString("id"), d.getString("name"), d.text("project"), (0 until chats.length()).map(chats::getString).toSet(), d.getInt("characters"))
            },
            instructions.keys().asSequence().associateWith(instructions::getString),
            list("prompts").map { SavedPrompt(it.getString("name"), it.getString("text")) },
            list("skills").map { s ->
                val starters = s.getJSONArray("starters")
                Skill(s.getString("id"), s.getString("name"), s.getString("instructions"), (0 until starters.length()).map(starters::getString))
            })
    }

    private fun write(data: LibraryData) {
        val bytes = encode(data)
        val out = file.startWrite()
        try { out.write(bytes); file.finishWrite(out) } catch (e: Exception) { file.failWrite(out); throw e }
    }

    private fun encode(data: LibraryData): ByteArray {
        fun <T> array(items: Iterable<T>, json: (T) -> Any) = JSONArray().apply { items.forEach { put(json(it)) } }
        val root = JSONObject()
            .put("memories", array(data.memories) { JSONObject().put("id", it.id).put("text", it.text).put("project", it.project.orEmpty()) })
            .put("documents", array(data.documents) { JSONObject().put("id", it.id).put("name", it.name).put("project", it.project.orEmpty())
                .put("chats", array(it.chats) { c -> c }).put("characters", it.characters) })
            .put("instructions", JSONObject(data.instructions))
            .put("prompts", array(data.prompts) { JSONObject().put("name", it.name).put("text", it.text) })
            .put("skills", array(data.skills) { JSONObject().put("id", it.id).put("name", it.name).put("instructions", it.instructions).put("starters", array(it.starters) { s -> s }) })
        return root.toString().encodeToByteArray()
    }
}
