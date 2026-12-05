package com.allniteco.nitelm

import android.os.ParcelFileDescriptor
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.allniteco.nitelm.core.Conversation
import com.allniteco.nitelm.core.LocalStore
import com.allniteco.nitelm.core.Message
import com.allniteco.nitelm.core.NiteViewModel
import com.allniteco.nitelm.core.RuntimeState
import com.allniteco.nitelm.core.Snapshot
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class UiInferenceBenchmarkTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext

    @Test
    fun comparesFiveRunsWithAndWithoutInference() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("uiBenchmark") == "true")
        check(target.packageName == "com.allniteco.nitelm.uicheck")
        val store = LocalStore(target)
        val original = store.read()
        val conversation = Conversation(title = "UI performance fixture", messages = List(12) { index ->
            Message(user = index % 2 == 0, text = if (index % 2 == 0) "A synthetic question."
                else "## Rendering fixture\n\n" + "A **styled** paragraph for scrolling measurements. ".repeat(26))
        })
        val preferences = original.preferences.copy(outputTokens = 512, useChatContext = false)
        val output = File(target.filesDir, "ui-inference-benchmark").apply { mkdirs() }
        store.write(Snapshot(listOf(conversation), preferences, conversation.id))
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var vm: NiteViewModel
                scenario.onActivity { vm = ViewModelProvider(it)[NiteViewModel::class.java] }
                val ready = withTimeout(20_000) { vm.state.first { it.ready } }
                val model = ready.models.single { it.referenceArtifact }
                scenario.onActivity { vm.activate(model) }
                val loaded = withTimeout(60_000) { vm.state.first { !it.modelBusy } }
                check(loaded.model == model) { loaded.notice ?: "Reference model failed to load" }
                repeat(5) { repetition ->
                    for (active in listOf(false, true)) {
                        requireForeground()
                        check(vm.state.value.model == model) { "Reference model was unloaded" }
                        scenario.onActivity {
                            vm.modify(conversation.id) { conversation }
                            vm.open(null)
                        }
                        delay(300)
                        scenario.onActivity { vm.open(conversation.id) }
                        delay(650)
                        if (active) {
                            scenario.onActivity {
                                check(vm.send("Write a numbered list of 60 gardening tasks, with one sentence explaining each task."))
                            }
                            withTimeout(35_000) { vm.state.first { it.runtime == RuntimeState.Generating } }
                        }
                        try {
                            val profile = if (active) "active" else "idle"
                            for ((interaction, actions) in listOf(
                                "scroll" to listOf("swipe 535 750 535 1800 350", "swipe 535 750 535 1800 350"),
                                "ime" to listOf("tap 504 2270", "keyevent 4"),
                                "drawer" to listOf("swipe 125 850 805 850 350", "swipe 770 850 125 850 350"),
                            )) {
                                check(vm.state.value.generating == active)
                                shell("dumpsys gfxinfo ${target.packageName} reset")
                                for (action in actions) {
                                    requireForeground()
                                    shell("input $action")
                                    delay(450)
                                }
                                check(vm.state.value.generating == active) { "Generation ended during $interaction" }
                                val report = shell("dumpsys gfxinfo ${target.packageName} framestats")
                                File(output, "$profile-${repetition + 1}-$interaction.txt").writeText(report)
                            }
                        } finally {
                            if (active) {
                                scenario.onActivity { vm.stop() }
                                withTimeout(20_000) { vm.state.first { !it.generating } }
                            }
                        }
                    }
                }
            }
        } finally {
            store.write(original)
        }
    }

    private fun requireForeground() {
        val focus = shell("dumpsys window").lineSequence().firstOrNull { "mCurrentFocus=" in it }
        check(focus?.contains("${target.packageName}/") == true) { "QA app lost focus. Device benchmark paused." }
    }

    private fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(
        instrumentation.uiAutomation.executeShellCommand(command),
    ).bufferedReader().use { it.readText() }
}
