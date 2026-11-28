package com.allniteco.nitelm.core

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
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
    external fun prepare(handle: Long, messages: Array<ByteArray>, context: Int, limit: Int, threads: Int,
        temperature: Float, topP: Float, presencePenalty: Float, topK: Int, seed: Int): Int
    external fun next(handle: Long): ByteArray?
    external fun end(handle: Long)
}

class NativeEngine(context: Context) : IntelligenceEngine {
    private val activity = context.getSystemService(ActivityManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)
    private val operations = Mutex()
    private val ownership = Any()
    private var handle = 0L
    private var cancelled = false
    private var closed = false
    override val isDemo = false

    private fun memoryCheck(bytes: Long, context: Int) {
        val info = ActivityManager.MemoryInfo()
        activity.getMemoryInfo(info)
        val reserve = 256L * 1024 * 1024 + context * 128L * 1024
        if (info.lowMemory || info.availMem - reserve < bytes) throw InferenceRestricted(RuntimeState.ResourceLimited)
    }

    fun heatCheck() {
        if (Build.VERSION.SDK_INT >= 29 && power.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE)
            throw InferenceRestricted(RuntimeState.ThermalRestricted)
    }

    fun arm() = synchronized(ownership) {
        check(!closed)
        cancelled = false
        if (handle != 0L) NativeBridge.resetCancellation(handle)
    }

    fun cancel() = synchronized(ownership) {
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
            memoryCheck(file.length(), contextSize)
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

    suspend fun shutdown() = withContext(Dispatchers.IO) {
        operations.withLock {
            synchronized(ownership) { closed = true }
            destroy()
        }
    }

    override fun generate(request: GenerationRequest) = flow {
        operations.withLock {
            val id = synchronized(ownership) { handle }
            if (id == 0L) throw IOException("Activate a model before sending a message")
            val p = request.configuration
            require(p.context in 512..8192 && p.outputTokens in 32 until p.context &&
                p.temperature in 0f..2f && p.topP in 0.1f..1f && p.presencePenalty in 0f..2f && p.threads in 1..8 && p.topK in 1..100) {
                "Choose inference settings with a smaller output limit than the context length"
            }
            heatCheck()
            memoryCheck(0, p.context)
            if (cancelled()) return@withLock
            val start = SystemClock.elapsedRealtime()
            emit(GenerationEvent.Phase(RuntimeState.Preparing))
            val history = request.conversation.filterNot { it.demo }
            val relevant = if (p.useChatContext) history.takeLast(128).dropWhile { !it.user }
                else history.takeLast(1)
            val messages = relevant
                .mapIndexed { index, message ->
                    val role = if (message.user) "u" else "a"
                    val content = if (message.user && index == relevant.lastIndex && p.customInstructions.isNotBlank()) {
                        "Response preferences:\n${p.customInstructions.trim()}\n\nCurrent request:\n${message.text}"
                    } else message.text
                    (role + content).encodeToByteArray()
                }.toTypedArray()
            val cpuCount = Runtime.getRuntime().availableProcessors()
            val threads = p.threads.coerceAtMost(if (power.isPowerSaveMode) minOf(cpuCount, 2) else cpuCount)
            try {
                emit(GenerationEvent.Phase(RuntimeState.Evaluating))
                val promptTokens = NativeBridge.prepare(id, messages, p.context, p.outputTokens, threads,
                    p.temperature, p.topP, p.presencePenalty, p.topK, p.seed)
                val evaluated = SystemClock.elapsedRealtime()
                if (cancelled()) return@withLock
                emit(GenerationEvent.Phase(RuntimeState.Generating))
                val decoder = Utf8Stream()
                val pending = StringBuilder()
                var tokens = 0
                var first: Long? = null
                var flushed = evaluated
                var restriction: InferenceRestricted? = null
                while (!cancelled()) {
                    try { heatCheck() } catch (error: InferenceRestricted) {
                        restriction = error
                        break
                    }
                    val piece = NativeBridge.next(id) ?: break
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
                if (!cancelled()) emit(GenerationEvent.Completed)
            } finally {
                NativeBridge.end(id)
            }
        }
    }.flowOn(Dispatchers.Default)
}

internal class Utf8Stream {
    private val decoder = Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPLACE)
        .onUnmappableCharacter(CodingErrorAction.REPLACE)
    private var tail = ByteArray(0)

    fun append(bytes: ByteArray, end: Boolean = false): String {
        val source = ByteBuffer.wrap(tail + bytes)
        val chars = CharBuffer.allocate(source.remaining() + 4)
        decoder.decode(source, chars, end)
        if (end) decoder.flush(chars)
        tail = ByteArray(source.remaining()).also { source.get(it) }
        return chars.flip().toString()
    }
}
