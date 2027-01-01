package com.allniteco.nitelm.core

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction

class InferenceRestricted(val state: RuntimeState) : IOException(state.label)

internal object NativeBridge {
    init { System.loadLibrary("nitelm_native") }

    external fun create(): Long
    external fun destroy(handle: Long)
    external fun cancel(handle: Long)
    external fun resetCancellation(handle: Long)
    external fun load(handle: Long, path: ByteArray): Boolean
    /** With [ahead] nothing is read yet: [readAhead] reads up to where the latest message's text begins, a batch at a time. */
    external fun prepare(handle: Long, messages: Array<ByteArray>, context: Int, limit: Int, threads: Int,
        temperature: Float, topP: Float, presencePenalty: Float, topK: Int, seed: Int, continuing: Boolean, thinking: Boolean,
        eyes: ByteArray?, pictures: Array<ByteArray>?, pictureTokens: Int, ahead: Boolean = false): Int
    external fun readAhead(handle: Long): Boolean
    external fun outputLimit(handle: Long): Int
    external fun next(handle: Long): ByteArray?
    external fun end(handle: Long, keepContext: Boolean)
    external fun setThreads(handle: Long, threads: Int)
    external fun setTrace(handle: Long, on: Boolean)
    external fun traced(handle: Long): FloatArray
    external fun setSplits(handle: Long, splits: IntArray)
    external fun checkpointTokens(handle: Long): Int
}

class NativeEngine(context: Context) : IntelligenceEngine {
    private val activity = context.getSystemService(ActivityManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)
    private val operations = Mutex()
    private val ownership = Any()
    private var handle = 0L
    private var cancelled = false
    private var closed = false
    /** What [readAhead] reads is still wanted; anything else the engine is asked to do comes first. */
    @Volatile private var ahead = false
    override val isDemo = false

    private fun hardware(thermal: Int): InferenceHardware {
        val info = ActivityManager.MemoryInfo()
        activity.getMemoryInfo(info)
        return InferenceHardware(info.availMem, info.totalMem, Runtime.getRuntime().availableProcessors(),
            info.lowMemory, activity.isLowRamDevice, power.isPowerSaveMode, thermal >= PowerManager.THERMAL_STATUS_MODERATE)
    }

    private fun thermalStatus(): Int =
        if (Build.VERSION.SDK_INT >= 29) power.currentThermalStatus else PowerManager.THERMAL_STATUS_NONE

    private fun checkHeat(status: Int) {
        if (status >= PowerManager.THERMAL_STATUS_SEVERE)
            throw InferenceRestricted(RuntimeState.ThermalRestricted)
    }

    fun heatCheck() = checkHeat(thermalStatus())

    fun arm() = synchronized(ownership) {
        check(!closed)
        ahead = false
        cancelled = false
        if (handle != 0L) NativeBridge.resetCancellation(handle)
    }

    fun cancel() = synchronized(ownership) {
        ahead = false
        cancelled = true
        if (handle != 0L) NativeBridge.cancel(handle)
    }

    private fun cancelled() = synchronized(ownership) { cancelled }

    private fun destroy() = synchronized(ownership) {
        if (handle != 0L) NativeBridge.destroy(handle)
        handle = 0
    }

    private fun create(): Long = synchronized(ownership) {
        check(!closed)
        if (cancelled) return 0
        if (Build.SUPPORTED_ABIS.none { it == "arm64-v8a" || it == "x86_64" })
            throw IOException("The CPU runtime requires ARM64 or an x86-64 development device")
        NativeBridge.create().also { handle = it }
    }

    suspend fun load(file: File, retain: Boolean, contextSize: Int): Boolean = withContext(Dispatchers.IO) {
        operations.withLock {
            heatCheck()
            hardware(thermalStatus()).budget(contextSize, 32, 1, loadingBytes = file.length())
            destroy()
            var loaded = false
            try {
                val id = create()
                loaded = id != 0L && NativeBridge.load(id, file.absolutePath.encodeToByteArray()) && !cancelled()
                loaded
            } finally {
                if (!retain || !loaded) destroy()
            }
        }
    }

    suspend fun unload() = withContext(Dispatchers.IO) { operations.withLock { destroy() } }

    /** Tests only: record each generated token's id, top logit and lead over the runner-up (see [traced]). */
    internal fun trace(on: Boolean) = synchronized(ownership) { if (handle != 0L) NativeBridge.setTrace(handle, on) }

    /** Tests only: the latest answer's tokens as (id, top logit, lead) triples. */
    internal fun traced(): FloatArray = synchronized(ownership) { if (handle != 0L) NativeBridge.traced(handle) else FloatArray(0) }

    /** Tests only: prompt reading also starts a new batch at each of [splits], to reproduce another run's batches. */
    internal fun checkpointTokens(): Int = synchronized(ownership) { if (handle != 0L) NativeBridge.checkpointTokens(handle) else 0 }

    internal fun splits(vararg splits: Int) = synchronized(ownership) { if (handle != 0L) NativeBridge.setSplits(handle, splits) }

    suspend fun releaseContext() = withContext(Dispatchers.IO) {
        ahead = false
        operations.withLock {
            val id = synchronized(ownership) { handle }
            if (id != 0L) NativeBridge.end(id, false)
        }
    }

    /**
     * Reads the conversation of [request] up to where the next question goes, so that only the question is left to read
     * once it is sent. A new request takes over after the batch being read, and what was read until then still counts.
     * Nothing is read when the phone would not keep it.
     */
    suspend fun readAhead(request: GenerationRequest) {
        arm()
        ahead = true
        withContext(Dispatchers.IO) {
            operations.withLock {
                val job = currentCoroutineContext()
                val id = synchronized(ownership) { handle }
                val p = request.mode.limits(request.configuration, request.files)
                val heat = thermalStatus()
                if (!ahead || id == 0L || heat >= PowerManager.THERMAL_STATUS_MODERATE) return@withLock
                val budget = hardware(heat).budget(p.context, answerRoom(request, p), p.threads)
                // A chat with a picture is kept up to the picture by itself.
                if (!budget.keepContext || (request.eyes != null && request.conversation.any { m -> m.files.any { it.picture } })) return@withLock
                val history = inferenceHistory(request.conversation + Message(user = true, text = "?"), p.useChatContext, budget.context)
                val messages = (listOf(instructions(request)) + history.map { (if (it.user) "u" else "a") + it.asked + unseen(it) })
                    .map { it.encodeToByteArray() }.toTypedArray()
                try {
                    belowUi {
                        val left = NativeBridge.prepare(id, messages, budget.context, budget.output, budget.threads,
                            0f, 1f, 0f, 1, 0, continuing = false, thinking = false, eyes = null, pictures = null, pictureTokens = 0, ahead = true)
                        if (left > 0) while (ahead && job.isActive && NativeBridge.readAhead(id)) Unit
                    }
                } finally {
                    NativeBridge.end(id, true)
                }
            }
        }
    }

    private fun instructions(request: GenerationRequest) = "s$IDENTITY${request.style?.let { "\n\n$it" }.orEmpty()}"

    // Said plainly, or a model describes a picture it was never given.
    private fun unseen(message: Message) = if (message.files.any { it.picture }) "\n[A picture came with this message. You cannot see it now.]" else ""

    private fun reasons(request: GenerationRequest) = request.thinking && !request.continuing && (request.mode != Mode.Lite || request.alwaysThinks)

    /** The most tokens the answer may take. */
    private fun answerRoom(request: GenerationRequest, p: Preferences) = when {
        // It cannot be asked again without reasoning, so it gets room to finish.
        reasons(request) && request.alwaysThinks -> maxOf(p.outputTokens, p.context / 2)
        reasons(request) -> minOf(p.outputTokens, THINKING_TOKENS)
        else -> p.outputTokens
    }

    suspend fun shutdown() = withContext(Dispatchers.IO) {
        operations.withLock {
            synchronized(ownership) { closed = true }
            destroy()
        }
    }

    override fun generate(request: GenerationRequest) = flow {
        // "Who are you?" always gets NiteLM's own answer, whichever model is loaded.
        // Alarms and the like are the phone's to set: the chat shows a button beside this answer.
        if (!request.continuing) (identityAnswer(request.prompt, request.model) ?: phoneAnswer(request.prompt, off = request.off) ?: fileAnswer(request.prompt))?.let { answer ->
            emit(GenerationEvent.Phase(RuntimeState.Generating))
            emit(GenerationEvent.Delta(answer))
            emit(GenerationEvent.Completed)
            return@flow
        }
        operations.withLock {
            val id = synchronized(ownership) { handle }
            if (id == 0L) throw IOException("Activate a model before sending a message")
            val p = request.mode.limits(request.configuration, request.files)
            require(p.context in 512..8192 && p.outputTokens in 32 until p.context &&
                p.temperature in 0f..2f && p.topP in 0.1f..1f && p.presencePenalty in 0f..2f && p.threads in 1..8 && p.topK in 1..100) {
                "Choose inference settings with a smaller output limit than the context length"
            }
            val initialHeat = thermalStatus()
            checkHeat(initialHeat)
            // Reasoning is kept short (about half a minute on a phone CPU); if it runs out before it concludes, the
            // view model asks again without reasoning, and a long answer is carried on as usual.
            val thinking = reasons(request)
            val output = answerRoom(request, p)
            // The latest message with pictures is shown to the model again with every question that follows it.
            val shown = if (request.eyes == null) -1 else request.conversation.indexOfLast { m -> m.user && m.files.any { it.picture } }
            val sent = request.conversation.getOrNull(shown)?.files.orEmpty().filter { it.picture }.mapNotNull { request.picture(it.id) }.take(MOST_PICTURES)
            val budget = hardware(initialHeat).budget(p.context, output, p.threads, loadingBytes = if (sent.isEmpty()) 0 else request.eyes!!.length())
            if (cancelled()) return@withLock
            val start = SystemClock.elapsedRealtime()
            emit(GenerationEvent.Phase(RuntimeState.Preparing))
            val relevant = inferenceHistory(request.conversation, p.useChatContext, budget.context)
            val inputUser = relevant.indexOfLast { it.user }
            val pictures = if (relevant.any { it.id == request.conversation.getOrNull(shown)?.id }) sent else emptyList()
            // Leaves room for NiteLM's own instructions, and a third of the rest for the conversation so far.
            // As much with reasoning as without: the same words are read if it has to be asked again.
            val room = (budget.context - (if (thinking) maxOf(budget.output, p.outputTokens) else budget.output) - tokens(request.prompt) - 320 - tokens(request.style.orEmpty()) - pictures.size * pictureTokens(pictures.size)) * 2 / 3
            val preface = if (room > 0) request.preface?.invoke(room) else null
            val messages = relevant
                .mapIndexed { index, message ->
                    val shows = pictures.isNotEmpty() && message.id == request.conversation[shown].id
                    val role = if (shows) "p" else if (message.user) "u" else "a"
                    val unseen = if (shows) "" else unseen(message)
                    val facts = if (index == inputUser) identityFacts(message.asked, request.model) else null
                    val content = if (message.user && index == inputUser && (p.customInstructions.isNotBlank() || p.localName.isNotBlank() || preface != null || facts != null)) {
                        buildString {
                        if (p.localName.isNotBlank()) append("Preferred name: ").appendLine(p.localName)
                        if (p.customInstructions.isNotBlank()) append("Response preferences: ").appendLine(p.customInstructions)
                        if (preface != null) appendLine(preface)
                        if (facts != null) appendLine(facts)
                        append("\nCurrent request:\n").append(message.asked).append(unseen)
                    }
                    } else if (request.continuing && index == relevant.lastIndex && !message.user) {
                        // A long reply is continued from its tail, so it never outgrows the context window.
                        message.text.takeLast(budget.context * 3 / 2).let { if (it.firstOrNull()?.isLowSurrogate() == true) it.drop(1) else it }
                    } else message.asked + unseen
                    (role + content).encodeToByteArray()
                }.let { listOf(instructions(request).encodeToByteArray()) + it }
                .toTypedArray()
            var keepContext = false
            try {
                emit(GenerationEvent.Phase(RuntimeState.Evaluating))
                val promptTokens = belowUi { NativeBridge.prepare(id, messages, budget.context, budget.output, budget.threads,
                    p.temperature, p.topP, p.presencePenalty, p.topK, p.seed, request.continuing, thinking,
                    request.eyes?.absolutePath?.encodeToByteArray(), pictures.takeIf { it.isNotEmpty() }?.map { it.absolutePath.encodeToByteArray() }?.toTypedArray(),
                    pictureTokens(pictures.size)) }
                val evaluated = SystemClock.elapsedRealtime()
                if (cancelled()) return@withLock
                emit(GenerationEvent.Phase(RuntimeState.Generating))
                val decoder = Utf8Stream()
                val pending = StringBuilder()
                var tokens = 0
                var first: Long? = null
                var flushed = evaluated
                var nextResourceCheck = evaluated
                var nextMemoryCheck = evaluated + 2_000
                val memory = ActivityManager.MemoryInfo()
                var threads = budget.threads
                var restriction: InferenceRestricted? = null
                while (!cancelled()) {
                    val checkTime = SystemClock.elapsedRealtime()
                    if (checkTime >= nextResourceCheck) {
                        val thermal = thermalStatus()
                        try { checkHeat(thermal) } catch (error: InferenceRestricted) {
                            restriction = error
                            break
                        }
                        if (threads > 2 && (thermal >= PowerManager.THERMAL_STATUS_MODERATE || power.isPowerSaveMode)) {
                            threads = 2
                            NativeBridge.setThreads(id, threads)
                        }
                        nextResourceCheck = checkTime + 500
                    }
                    if (checkTime >= nextMemoryCheck) {
                        activity.getMemoryInfo(memory)
                        if (memory.lowMemory || memory.availMem < (128L shl 20)) {
                            restriction = InferenceRestricted(RuntimeState.ResourceLimited)
                            break
                        }
                        nextMemoryCheck = checkTime + 2_000
                    }
                    val piece = belowUi { NativeBridge.next(id) } ?: break
                    val now = SystemClock.elapsedRealtime()
                    if (first == null) first = now - start
                    tokens++
                    pending.append(decoder.append(piece))
                    if ((tokens == 1 || now - flushed >= 32) && pending.isNotEmpty()) {
                        emit(GenerationEvent.Delta(pending.toString()))
                        pending.clear()
                        flushed = now
                    }
                }
                pending.append(decoder.append(ByteArray(0), end = !cancelled() && restriction == null))
                if (pending.isNotEmpty()) emit(GenerationEvent.Delta(pending.toString()))
                emit(GenerationEvent.Metrics(InferenceMetrics(promptTokens, tokens, evaluated - start, first,
                    SystemClock.elapsedRealtime() - start)))
                restriction?.let { throw it }
                // Kept after an interruption too (a spoken turn talked over): the next prompt reuses what was read.
                keepContext = budget.keepContext && thermalStatus() < PowerManager.THERMAL_STATUS_MODERATE &&
                    !power.isPowerSaveMode
                if (!cancelled()) {
                    if (tokens >= NativeBridge.outputLimit(id)) emit(GenerationEvent.OutputLimit)
                    emit(GenerationEvent.Completed)
                }
            } finally {
                NativeBridge.end(id, keepContext)
            }
        }
    }.flowOn(Dispatchers.Default)
}

private const val THINKING_TOKENS = 384

// A little below normal: when a phone is short on CPU (low battery, heat) the interface is scheduled first and never
// freezes while a model works. ggml's worker threads are started from these calls and inherit the same priority.
private const val INFERENCE_PRIORITY = android.os.Process.THREAD_PRIORITY_DEFAULT + 4 * android.os.Process.THREAD_PRIORITY_LESS_FAVORABLE

private inline fun <T> belowUi(block: () -> T): T {
    val before = android.os.Process.getThreadPriority(android.os.Process.myTid())
    android.os.Process.setThreadPriority(INFERENCE_PRIORITY)
    try { return block() } finally { android.os.Process.setThreadPriority(before) }
}

internal class Utf8Stream {
    private val decoder = Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPLACE)
        .onUnmappableCharacter(CodingErrorAction.REPLACE)
    private var source = ByteBuffer.allocate(128)
    private var chars = CharBuffer.allocate(132)

    fun append(bytes: ByteArray, end: Boolean = false): String {
        val required = source.position() + bytes.size
        if (required > source.capacity()) {
            source.flip()
            source = ByteBuffer.allocate(required).put(source)
            chars = CharBuffer.allocate(required + 4)
        }
        source.put(bytes).flip()
        chars.clear()
        decoder.decode(source, chars, end)
        if (end) decoder.flush(chars)
        source.compact()
        return chars.flip().toString()
    }
}
