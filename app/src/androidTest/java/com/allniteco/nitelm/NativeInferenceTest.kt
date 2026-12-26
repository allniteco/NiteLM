package com.allniteco.nitelm

import android.content.ContextWrapper
import android.net.Uri
import android.os.Debug
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.allniteco.nitelm.core.GenerationEvent
import com.allniteco.nitelm.core.GenerationRequest
import com.allniteco.nitelm.core.InferenceMetrics
import com.allniteco.nitelm.core.Message
import com.allniteco.nitelm.core.Mode
import com.allniteco.nitelm.core.ModelRepository
import com.allniteco.nitelm.core.ModelSelection
import com.allniteco.nitelm.core.NativeEngine
import com.allniteco.nitelm.core.Preferences
import com.allniteco.nitelm.core.RuntimeState
import com.allniteco.nitelm.core.tunedFor
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class NativeInferenceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext

    @Test fun nativeLibraryInitializesAndRejectsAnInvalidModel() = runBlocking {
        val file = File.createTempFile("nitelm-invalid-", ".gguf", target.cacheDir)
        val engine = NativeEngine(target)
        try {
            file.writeText("invalid weights")
            val failure = runCatching { engine.load(file, false, 512) }.exceptionOrNull()
            assertTrue("Expected JNI to reject invalid weights: $failure",
                failure is java.io.IOException && failure.message == "The model could not be loaded with a supported chat template")
        } finally {
            engine.shutdown()
            file.delete()
        }
        Unit
    }
    @Test fun rejectedImportsLeaveNoPrivateModel() = runBlocking {
        val root = File(target.cacheDir, "phase2-rejections-${SystemClock.elapsedRealtime()}").apply { mkdirs() }
        val isolated = object : ContextWrapper(target) { override fun getFilesDir(): File = root }
        val repository = ModelRepository(isolated)
        fun header(architecture: String): ByteArray {
            val key = "general.architecture".encodeToByteArray()
            val value = architecture.encodeToByteArray()
            return java.nio.ByteBuffer.allocate(44 + key.size + value.size)
                .order(java.nio.ByteOrder.LITTLE_ENDIAN)
                .put(byteArrayOf(71, 71, 85, 70)).putInt(3).putLong(1).putLong(1)
                .putLong(key.size.toLong()).put(key).putInt(8)
                .putLong(value.size.toLong()).put(value).array()
        }
        val source = File(root, "selected.gguf")
        suspend fun reject(bytes: ByteArray, name: String, size: Long = bytes.size.toLong(),
            progress: (Long) -> Unit = {}) {
            source.writeBytes(bytes)
            val attempt = runCatching {
                repository.import(ModelSelection(Uri.fromFile(source), name, size), progress) {
                    throw java.io.IOException("Incomplete tensor table")
                }
            }
            assertTrue(attempt.isFailure)
            assertFalse(File(root, "models/import.part").exists())
            assertTrue(repository.installed().isEmpty())
            assertFalse(File(root, "escape.gguf").exists())
        }
        try {
            reject(byteArrayOf(71, 71, 85, 70), "truncated.gguf")
            reject(header("unrecognized"), "unsupported.gguf")
            reject(header("qwen35"), "../escape.gguf")
            reject(header("qwen35"), ModelRepository.REFERENCE_NAME)
            reject(header("qwen35"), "Qwen3.5-2B-Q4_K_M.gguf")
            reject(header("qwen35"), "oversized.gguf", size = Long.MAX_VALUE)
            reject(header("qwen35") + ByteArray(1024 * 1024), "cancelled.gguf",
                progress = { throw kotlinx.coroutines.CancellationException("Cancelled by fixture") })
        } finally {
            root.deleteRecursively()
        }
        Unit
    }
    /**
     * Calm settings make small models go round in circles, most of all outside English: at temperature .3 without a presence
     * penalty the 0.8B model did so in 4 of 30 of these answers and 5 of 16 long ones, with a penalty of 1 in 1 and 0 (PC, 2026-12-26).
     */
    @Test fun calmAnswersDoNotGetStuck() = runBlocking {
        val model = installedModel()
        assumeTrue("Install a model first", model != null)
        val repeating = Regex("""(?<!\S)(\S+(?: \S+){0,11}?)(?: \1){4,}\S*$""")
        val engine = NativeEngine(target)
        val stuck = mutableListOf<String>()
        try {
            assertTrue(engine.load(model!!, true, 2048))
            for (question in listOf("তোমার পেছনে কার কাজ আছে?", "ভালো ঘুমের জন্য তিনটি পরামর্শ দাও।", "একটি ছোট গল্প লেখো।",
                "भारत की राजधानी क्या है? उसके बारे में बताओ।", "Write a poem about rain with four verses.")) for (seed in 1..2) {
                engine.arm()
                val answer = StringBuilder()
                engine.generate(GenerationRequest(question, Mode.Adaptive, listOf(Message(user = true, text = question)),
                    Preferences(threads = 4, outputTokens = 300, seed = seed).tunedFor("qwen35"), model = "Qwen3.5-0.8B")).collect {
                    if (it is GenerationEvent.Delta) answer.append(it.text)
                }
                val text = answer.trim().replace(Regex("\\s+"), " ")
                android.util.Log.i("NiteStuck", "$seed $question -> $text")
                if (repeating.containsMatchIn(text)) stuck += "$seed $question -> …${text.takeLast(120)}"
            }
        } finally {
            engine.shutdown()
        }
        assertTrue(stuck.joinToString("\n"), stuck.size <= 1)
    }
    @Test fun realModelLifecycle() = runBlocking {
        val source = File(target.filesDir, "phase2-fixture.gguf")
        assumeTrue("Stage the pinned GGUF in files/phase2-fixture.gguf", source.isFile)
        val root = File(target.cacheDir, "phase2-run-${SystemClock.elapsedRealtime()}").apply { mkdirs() }
        val isolated = object : ContextWrapper(target) { override fun getFilesDir(): File = root }
        val repository = ModelRepository(isolated)
        val engine = NativeEngine(target)
        val result = JSONObject()
        val runs = JSONArray()
        try {
            assertTrue(repository.installed().isEmpty())
            val malformed = File(root, "invalid.gguf").apply { writeText("invalid") }
            val invalid = runCatching { repository.import(ModelSelection(Uri.fromFile(malformed), malformed.name, malformed.length()), {}) {} }
            assertTrue(invalid.isFailure)
            assertTrue(repository.installed().isEmpty())
            val selection = ModelSelection(Uri.fromFile(source), ModelRepository.REFERENCE_NAME, source.length())
            val importStarted = SystemClock.elapsedRealtime()
            val model = repository.import(selection, {}) { assertTrue(engine.load(it, false, 2048)) }
            result.put("importMs", SystemClock.elapsedRealtime() - importStarted)
            assertTrue(model.referenceArtifact)
            assertEquals(listOf(model), ModelRepository(isolated).installed())
            assertTrue(runCatching { repository.import(selection, {}) { fail("Duplicate reached native validation") } }.isFailure)

            val before = Debug.getPss()
            val loadStarted = SystemClock.elapsedRealtime()
            assertTrue(engine.load(repository.file(model), true, 2048))
            result.put("loadMs", SystemClock.elapsedRealtime() - loadStarted)
            result.put("beforeLoadPssKiB", before)
            result.put("loadedPssKiB", Debug.getPss())
            val preferences = Preferences(outputTokens = 64, temperature = 0f, seed = 42)
            suspend fun request(turns: List<Message>, cancelPhase: RuntimeState? = null, cancelOnDelta: Boolean = false, outputLimit: Int = 64, threads: Int = 2): String {
                engine.arm()
                val text = StringBuilder()
                var metrics: InferenceMetrics? = null
                var completed = false
                var cancelAt = 0L
                val last = turns.last().text
                engine.generate(GenerationRequest(last, Mode.Adaptive, turns, preferences.copy(outputTokens = outputLimit, threads = threads))).collect { event ->
                    when (event) {
                        is GenerationEvent.Phase -> if (event.state == cancelPhase) {
                            delay(180)
                            cancelAt = SystemClock.elapsedRealtime()
                            engine.cancel()
                        }
                        is GenerationEvent.Delta -> {
                            text.append(event.text)
                            if (cancelOnDelta && cancelAt == 0L) {
                                cancelAt = SystemClock.elapsedRealtime()
                                engine.cancel()
                            }
                        }
                        is GenerationEvent.Metrics -> metrics = event.value
                        GenerationEvent.Completed -> completed = true
                        else -> Unit
                    }
                }
                val row = JSONObject().put("prompt", last).put("output", text.toString()).put("completed", completed)
                if (cancelAt > 0) row.put("cancelMs", SystemClock.elapsedRealtime() - cancelAt)
                metrics?.let {
                    row.put("promptTokens", it.promptTokens).put("generatedTokens", it.generatedTokens)
                        .put("evaluationMs", it.evaluationMs).put("firstTokenMs", it.firstTokenMs)
                        .put("totalMs", it.totalMs)
                }
                val memory = Runtime.getRuntime()
                row.put("sampledPssKiB", Debug.getPss())
                    .put("nativeHeapAllocatedBytes", Debug.getNativeHeapAllocatedSize())
                    .put("managedHeapUsedBytes", memory.totalMemory() - memory.freeMemory())
                    .put("threads", threads)
                    .put("outputLimit", outputLimit)
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    val power = target.getSystemService(android.os.PowerManager::class.java)
                    row.put("thermalStatus", power.currentThermalStatus)
                }
                runs.put(row)
                if (cancelAt == 0L) {
                    assertTrue("Generation did not complete", completed)
                    assertTrue("Generation did not return text", text.isNotBlank())
                    assertTrue("Invalid UTF-8 replacement character", '\uFFFD' !in text)
                } else assertFalse("Cancelled generation reported completion", completed)
                return text.toString()
            }

            val turns = listOf(Message(user = true, text = "My favorite color is indigo. Acknowledge in one short sentence."))
            val first = request(turns)
            request(turns + Message(user = false, text = first) + Message(user = true, text = "What is my favorite color?"))
            for (prompt in listOf(
                "What is 7 plus 5? Answer with a number.",
                "Write one sentence about a moonlit river.",
                "Summarize in six words: The train was delayed because heavy rain flooded the tracks.",
                "Write a Kotlin function that returns the square of an integer.",
                "বাংলায় সংক্ষেপে বলো, আকাশ কেন নীল? 🌙",
                "What is the name of my dog? Say if you do not know."
            )) request(listOf(Message(user = true, text = prompt)))
            request(listOf(Message(user = true, text = "Repeat the numbers from one to fifty.")), cancelOnDelta = true)
            request(listOf(Message(user = true, text = "Summarize: " + "The river flows south. ".repeat(50))), cancelPhase = RuntimeState.Evaluating)
            request(listOf(Message(user = true, text = "Reply with only the word OK.")))
            val recall = listOf(Message(user = true, text = "The project code is MARBLE. Respond with only OK."),
                Message(user = false, text = "OK"))
            request(recall + Message(user = true, text = "Repeat the project code I gave you."))
            request(listOf(Message(user = true, text = "What project code did I give you? If you don't know, reply UNKNOWN.")))
            for (threads in listOf(2, 3, 4)) {
                request(listOf(Message(user = true, text = "Write five numbered sentences about a river.")),
                    outputLimit = 64, threads = threads)
            }
            if (InstrumentationRegistry.getArguments().getString("stress") == "true") {
                val stress = JSONObject()
                result.put("stress", stress)
                repeat(100) { index ->
                    request(listOf(Message(user = true, text = "Write the number ${index + 1}.")), outputLimit = 32)
                    stress.put("generationsCompleted", index + 1)
                }
                repeat(20) { index ->
                    request(turns + Message(user = false, text = first) + Message(user = true, text = "What color did I tell you?"), outputLimit = 32)
                    stress.put("multiTurnCompleted", index + 1)
                }
                repeat(20) { index ->
                    request(listOf(Message(user = true, text = "Count from one to twenty.")), cancelOnDelta = true)
                    stress.put("cancellationsCompleted", index + 1)
                }
                repeat(10) { index ->
                    engine.unload()
                    engine.arm()
                    assertTrue(engine.load(repository.file(model), true, 2048))
                    stress.put("reloadsCompleted", index + 1)
                }
            }
            engine.unload()
            result.put("afterUnloadPssKiB", Debug.getPss())
            File("/proc/self/status").useLines { lines ->
                lines.firstOrNull { it.startsWith("VmHWM:") }?.let { result.put("processPeakRss", it.substringAfter(':').trim()) }
            }
            repository.remove(model)
            assertTrue(repository.installed().isEmpty())
        } finally {
            engine.shutdown()
            root.deleteRecursively()
            File(target.filesDir, "phase2-benchmark.json").writeText(result.put("runs", runs).toString(2))
        }
        Unit
    }
}
