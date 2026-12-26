package com.allniteco.nitelm

import android.app.ActivityManager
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
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A conversation answered with the model's memory kept between turns reads only what changed, and the memory it
 * restores is exact: every token and its top logit match a run that reads each prompt from scratch in the same batches.
 * (Against a from-scratch run in other batches, logits drift by up to ~0.2 on Qwen3.5, enough to flip a near-tie word;
 * see docs/LIVE_LEDGER.md.) Greedy decoding; uses the smallest installed model. Logs to NiteReuse.
 */
@RunWith(AndroidJUnit4::class)
class PromptReuseTest {
    private val target = InstrumentationRegistry.getInstrumentation().targetContext
    private val questions = listOf("What is the tallest mountain in the world?", "How high is it?",
        "Who first climbed it?", "Which country is it in?")

    @Test fun reusedMemoryGivesTheSameAnswersFaster() = runBlocking {
        val model = installedModel()
        assumeTrue(model != null)
        // A warm phone does not keep the model's memory between turns (by design), so there is nothing to measure.
        assumeTrue("phone too warm", target.getSystemService(PowerManager::class.java).currentThermalStatus < PowerManager.THERMAL_STATUS_MODERATE)
        // Nor does one with less than 6 GB of memory (see InferenceBudget).
        val memory = ActivityManager.MemoryInfo().also { target.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        assumeTrue("only ${memory.totalMem shr 20} MB of memory", memory.totalMem >= 6L shl 30)
        val engine = NativeEngine(target)
        try {
            assertTrue(engine.load(model!!, true, 2048))
            engine.trace(true)
            val fresh = converse(engine, reuse = false)
            val again = converse(engine, reuse = false)
            // The same conversation: the fresh run's answers are its history, so every prompt is identical.
            val checkpoints = mutableListOf<Int>()
            val reused = converse(engine, reuse = true, script = fresh.map { it.first }, checkpoints = checkpoints)
            // Each turn read from scratch, but in exactly the batches the reused run used: restored memory must match it.
            val matched = questions.indices.map { turn ->
                converse(engine, reuse = false, script = fresh.map { it.first }, splits = checkpoints.take(turn))[turn]
            }
            engine.splits()
            fresh.zip(reused).forEachIndexed { turn, (a, b) ->
                Log.i(TAG, "turn $turn: fresh ${a.second} ms, reused ${b.second} ms to read the prompt")
            }
            for (turn in questions.indices) for ((label, run) in listOf("fresh" to fresh, "again" to again, "reused" to reused, "matched" to matched))
                Log.i(TAG, "trace $label $turn " + run[turn].third.toList().chunked(3)
                    .joinToString(" ") { (id, top, gap) -> "${id.toInt()}:${"%.4f".format(top)}:${"%.4f".format(gap)}" })
            // Same input, same batches: bit for bit the same tokens and logits.
            assertEquals(fresh.map { it.third.toList() }, again.map { it.third.toList() })
            assertEquals(matched.map { it.third.toList() }, reused.map { it.third.toList() })
            // From the third turn on, the history up to the previous request comes from memory.
            assertTrue("no speed-up: fresh $fresh reused $reused",
                reused.drop(2).sumOf { it.second } * 4 < fresh.drop(2).sumOf { it.second } * 3)
        } finally {
            engine.shutdown()
        }
    }

    /** Each answer, how long its prompt took to read, and its token trace. */
    private suspend fun converse(engine: NativeEngine, reuse: Boolean, script: List<String>? = null,
        checkpoints: MutableList<Int>? = null, splits: List<Int> = emptyList()): List<Triple<String, Long, FloatArray>> {
        engine.splits(*splits.toIntArray())
        engine.releaseContext()
        val prefs = Preferences(context = 2048, outputTokens = 48, threads = 4, temperature = 0f)
        val history = mutableListOf<Message>()
        return questions.mapIndexed { turn, question ->
            if (!reuse) engine.releaseContext()
            history += Message(user = true, text = question)
            engine.arm()
            val text = StringBuilder()
            var readMs = -1L
            engine.generate(GenerationRequest(question, Mode.Adaptive, history.toList(), prefs, thinking = false, style = liveStyle(false))).collect { event ->
                if (event is GenerationEvent.Delta) text.append(event.text)
                if (event is GenerationEvent.Metrics) readMs = event.value.evaluationMs
            }
            history += Message(user = false, text = script?.get(turn) ?: text.toString())
            Log.i(TAG, "${if (reuse) "reused" else "fresh"}: $question -> $text")
            checkpoints?.add(engine.checkpointTokens())
            Triple(text.toString(), readMs, engine.traced())
        }
    }

    private companion object { const val TAG = "NiteReuse" }
}
