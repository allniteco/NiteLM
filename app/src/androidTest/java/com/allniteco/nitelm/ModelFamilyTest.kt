package com.allniteco.nitelm

import android.content.ContextWrapper
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.allniteco.nitelm.core.*
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Every GGUF file staged in files/family goes the way a person's own file does: import, header, load, then two turns of chat. */
@RunWith(AndroidJUnit4::class)
class ModelFamilyTest {
    @Test fun stagedModelsImportLoadAndAnswer() = runBlocking {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val files = File(target.filesDir, "family").listFiles { f -> f.extension == "gguf" }.orEmpty().sorted()
        assumeTrue("Stage GGUF files in files/family", files.isNotEmpty())
        val failures = files.mapNotNull { source ->
            val root = File(target.cacheDir, "family-${SystemClock.elapsedRealtime()}").apply { mkdirs() }
            val repository = ModelRepository(object : ContextWrapper(target) { override fun getFilesDir(): File = root })
            val engine = NativeEngine(target)
            suspend fun ask(turns: List<Message>): String {
                engine.arm()
                val text = StringBuilder()
                engine.generate(GenerationRequest(turns.last().text, Mode.Adaptive, turns, Preferences(outputTokens = 48, temperature = 0f, seed = 7, threads = 4)))
                    .collect { if (it is GenerationEvent.Delta) text.append(it.text) }
                return text.toString().trim()
            }
            val outcome = runCatching {
                val model = repository.import(ModelSelection(Uri.fromFile(source), source.name, source.length()), {}) { engine.load(it, false, 2048) }
                check(engine.load(repository.file(model), true, 2048)) { "did not load" }
                val first = listOf(Message(user = true, text = "What is the capital of France? Answer in one short sentence."))
                val one = ask(first)
                val two = ask(first + Message(user = false, text = one) + Message(user = true, text = "And of Japan?"))
                check(one.isNotBlank() && two.isNotBlank()) { "empty answer" }
                check('\uFFFD' !in one + two) { "broken characters" }
                check(listOf("<|", "|>", "<start_of", "<end_of", "[INST]", "</s>").none { it in one + two }) { "chat marks in the answer: $one | $two" }
                "${model.name} | ${model.architecture} | ${model.label} | $one | $two"
            }
            engine.shutdown()
            root.deleteRecursively()
            Log.i("ModelFamily", (outcome.getOrNull()?.let { "OK   $it" } ?: "FAIL ${source.name} | ${outcome.exceptionOrNull()?.message}").replace('\n', ' '))
            outcome.exceptionOrNull()?.let { "${source.name}: ${it.message}" }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }
}
