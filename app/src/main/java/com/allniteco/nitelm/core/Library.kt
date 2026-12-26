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
data class Document(val id: String, val name: String, val project: String?, val chats: Set<String>, val characters: Int)

/** A prompt the person reuses, offered when they type "/". */
data class SavedPrompt(val name: String, val text: String)

data class LibraryData(
    val memories: List<Memory> = emptyList(),
    val documents: List<Document> = emptyList(),
    /** What NiteLM should know or do in each project. */
    val instructions: Map<String, String> = emptyMap(),
    val prompts: List<SavedPrompt> = emptyList(),
    /** The file being read right now. */
    val reading: String? = null,
) {
    fun documentsFor(chat: Conversation) = documents.filter { chat.id in it.chats || (it.project != null && it.project == chat.project) }
    fun memoriesFor(project: String) = memories.filter { it.project == null || it.project == project }
    /** Without the chats that [keep] refuses, and without files only they used. */
    fun withoutChats(keep: (String) -> Boolean) = copy(documents = documents.mapNotNull { d ->
        d.copy(chats = d.chats.filterTo(mutableSetOf(), keep)).takeIf { it.project != null || it.chats.isNotEmpty() }
    })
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

// ---------------------------------------------------------------- Looking things up

internal data class Passage(val document: String, val page: Int?, val text: String) {
    val source get() = if (page == null) document else "$document · page $page"
}

private const val PASSAGE = 700

/** The document cut into passages of a few sentences, each knowing its page. */
internal fun passages(name: String, text: String): List<Passage> {
    val pages = text.split(PAGE_BREAK)
    return pages.flatMapIndexed { index, page ->
        val out = mutableListOf<Passage>()
        var start = 0
        while (start < page.length) {
            var end = minOf(start + PASSAGE, page.length)
            if (end < page.length) {
                // Ends at a paragraph, a sentence or at least a word.
                val room = page.substring(start, end)
                val cut = listOf(room.lastIndexOf("\n\n"), room.lastIndexOfAny(charArrayOf('.', '!', '?', '।', '\n')), room.lastIndexOf(' '))
                    .firstOrNull { it > PASSAGE / 2 }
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

private val word = Regex("""[\p{L}\p{M}\p{N}]+""")
private val common = ("a an and are as at be by can could did do does for from had has have how i in is it its me my of on or " +
    "that the their them there these they this to was we were what when where which who why will with would you your tell about please").split(' ').toSet()

// shortcut: matches words, not meaning, so "car" does not find "vehicle"; an embedding model is the step up when that is not enough.
private fun terms(text: String): List<String> = word.findAll(text.lowercase()).map { it.value }.filter { it !in common }.map { w ->
    if (w.length < 5 || w.last() !in 'a'..'z') w
    else listOf("ing", "ed", "es", "e", "s").firstOrNull { w.endsWith(it) && w.length - it.length >= 3 }?.let(w::removeSuffix) ?: w
}.toList()

/** The passages that best match [query] (BM25), best first, as many as fit in [budget] tokens. */
internal fun search(query: String, passages: List<Passage>, budget: Int): List<Passage> {
    val wanted = terms(query).toSet()
    if (wanted.isEmpty() || passages.isEmpty()) return emptyList()
    val counts = passages.map { p -> terms(p.text + " " + p.document).groupingBy { it }.eachCount() }
    val lengths = counts.map { it.values.sum() }
    val average = lengths.average().coerceAtLeast(1.0)
    val rarity = wanted.associateWith { t -> counts.count { t in it }.let { n -> ln(1 + (passages.size - n + .5) / (n + .5)) } }
    val scored = passages.indices.map { i ->
        i to wanted.sumOf { t ->
            val n = counts[i][t] ?: 0
            rarity.getValue(t) * n * 2.2 / (n + 1.2 * (.25 + .75 * lengths[i] / average))
        }
    }.filter { it.second > 0 }.sortedByDescending { it.second }
    val floor = (scored.firstOrNull()?.second ?: 0.0) * .35
    return fit(scored.filter { it.second >= floor }.map { passages[it.first] }, budget)
}

/** What to give the model from files too long to give whole. [own] are the passages of files added to this very chat. */
internal fun relevant(query: String, passages: List<Passage>, own: Set<Passage>, budget: Int): List<Passage> =
    passages.firstOrNull { it in own }.let { opening ->
        // Files say what they are about at the start, in words the question may not use ("Where is it?").
        val start = fit(listOfNotNull(opening), budget)
        val found = search(query, passages, budget - start.sumOf { tokens(it.text) + 12 }).filter { it !in start }
        // "Summarize this" names nothing to look for: the files added to this chat are what is meant.
        if (found.isEmpty()) fit(passages.filter { it in own }, budget) else start + found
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
    val sources: List<String> = emptyList()) {
    fun preface(): String? = buildString {
        if (instructions.isNotBlank()) append("Project instructions: ").appendLine(instructions.trim())
        if (memories.isNotEmpty()) { appendLine("Facts about the user, for you to use:"); memories.forEach { append("- ").appendLine(aboutUser(it)) } }
        notes.forEach { appendLine(it) }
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
                    before.documents.filter { it.id !in kept }.forEach { File(texts, it.id).delete(); cut.remove(it.id) }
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
    internal fun personal(project: String) = mutable.value.let { d ->
        (listOf(d.instructions[project].orEmpty()) + d.memoriesFor(project).map { it.text }).joinToString(" ")
    }

    /** Reads [uri] and keeps its text for [chat] or [project]. */
    fun add(uri: Uri, chat: String?, project: String?) {
        val name = try { displayName(uri) } catch (_: Exception) { "File" }
        add(name, chat, project) { name to documentText(context, uri) }
    }

    /** One web page, or the Wikipedia article on a topic, kept as a file on this phone. */
    fun addFromWeb(request: String, chat: String) = add(request.trim().take(60), chat, null) { readWeb(request) }

    private fun add(name: String, chat: String?, project: String?, read: () -> Pair<String, String>) {
        if (!readable || mutable.value.reading != null) return
        mutable.update { it.copy(reading = name) }
        scope.launch {
            try {
                val id = UUID.randomUUID().toString()
                val (title, text) = withContext(Dispatchers.IO) {
                    read().also {
                        if (!texts.isDirectory && !texts.mkdirs()) throw IOException("Could not open private storage")
                        File(texts, id).writeText(it.second)
                    }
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

    /** Everything known that helps with [prompt] in [chat], in about [room] tokens. */
    internal suspend fun ground(chat: Conversation, prompt: String, room: Int, files: Boolean = true): Grounding = withContext(Dispatchers.IO) {
        val data = mutable.value
        val instructions = data.instructions[chat.project].orEmpty().take(room)
        var left = room - tokens(instructions)
        // The newest memories first, and never so many that the files are crowded out.
        val limit = left / 2
        val memories = data.memoriesFor(chat.project).map { it.text }.takeLastWhile { left -= tokens(it) + 2; left >= limit }
        val notes = toolNotes(prompt)
        val budget = minOf(left, room) - 80
        val documents = if (files) data.documentsFor(chat) else emptyList()
        val all = documents.map { d ->
            d to cut.getOrPut(d.id) { try { passages(d.name, File(texts, d.id).readText()) } catch (_: IOException) { emptyList() } }
        }
        val everything = all.flatMap { it.second }.filter { ContentSafety.allows(it.text) }
        val found = if (everything.sumOf { tokens(it.text) + 12 } <= budget) everything // short files go in whole
        else relevant(prompt, everything, all.filter { chat.id in it.first.chats }.flatMap { it.second }.toSet(), budget)
        val matched = search(prompt, found, Int.MAX_VALUE)
        val sources = if (matched.isEmpty() && everything.sumOf { tokens(it.text) + 12 } > budget) found.map { it.document } else matched.map { it.source }
        Grounding(memories, instructions, notes, found, sources.distinct().take(5))
    }

    private fun read(): LibraryData {
        val root = JSONObject(file.readFully().decodeToString())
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
            list("prompts").map { SavedPrompt(it.getString("name"), it.getString("text")) })
    }

    private fun write(data: LibraryData) {
        fun <T> array(items: Iterable<T>, json: (T) -> Any) = JSONArray().apply { items.forEach { put(json(it)) } }
        val root = JSONObject()
            .put("memories", array(data.memories) { JSONObject().put("id", it.id).put("text", it.text).put("project", it.project.orEmpty()) })
            .put("documents", array(data.documents) { JSONObject().put("id", it.id).put("name", it.name).put("project", it.project.orEmpty())
                .put("chats", array(it.chats) { c -> c }).put("characters", it.characters) })
            .put("instructions", JSONObject(data.instructions))
            .put("prompts", array(data.prompts) { JSONObject().put("name", it.name).put("text", it.text) })
        val out = file.startWrite()
        try { out.write(root.toString().encodeToByteArray()); file.finishWrite(out) } catch (e: Exception) { file.failWrite(out); throw e }
    }
}
