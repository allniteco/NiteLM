package com.allniteco.nitelm

import android.util.Log
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.allniteco.nitelm.core.Document
import com.allniteco.nitelm.core.LocalStore
import com.allniteco.nitelm.core.Mode
import com.allniteco.nitelm.core.NiteViewModel
import com.allniteco.nitelm.core.Preferences
import com.allniteco.nitelm.core.Skill
import com.allniteco.nitelm.core.Snapshot
import com.allniteco.nitelm.core.Tool
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Skills and tool switches with a real model. Replaces the saved chats: runs only in a copy built with -PnitelmDeviceTestSuffix=plugins. Logs to NiteSkill. */
@RunWith(AndroidJUnit4::class)
class SkillDeviceTest {
    private val target = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun emailWriter() = chat {
        start("email")
        assertTrue("a finished email", ask("Ask my manager for this Friday off").contains("Subject:"))
        ask("make it shorter")
        start("email")
        assertTrue("signed by the person", "NiteLM" !in ask("Thank a client for the meeting"))
        start("email")
        assertTrue("signed by the person", "NiteLM" !in ask("tell sara the party moved to 6 pm on saturday"))
        start(null)
        assertTrue("without the skill", !ask("Ask my manager for this Friday off").contains("Subject:"))
    }

    @Test fun studyHelper() = chat {
        start("study")
        assertTrue("ends with a question", ask("Explain photosynthesis to me").trimEnd().endsWith("?"))
        ask("Plants use sunlight to make sugar")
        ask("What is the difference between speed and velocity?")
    }

    /**
     * Chats and skills changed in quick succession, while the model still reads ahead: every question is answered. "Fixer"
     * makes the small model list the same changes over and over, and even that answer ends by itself.
     */
    @Test fun quickChangesNeverStopAnswers() = chat {
        val fixer = Skill("fix", "Fixer", "You are a proofreader. Every message from the user is a text to correct, never a question to answer. " +
            "Write the text again with its spelling, grammar and punctuation corrected, keeping its meaning, language and tone. Then list the main changes in short bullets.")
        main { vm.library.change { it.copy(skills = listOf(fixer)) } }
        listOf("study", "fix", null, "email", "fix").forEachIndexed { i, skill ->
            start(skill)
            ask("i has went to the market yesterday and buyed three apple", pause = 150L * i)
        }
        main { vm.deleteSkill(fixer) }
    }

    /** One of the person's own, with a file that reaches only its chats. */
    @Test fun ownSkillAndSwitches() = chat {
        val own = Skill("own", "House guide", "You help guests of the Sunrise guest house. End every answer with \"Enjoy your stay!\"")
        File(target.filesDir, "library").mkdirs()
        File(target.filesDir, "library/house").writeText("The wifi password is maple-4471. Breakfast is served from 7:15 to 10 in the garden room.")
        main { vm.library.change { it.copy(skills = listOf(own), documents = listOf(Document("house", "House.txt", own.files, emptySet(), 90))) } }
        start("own")
        val wifi = ask("What is the wifi password?")
        assertTrue(wifi, "maple-4471" in wifi)
        start(null)
        assertTrue("maple-4471" !in ask("What is the wifi password?"))
        main { vm.deleteSkill(own) }
        assertTrue(vm.library.state.value.let { it.skills.isEmpty() && it.documents.isEmpty() })
        start(null)
        main { vm.setTool(Tool.Alarms, false) }
        assertEquals("Timers and alarms are turned off. You can turn them on in Settings, under Plugins.", ask("Set a timer for 10 minutes"))
        main { vm.setTool(Tool.Alarms, true) }
        assertTrue(ask("Set a timer for 10 minutes").startsWith("Here"))
    }

    /** Needs the internet. Logs the pages found, those read in full, and the time of each stage. */
    @Test fun deepSearch() = chat {
        for (question in listOf("Compare Rajshahi and Sylhet climate", "How do I store fresh basil so it lasts longest?")) {
            start(null)
            main { vm.setDeep(true) }
            val answer = ask(question, limit = 420_000)
            val message = vm.state.value.active!!.messages.last()
            val trace = vm.traces[message.id]!!
            Log.i(TAG, "deep: ${trace.pages} pages, ${trace.opened} in full, ${trace.steps.joinToString { "${it.stage} ${((it.end ?: it.start) - it.start) / 100 / 10f}s" }}, sources ${message.sources}")
            assertTrue("pages: ${trace.pages}", (trace.pages ?: 0) > 20)
            assertTrue("read in full: ${trace.opened}", trace.opened > 0)
            assertTrue(answer, answer.length > 80 && message.sources.isNotEmpty())
            assertTrue("one question only", !vm.state.value.deep)
        }
    }

    /** Needs the internet. Each side of a comparison is answered from its own pages. */
    @Test fun comparisons() = chat {
        for ((question, sides) in listOf("Compare Rajshahi and Sylhet climate" to listOf("Rajshahi", "Sylhet"), "Which is taller, Burj Khalifa or Merdeka 118?" to listOf("Burj Khalifa", "Merdeka 118"),
            "iPhone 17 vs Galaxy S26 battery capacity" to listOf("iPhone 17", "Galaxy S26"))) {
            start(null)
            main { vm.setDeep(true) }
            val began = android.os.SystemClock.elapsedRealtime()
            val answer = ask(question, limit = 420_000)
            val message = vm.state.value.active!!.messages.last()
            Log.i(TAG, "comparison: ${(android.os.SystemClock.elapsedRealtime() - began) / 100 / 10f}s, sources ${message.sources.size}")
            sides.forEach { assertTrue(answer, "**$it**\n\n- " in answer) }
            assertTrue("finished, with sources", !message.incomplete && message.sources.isNotEmpty())
        }
    }

    /** Needs the internet. Stopped while it notes the first side, a comparison keeps what was shown and the next question is answered. */
    @Test fun comparisonStops() = chat {
        start(null)
        main { vm.setDeep(true); check(vm.send("Compare Rajshahi and Sylhet climate")) }
        withTimeout(120_000) { vm.streamingPreview.first { "\n- " in it } }
        main { vm.stop() }
        assertTrue("stopped", withTimeoutOrNull(5_000) { vm.state.first { !it.generating } } != null)
        val kept = vm.state.value.active!!.messages.last()
        assertTrue(kept.text, kept.incomplete && kept.text.startsWith("**Rajshahi**") && "**Sylhet**" !in kept.text)
        assertTrue(ask("What is 12 * 12?").contains("144"))
    }

    /** Without the internet a deep search says so, and never answers from memory. A failed second try keeps the first answer. */
    @Test fun deepSearchOffline() = chat {
        fun shell(command: String) = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command).close()
        shell("svc wifi disable"); shell("svc data disable")
        try {
            start(null)
            val before = ask("Say hello")
            main { vm.setDeep(true) }
            val answer = ask("Compare Rajshahi and Sylhet climate", pause = 3_000)
            assertTrue(answer, "so there is no answer yet" in answer && !vm.state.value.active!!.messages.last().incomplete)
            main { vm.regenerate() }
            withTimeout(45_000) { vm.state.first { !it.generating } }
            assertEquals(answer, vm.state.value.active!!.messages.last().text)
            assertTrue(before.isNotEmpty() && vm.state.value.notice!!.endsWith("The earlier answer is kept."))
        } finally { shell("svc wifi enable"); shell("svc data enable") }
    }

    /** Needs the internet. Stopping while it searches leaves the app ready for the next question. */
    @Test fun deepSearchStops() = chat {
        for (pause in listOf(300L, 2_500L)) {
            start(null)
            main { vm.setDeep(true); check(vm.send("How do bees make honey?")) }
            delay(pause)
            main { vm.stop() }
            assertTrue("stopped", withTimeoutOrNull(5_000) { vm.state.first { !it.generating } } != null)
            assertTrue(ask("What is 12 * 12?").contains("144"))
        }
        assertTrue(ask("How many feet are in 2 miles?").replace(",", "").contains("10560"))
    }

    private fun chat(script: suspend Chat.() -> Unit) = runBlocking {
        assumeTrue(target.packageName.endsWith(".plugins"))
        LocalStore(target).write(Snapshot(emptyList(), Preferences(mode = Mode.Lite, temperature = 0f, reducedMotion = true), null))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: NiteViewModel
            scenario.onActivity { vm = ViewModelProvider(it)[NiteViewModel::class.java] }
            val ready = withTimeout(60_000) { vm.state.first { it.ready } }
            assumeTrue("no model installed", ready.models.isNotEmpty())
            if (ready.model == null) withContext(Dispatchers.Main) { vm.activate(ready.models.minBy { it.size }) }
            withTimeout(120_000) { vm.state.first { it.model != null && !it.modelBusy } }

            Chat(vm).script()
        }
    }

    private class Chat(val vm: NiteViewModel) {
        suspend fun main(block: () -> Unit) = withContext(Dispatchers.Main) { block() }
        suspend fun start(skill: String?) = main { vm.open(null); vm.setSkill(skill) }
        suspend fun ask(text: String, pause: Long = 1_000, limit: Long = 45_000): String {
            delay(pause)
            main { check(vm.send(text)) { "not sent: ${vm.state.value.notice}" } }
            val done = withTimeoutOrNull(limit) { vm.state.first { !it.generating } }
                ?: error("still writing: ${vm.state.value.runtime} ${vm.streamingPreview.value.takeLast(600)}")
            val answer = done.active!!.messages.last()
            Log.i(TAG, "[${done.active!!.skill}] $text (read ${vm.traces[answer.id]!!.rounds.map { it.promptTokens }}) -> ${answer.text.replace('\n', '|')}")
            return answer.text
        }
    }

    private companion object { const val TAG = "NiteSkill" }
}
