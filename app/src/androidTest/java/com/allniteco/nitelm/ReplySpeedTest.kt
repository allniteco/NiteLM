package com.allniteco.nitelm

import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.allniteco.nitelm.core.Conversation
import com.allniteco.nitelm.core.LocalStore
import com.allniteco.nitelm.core.Message
import com.allniteco.nitelm.core.Mode
import com.allniteco.nitelm.core.NiteViewModel
import com.allniteco.nitelm.core.Preferences
import com.allniteco.nitelm.core.Snapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * How long a person waits, from Send to the first words and to the end, through the app's own view model. Greedy, so
 * two builds write the same answers. Replaces the saved chats: runs only in a copy built with
 * -PnitelmDeviceTestSuffix=speed, with a model installed. Logs to NiteSpeed.
 */
@RunWith(AndroidJUnit4::class)
class ReplySpeedTest {
    private val target = InstrumentationRegistry.getInstrumentation().targetContext

    private val long = Conversation(title = "Long chat", messages = List(12) { i ->
        Message(user = i % 2 == 0, text = if (i % 2 == 0) "Tell me about garden plant number ${i / 2 + 1}."
            else "Plant ${i / 2 + 1} likes sun and light soil. " + "Water it in the morning, feed it once a month and cut it back in autumn. ".repeat(10))
    })

    @Test fun fastChat() = measure(Mode.Lite) {
        open(null)
        ask("fast 1st", "Why is the sky blue?")
        ask("fast 2nd", "And why is it red at sunset?")
        open(null)
        ask("fast new chat", "Give me three tips for better sleep.")
    }

    @Test fun fastLongChat() = measure(Mode.Lite) {
        open(long.id)
        ask("long 1st", "Which month is best for planting?")
        ask("long 2nd", "How often should I water them?")
        ask("long 3rd", "Do they need shade?")
    }

    /** Longer than the 30 s after which an idle app used to drop what the model had read. */
    @Test fun fastAfterAPause() = measure(Mode.Lite) {
        open(null)
        ask("before pause", "Why is the sky blue?")
        delay(35_000)
        ask("after pause", "And why is it red at sunset?")
    }

    @Test fun balancedChat() = measure(Mode.Adaptive) {
        open(null)
        ask("balanced 1st", "Why do cats purr?")
        ask("balanced 2nd", "Do big cats purr as well?")
    }

    /** No question is ever answered without the exchange before it. */
    @Test fun eightTurnsKeepTheirContext() = measure(Mode.Lite) {
        open(long.id)
        listOf("Which month is best for planting?", "How often should I water them?", "Do they need shade?", "And in winter?",
            "What about pests?", "Which one is easiest?", "Why?", "Sum that up.").forEachIndexed { i, text -> ask("turn ${i + 1}", "$text Answer in five words.", pause = 500, leastRead = 90) }
    }

    private fun measure(mode: Mode, script: suspend Chat.() -> Unit) = runBlocking {
        assumeTrue(target.packageName.endsWith(".speed"))
        // Reduced motion: ActivityScenario waits for a still screen, and Home's bot would keep it waiting for up to a minute.
        LocalStore(target).write(Snapshot(listOf(long), Preferences(mode = mode, temperature = 0f, reducedMotion = true), null))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: NiteViewModel
            val opened = SystemClock.elapsedRealtime()
            scenario.onActivity { vm = ViewModelProvider(it)[NiteViewModel::class.java]; vm.setThinking(false) }
            val ready = withTimeout(60_000) { vm.state.first { it.ready } }
            assumeTrue("no model installed", ready.models.isNotEmpty())
            if (ready.model == null) withContext(Dispatchers.Main) { vm.activate(ready.models.minBy { it.size }) }
            withTimeout(120_000) { vm.state.first { it.model != null && !it.modelBusy } }
            Log.i(TAG, "model ready ${SystemClock.elapsedRealtime() - opened} ms")
            Chat(vm).script()
        }
    }

    private class Chat(private val vm: NiteViewModel) {
        /** Then waits as long as a person needs to type a question. */
        suspend fun open(id: String?) { onMain { vm.open(id) }; delay(4_000) }

        // Not ActivityScenario.onActivity: its wait for a still screen would count as the app's.
        private suspend fun onMain(block: () -> Unit) = withContext(Dispatchers.Main) { block() }

        suspend fun ask(label: String, text: String, pause: Long = 4_000, leastRead: Int = 0) {
            val before = vm.state.value.active?.messages?.size ?: 0
            val start = SystemClock.elapsedRealtime()
            onMain { check(vm.send(text)) { "not sent: ${vm.state.value.notice}" } }
            // A very short answer can be finished before its preview is seen.
            withTimeout(120_000) { merge(vm.streamingPreview.filter { it.isNotBlank() }, vm.state.filter { !it.generating }).first() }
            val first = SystemClock.elapsedRealtime() - start
            val done = withTimeout(120_000) { vm.state.first { !it.generating } }
            val chat = checkNotNull(done.active)
            check(chat.messages.size == before + 2) { "$label was answered in another chat: ${chat.messages.size} messages after $before" }
            val answer = chat.messages.last()
            val rounds = vm.traces[answer.id]!!.rounds
            Log.i(TAG, "$label: first words $first ms, all ${SystemClock.elapsedRealtime() - start} ms, " +
                "read ${rounds.map { it.promptTokens }} in ${rounds.map { it.evaluationMs }} ms, wrote ${rounds.map { it.generatedTokens }}")
            Log.i(TAG, "$label said: ${answer.text.replace('\n', ' ')}")
            check(rounds.first().promptTokens >= leastRead) { "$label was read without what came before it" }
            delay(pause)
        }
    }

    private companion object { const val TAG = "NiteSpeed" }
}
