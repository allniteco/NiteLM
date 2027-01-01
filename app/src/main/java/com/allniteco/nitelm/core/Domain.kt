package com.allniteco.nitelm.core

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.delay
import java.util.UUID

enum class ThemeChoice { System, Light, Dark }
enum class Mode(val description: String) {
    Adaptive("Uses your inference limits and adapts them to device conditions."),
    Lite("Uses at most 1,024 context tokens (2,048 with a file) and 256 output tokens.");

    /** [files]: a file is to be read, which half of Fast's usual room cannot hold. */
    internal fun limits(p: Preferences, files: Boolean = false): Preferences = when (this) {
        Adaptive -> p
        Lite -> p.copy(context = minOf(p.context, if (files) 2048 else 1024), outputTokens = minOf(p.outputTokens, 256))
    }
}
enum class Destination(val label: String) {
    Chat("NiteLM"), History("Conversations"), Branches("Conversation management"),
    Models("Model Store"), Details("Model Details"), Installed("Installed Models"), Downloads("Model Downloads"),
    Recommend("Model Recommendations"), Intelligence("Intelligence Control Center"), Hardware("Hardware Capability"),
    Configuration("Inference Configuration"), Benchmarks("Model Benchmarks"), Import("Import Model"),
    Settings("Settings"), Personalization("Personalization"), Appearance("Appearance"), Accessibility("Language & Accessibility"), Privacy("Privacy Center"),
    Storage("Storage Management"), About("About NiteLM"), Projects("Projects"), Plugins("Plugins")
}
data class Message(val id: String = UUID.randomUUID().toString(), val user: Boolean, val text: String, val demo: Boolean = false, val incomplete: Boolean = false,
    /** The files, with their pages, that an answer drew on. */
    val sources: List<String> = emptyList(),
    /** The files the person sent with it. */
    val files: List<SentFile> = emptyList(),
    /** The kind of file an answer is the contents of ("pdf"), or its full name when the person gave one. */
    val made: String? = null) {
    /** What it asks NiteLM: a file sent without a word asks what is in it. */
    val asked get() = text.ifBlank { when {
        files.isEmpty() -> ""
        files.all { it.picture } -> if (files.size == 1) ABOUT_PICTURE else ABOUT_PICTURES
        files.size == 1 -> ABOUT_FILE
        else -> ABOUT_FILES
    } }
}
/** A file as it was sent. The file itself is in the library under [id] until the person removes it. */
data class SentFile(val id: String, val name: String) { val picture get() = isPicture(name) }
/** Every picture is kept as a JPEG, under a name that ends that way; no file read as text can. */
internal fun isPicture(name: String) = name.endsWith(".jpg")
private const val ABOUT_PICTURE = "What is in this picture? If there is text in it, say what it says."
private const val ABOUT_PICTURES = "What is in each of these pictures? If there is text in them, say what it says."
// Worded on a real seven-page file with a 0.8B model: asked for "the key figures", it filled lists with wrong ones.
private const val MAIN_POINTS = "then give the five most important points as short bullets, with any deadline last. Copy names and numbers exactly as written."
private const val ABOUT_FILE = "What is this file about? Say it in one or two sentences, $MAIN_POINTS"
private const val ABOUT_FILES = "What are these files about? Say in one sentence each what they are, $MAIN_POINTS"
data class Conversation(val id: String = UUID.randomUUID().toString(), val title: String = "New conversation", val messages: List<Message> = emptyList(), val pinned: Boolean = false, val bookmarked: Boolean = false, val project: String = "Personal", val parentId: String? = null, val updatedAt: Long = System.currentTimeMillis(),
    /** Kept only while it is open: never saved, and it neither uses memories nor adds any. */
    val temporary: Boolean = false,
    /** The id of the [Skill] it is answered with. */
    val skill: String? = null)
/** Whether [query] is in the title, in a message or in the name of a file sent. */
internal fun Conversation.matches(query: String) = title.contains(query, true) ||
    messages.any { it.text.contains(query, true) || it.files.any { f -> f.name.contains(query, true) } }
fun defaultInferenceThreads(): Int = ((Runtime.getRuntime().availableProcessors() + 1) / 2).coerceIn(1, 4)
data class Preferences(val theme: ThemeChoice = ThemeChoice.Light, val mode: Mode = Mode.Adaptive, val reducedMotion: Boolean = false, val textScale: Float = 1f, val context: Int = 2048, val temperature: Float = 1f, val topP: Float = 1f, val threads: Int = defaultInferenceThreads(), val outputTokens: Int = 512, val topK: Int = 20, val seed: Int = -1, val presencePenalty: Float = 2f, val localName: String = "", val customInstructions: String = "", val useChatContext: Boolean = true)
/**
 * The sampling that suits a model family; once the person has chosen their own values, those are used with every model.
 * The defaults are what Qwen3.5's makers advise. They push it so hard towards new words that the small ones make things up,
 * so only [thinking] keeps them: without them it can go round in circles. So can a long answer without any presence
 * penalty. Answers drawn from [files] stay close to the text with every family.
 */
internal fun Preferences.tunedFor(architecture: String, files: Boolean = false, thinking: Boolean = false): Preferences {
    val untouched = Preferences()
    if (temperature != untouched.temperature || topP != untouched.topP || topK != untouched.topK ||
        presencePenalty != untouched.presencePenalty) return this
    val advised = when {
        architecture == "qwen35" -> if (thinking) this else copy(temperature = .3f, presencePenalty = 1f)
        architecture == "qwen3" -> copy(temperature = .6f, topP = .95f, topK = 20, presencePenalty = 1.5f)
        architecture == "qwen2" -> copy(temperature = .7f, topP = .8f, topK = 20, presencePenalty = 0f)
        architecture.startsWith("gemma") -> copy(temperature = 1f, topP = .95f, topK = 64, presencePenalty = 0f)
        architecture.startsWith("lfm") || architecture.startsWith("granite") || architecture == "mistral3" ->
            copy(temperature = .2f, topP = .9f, topK = 50, presencePenalty = 0f)
        else -> copy(temperature = .6f, topP = .9f, topK = 40, presencePenalty = 0f)
    }
    return if (files) advised.copy(temperature = minOf(advised.temperature, .3f), presencePenalty = 0f) else advised
}
enum class RuntimeState(val label: String) {
    NoModel("No model installed"), Available("Model available"), Importing("Importing model"),
    Validating("Validating model"), Loading("Loading model"), Ready("Ready"),
    Preparing("Preparing context"), Evaluating("Evaluating prompt"), Generating("Generating response"),
    Cancelling("Cancelling"), Cancelled("Cancelled"), Completed("Completed"), Unloading("Unloading"),
    ResourceLimited("Available memory is too low"), ThermalRestricted("Device thermal limit reached"), Error("Inference error")
}

data class InferenceMetrics(val promptTokens: Int, val generatedTokens: Int, val evaluationMs: Long, val firstTokenMs: Long?, val totalMs: Long)

sealed interface GenerationEvent {
    data object Started : GenerationEvent
    data class Delta(val text: String) : GenerationEvent
    data class Phase(val state: RuntimeState) : GenerationEvent
    data class Metrics(val value: InferenceMetrics) : GenerationEvent
    data object OutputLimit : GenerationEvent
    data object Completed : GenerationEvent
}
data class GenerationRequest(val prompt: String, val mode: Mode, val conversation: List<Message>, val configuration: Preferences = Preferences(), val continuing: Boolean = false, val thinking: Boolean = false, val model: String? = null,
    /** Fixed style for every turn (speech, a skill): part of the system message, so it is read once and then reused. */
    val style: String? = null,
    /** A model that reasons whether asked to or not. */
    val alwaysThinks: Boolean = false,
    /** What to put before the latest request, in at most this many tokens: memories, facts and passages from files. */
    val preface: (suspend (room: Int) -> String?)? = null,
    /** Tools the person turned off. */
    val off: Set<Tool> = emptySet(),
    /** Files are to be read for it. */
    val files: Boolean = false,
    /** The model's picture part, and where a picture is kept by its id; null when the model cannot see. */
    val eyes: java.io.File? = null, val picture: (String) -> java.io.File? = { null })
interface IntelligenceEngine {
    val isDemo: Boolean
    fun generate(request: GenerationRequest): Flow<GenerationEvent>
}
/** Deliberately deterministic fixture; never answers a real question. */
class PreviewEngine : IntelligenceEngine {
    override val isDemo = true
    override fun generate(request: GenerationRequest): Flow<GenerationEvent> = flow {
        emit(GenerationEvent.Started)
        val content = "**Frontend demonstration**\n\nThis is a scripted response, not AI inference. Your message is stored locally.\n\n## What this preview demonstrates\n- Streaming response rendering\n- Cancellation and conversation history\n- Local settings and model-management navigation\n\n## Technical formatting preview\nExample equation: f(x) = x²\n```kotlin\nval squares = (1..5).map { it * it }\n```\n\nActual answers will become available when a verified model and inference runtime are integrated."
        for (piece in content.chunked(12)) { delay(35); emit(GenerationEvent.Delta(piece)) }
        emit(GenerationEvent.Completed)
    }
}
class UnavailableEngine : IntelligenceEngine {
    override val isDemo = false
    override fun generate(request: GenerationRequest): Flow<GenerationEvent> = flow { error("No verified inference runtime is installed.") }
}
fun Conversation.appendUser(text: String, files: List<SentFile> = emptyList()): Conversation = copy(
    title = if (messages.isEmpty()) text.ifBlank { files.firstOrNull()?.name?.substringBeforeLast('.').orEmpty() }.take(64) else title,
    messages = messages + Message(user = true, text = text, files = files), updatedAt = System.currentTimeMillis())
/** Chats from before messages kept their files: theirs belong to the first message, and are not waiting to be sent again. */
internal fun Conversation.withEarlierFiles(documents: List<Document>): Conversation {
    val first = messages.indexOfFirst { it.user }
    val sent = documents.filter { id in it.chats }.map { SentFile(it.id, it.name) }
    if (first < 0 || sent.isEmpty() || messages.any { it.files.isNotEmpty() }) return this
    return copy(messages = messages.mapIndexed { i, m -> if (i == first) m.copy(files = sent) else m })
}
/**
 * The spoken turn [text] continues the last user message (the person had only paused): that message and everything after
 * it (an unheard, partial answer) give way to [text]. Null unless the last user message is where [text] starts, so an
 * earlier turn is never replaced.
 */
fun Conversation.continueTurn(text: String): Conversation? {
    val last = messages.indexOfLast { it.user }
    if (last < 0 || messages[last].text.isBlank() || !text.trim().startsWith(messages[last].text)) return null
    return copy(messages = messages.take(last)).appendUser(text.trim())
}
fun Conversation.branch(): Conversation = copy(id = UUID.randomUUID().toString(), title = "$title (branch)", parentId = id, pinned = false, updatedAt = System.currentTimeMillis())

/**
 * This chat as it was before the person's message [messageId], ready for its new wording. The latest question gives way in
 * place, as when it is asked again; an earlier one starts a branch, so the messages that followed it are not lost.
 */
internal fun Conversation.beforeEdit(messageId: String): Conversation? {
    val index = messages.indexOfFirst { it.id == messageId && it.user }
    if (index < 0) return null
    val base = if (index == messages.indexOfLast { it.user }) this else branch().copy(title = title)
    return base.copy(messages = messages.take(index))
}

/** Whether an answer has begun to repeat itself: its last words were already said twice. More room would only add more of them. */
internal fun inCircles(answer: String) = answer.length > 240 && answer.takeLast(80).let { end -> answer.split(end).size > 3 }

/** What is saved of this: everything but temporary chats. */
internal fun Snapshot.toKeep() = conversations.filterNot { it.temporary }.let { kept -> copy(conversations = kept, activeId = activeId?.takeIf { id -> kept.any { it.id == id } }) }

/** These chats and those of [saved] that are missing, with how many were added. A chat still here is never overwritten. */
internal fun List<Conversation>.withRestored(saved: List<Conversation>): Pair<List<Conversation>, Int> {
    val here = mapTo(mutableSetOf()) { it.id }
    val added = saved.filter { here.add(it.id) }
    return this + added to added.size
}

internal fun inferenceHistory(messages: List<Message>, includeEarlier: Boolean, context: Int): List<Message> {
    val history = messages.filterNot { it.demo }
    val latestUser = history.indexOfLast { it.user }
    if (latestUser < 0) return emptyList()
    if (!includeEarlier) return history.drop(latestUser)
    var start = latestUser
    var characters = history.drop(latestUser).sumOf { it.text.length }
    val earliest = (history.size - 128).coerceAtLeast(0)
    while (start > earliest) {
        var previous = start - 1
        while (previous >= earliest && !history[previous].user) previous--
        if (previous < earliest) break
        val length = (previous until start).sumOf { history[it].text.length }
        if (characters + length > context * 24) break
        characters += length
        start = previous
    }
    return history.drop(start)
}
