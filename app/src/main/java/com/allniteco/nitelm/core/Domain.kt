package com.allniteco.nitelm.core

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.delay
import java.util.UUID

enum class ThemeChoice { System, Light, Dark }
enum class Mode(val description: String) {
    Adaptive("Uses your inference limits and adapts them to device conditions."),
    Lite("Uses at most 1,024 context tokens, 256 output tokens, and two CPU threads.");

    internal fun limits(p: Preferences): Preferences = when (this) {
        Adaptive -> p
        Lite -> p.copy(context = minOf(p.context, 1024), outputTokens = minOf(p.outputTokens, 256), threads = minOf(p.threads, 2))
    }
}
enum class Destination(val label: String) {
    Chat("NiteLM"), History("Conversations"), Branches("Conversation management"),
    Models("Model Store"), Details("Model Details"), Installed("Installed Models"), Downloads("Model Downloads"),
    Recommend("Model Recommendations"), Intelligence("Intelligence Control Center"), Hardware("Hardware Capability"),
    Configuration("Inference Configuration"), Benchmarks("Model Benchmarks"), Import("Import Model"),
    Settings("Settings"), Personalization("Personalization"), Appearance("Appearance"), Accessibility("Language & Accessibility"), Privacy("Privacy Center"),
    Storage("Storage Management"), About("About NiteLM"), Projects("Projects")
}
data class Message(val id: String = UUID.randomUUID().toString(), val user: Boolean, val text: String, val demo: Boolean = false, val incomplete: Boolean = false,
    /** The files, with their pages, that an answer drew on. */
    val sources: List<String> = emptyList())
data class Conversation(val id: String = UUID.randomUUID().toString(), val title: String = "New conversation", val messages: List<Message> = emptyList(), val pinned: Boolean = false, val bookmarked: Boolean = false, val project: String = "Personal", val parentId: String? = null, val updatedAt: Long = System.currentTimeMillis())
fun defaultInferenceThreads(): Int = ((Runtime.getRuntime().availableProcessors() + 1) / 2).coerceIn(1, 4)
data class Preferences(val theme: ThemeChoice = ThemeChoice.Light, val mode: Mode = Mode.Adaptive, val reducedMotion: Boolean = false, val textScale: Float = 1f, val context: Int = 2048, val temperature: Float = 1f, val topP: Float = 1f, val threads: Int = defaultInferenceThreads(), val outputTokens: Int = 512, val topK: Int = 20, val seed: Int = -1, val presencePenalty: Float = 2f, val localName: String = "", val customInstructions: String = "", val useChatContext: Boolean = true)
/**
 * The sampling the makers of a model family advise. The defaults suit Qwen3.5; once the person has chosen their own
 * values, those are used with every model. Answers drawn from [files] stay close to the text: with Qwen's own values
 * the 0.8B model made up figures about an article it had been given.
 */
internal fun Preferences.tunedFor(architecture: String, files: Boolean = false): Preferences {
    val untouched = Preferences()
    if (temperature != untouched.temperature || topP != untouched.topP || topK != untouched.topK ||
        presencePenalty != untouched.presencePenalty) return this
    val advised = when {
        architecture == "qwen35" -> this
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
    /** Fixed style for every turn (NiteLM Live): part of the system message, so it is read once and then reused. */
    val style: String? = null,
    /** A model that reasons whether asked to or not. */
    val alwaysThinks: Boolean = false,
    /** What to put before the latest request, in at most this many tokens: memories, facts and passages from files. */
    val preface: (suspend (room: Int) -> String?)? = null)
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
fun Conversation.appendUser(text: String): Conversation = copy(title = if (messages.isEmpty()) text.take(64) else title, messages = messages + Message(user = true,text = text), updatedAt = System.currentTimeMillis())
/**
 * The spoken turn [text] continues the last user message (the person had only paused): that message and everything after
 * it (an unheard, partial answer) give way to [text]. Null unless the last user message is where [text] starts, so an
 * earlier turn is never replaced.
 */
fun Conversation.continueTurn(text: String): Conversation? {
    val last = messages.indexOfLast { it.user }
    if (last < 0 || !text.trim().startsWith(messages[last].text)) return null
    return copy(messages = messages.take(last)).appendUser(text.trim())
}
fun Conversation.branch(): Conversation = copy(id = UUID.randomUUID().toString(), title = "$title (branch)", parentId = id, pinned = false, updatedAt = System.currentTimeMillis())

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
