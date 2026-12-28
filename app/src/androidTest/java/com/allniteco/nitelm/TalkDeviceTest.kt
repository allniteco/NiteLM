package com.allniteco.nitelm

import android.Manifest
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.allniteco.nitelm.core.AndroidTalkPhone
import com.allniteco.nitelm.core.Hearing
import com.allniteco.nitelm.core.LocalStore
import com.allniteco.nitelm.core.Mode
import com.allniteco.nitelm.core.NiteViewModel
import com.allniteco.nitelm.core.Preferences
import com.allniteco.nitelm.core.Snapshot
import com.allniteco.nitelm.ui.NiteTheme
import com.allniteco.nitelm.ui.TalkScreen
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Talk without a touch: two questions in a row, the second interrupted while it is answered, then the microphone switched off. The
 * screen, the model and the voice are real; the questions are INJECTED in place of the microphone. Replaces the saved chats: runs only in a copy built
 * with -PnitelmDeviceTestSuffix=talkqa, with a model installed. Pictures go to the app's external files under `talk/`; logs to NiteTalk.
 */
@RunWith(AndroidJUnit4::class)
class TalkDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext
    private val out = File(target.getExternalFilesDir(null), "talk").apply { mkdirs() }
    private val questions = ArrayDeque(listOf("What is the capital of France?", "Tell me the story of Sir Isaac Newton in ten sentences."))
    private val said = mutableListOf<String>()
    private var finished = 0
    private var listens = 0
    @Volatile private var asked = 0L

    private inner class Ears(context: Context, online: Boolean, taken: () -> Unit) : AndroidTalkPhone(context, online, taken) {
        private val main = Handler(Looper.getMainLooper())
        override fun listen(hearing: Hearing) {
            listens++
            val question = questions.removeFirstOrNull() ?: return // the person says nothing
            main.postDelayed({ hearing.words(question.take(12)) }, 600)
            main.postDelayed({ asked = SystemClock.elapsedRealtime(); hearing.done(question) }, 2_500)
        }
        override fun say(text: String, said: () -> Unit) {
            this@TalkDeviceTest.said += text
            Log.i("NiteTalk", "to the voice after ${SystemClock.elapsedRealtime() - asked} ms: $text")
            super.say(text) { finished++; said() }
        }
    }

    @Test fun twoQuestions() = runBlocking {
        assumeTrue(target.packageName.endsWith(".talkqa"))
        instrumentation.uiAutomation.grantRuntimePermission(target.packageName, Manifest.permission.RECORD_AUDIO)
        LocalStore(target).write(Snapshot(emptyList(), Preferences(mode = Mode.Lite, temperature = 0f, reducedMotion = true), null))
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            lateinit var vm: NiteViewModel
            scenario.onActivity { vm = ViewModelProvider(it)[NiteViewModel::class.java]; vm.onForegrounded() }
            val ready = withTimeout(60_000) { vm.state.first { it.ready } }
            assumeTrue("no model installed", ready.models.isNotEmpty())
            if (ready.model == null) instrumentation.runOnMainSync { vm.activate(ready.models.minBy { it.size }) }
            withTimeout(120_000) { vm.state.first { it.model != null && !it.modelBusy } }
            scenario.onActivity { activity ->
                activity.setContent { val state by vm.state.collectAsState(); NiteTheme(state.preferences) { TalkScreen(state, vm, ::Ears) { } } }
            }
            // The emulator has no speech recognition of its own: the person is asked first.
            if (!AndroidTalkPhone.offline(target)) { shows("Use it anyway"); shot("asks-first"); tap("Use it anyway") }
            shows("Done speaking"); Thread.sleep(400); shot("listening")
            withTimeout(60_000) { while (said.isEmpty()) kotlinx.coroutines.delay(30) }
            shot("answering")
            // It listens again by itself.
            withTimeout(60_000) { while (listens < 2) kotlinx.coroutines.delay(20) }
            assertEquals("every sentence was said to its end", said.size, finished)
            val first = vm.state.value.active!!.messages
            assertEquals(2, first.size); assertEquals("What is the capital of France?", first[0].text)
            assertTrue(first[1].text, "Paris" in first[1].text)
            assertEquals(first[1].text.filter(Char::isLetterOrDigit), said.joinToString("").filter(Char::isLetterOrDigit))

            val before = said.size
            withTimeout(60_000) { while (said.size < before + 3) kotlinx.coroutines.delay(30) }
            Thread.sleep(2_500)
            shot("long")
            tap("Interrupt")
            withTimeout(10_000) { while (listens < 3) kotlinx.coroutines.delay(20) }
            withTimeout(10_000) { vm.state.first { !it.generating } }
            val count = said.size
            Thread.sleep(1_000)
            assertEquals("still speaking after an interruption", count, said.size)
            tap("Microphone"); shows("Microphone off", 5_000)
            shot("off")
            // Read back a little: both edges are soft.
            val m = target.resources.displayMetrics
            instrumentation.uiAutomation.executeShellCommand("input swipe ${m.widthPixels / 2} ${m.heightPixels * 55 / 100} ${m.widthPixels / 2} ${m.heightPixels * 65 / 100} 600").close()
            Thread.sleep(1_800)
            shot("scrolled")
            assertEquals(4, vm.state.value.active!!.messages.size)
        }
    }

    private fun shot(name: String) = File(out, "$name.png").outputStream().use { instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it) }

    private fun node(label: String): AccessibilityNodeInfo? {
        fun find(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if (n == null) return null
            if (n.contentDescription?.toString() == label || n.text?.toString() == label) return n
            for (i in 0 until n.childCount) find(n.getChild(i))?.let { return it }
            return null
        }
        return find(instrumentation.uiAutomation.rootInActiveWindow)
    }
    private fun shows(label: String, ms: Long = 15_000) {
        val end = SystemClock.elapsedRealtime() + ms
        while (node(label) == null) { assertTrue("never showed \"$label\"", SystemClock.elapsedRealtime() < end); Thread.sleep(60) }
    }
    private fun tap(label: String) {
        shows(label)
        var at = node(label)
        while (at != null && !at.isClickable) at = at.parent
        assertTrue("\"$label\" cannot be tapped", at?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true)
    }
}
