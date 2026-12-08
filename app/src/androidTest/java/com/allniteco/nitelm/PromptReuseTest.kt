package com.allniteco.nitelm

import android.os.PowerManager
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.allniteco.nitelm.core.GenerationEvent
import com.allniteco.nitelm.core.GenerationRequest
import com.allniteco.nitelm.core.Message
import com.allniteco.nitelm.core.Mode
import com.allniteco.nitelm.core.NativeEngine
import com.allniteco.nitelm.core.Preferences
import com.allniteco.nitelm.core.liveStyle
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A conversation answered with the model's memory kept between turns reads only what changed, and says what it says
 * when every turn starts from scratch. Greedy decoding; uses the smallest installed model. Logs to NiteReuse.
 */
@RunWith(AndroidJUnit4::class)
class PromptReuseTest {
    private val target = InstrumentationRegistry.getInstrumentation().targetContext
    private val questions = listOf("What is the tallest mountain in the world?", "How high is it?",
        "Who first climbed it?", "Which country is it in?")

    @Test fun reusedMemoryGivesTheSameAnswersFaster() = runBlocking {
        val model = File(target.filesDir, "models").listFiles().orEmpty().filter { it.extension == "gguf" }.minByOrNull { it.length() }
        assumeTrue(model != null)
        // A warm phone does not keep the model's memory between turns (by design), so there is nothing to measure.
        assumeTrue("phone too warm", target.getSystemService(PowerManager::class.java).currentThermalStatus < PowerManager.THERMAL_STATUS_MODERATE)
        val engine = NativeEngine(target)
        try {
            assertTrue(engine.load(model!!, true, 2048))
            val fresh = converse(engine, reuse = false)
            // The same conversation: the fresh run's answers are its history, so every prompt is identical.
            val reused = converse(engine, reuse = true, script = fresh.map { it.first })
            fresh.zip(reused).forEachIndexed { turn, (a, b) ->
                Log.i(TAG, "turn $turn: fresh ${a.second} ms, reused ${b.second} ms to read the prompt")
            }
            // CPU maths is not bit-for-bit repeatable (more so when heat lowers the thread count), so near-tie words can
            // differ even between two fresh runs, here from about the 20th word; memory read wrongly derails an answer
            // from its first words.
            assertEquals(fresh.map { opening(it.first) }, reused.map { opening(it.first) })
            // From the third turn on, the history up to the previous request comes from memory.
            assertTrue("no speed-up: fresh $fresh reused $reused",
                reused.drop(2).sumOf { it.second } * 4 < fresh.drop(2).sumOf { it.second } * 3)
        } finally {
            engine.shutdown()
        }
    }

    /** Each answer and how long its prompt took to read. */
    private suspend fun converse(engine: NativeEngine, reuse: Boolean, script: List<String>? = null): List<Pair<String, Long>> {
        engine.releaseContext()
        val prefs = Preferences(context = 2048, outputTokens = 48, threads = 4, temperature = 0f, customInstructions = liveStyle(false))
        val history = mutableListOf<Message>()
        return questions.mapIndexed { turn, question ->
            if (!reuse) engine.releaseContext()
            history += Message(user = true, text = question)
            engine.arm()
            val text = StringBuilder()
            var readMs = -1L
            engine.generate(GenerationRequest(question, Mode.Adaptive, history.toList(), prefs, thinking = false)).collect { event ->
                if (event is GenerationEvent.Delta) text.append(event.text)
                if (event is GenerationEvent.Metrics) readMs = event.value.evaluationMs
            }
            history += Message(user = false, text = script?.get(turn) ?: text.toString())
            Log.i(TAG, "${if (reuse) "reused" else "fresh"}: $question -> $text")
            text.toString() to readMs
        }
    }

    private fun opening(text: String) = text.split(Regex("""\s+""")).take(12).joinToString(" ")

    private companion object { const val TAG = "NiteReuse" }
}
