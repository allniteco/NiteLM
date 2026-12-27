package com.allniteco.nitelm

import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.allniteco.nitelm.core.GenerationEvent
import com.allniteco.nitelm.core.GenerationRequest
import com.allniteco.nitelm.core.Message
import com.allniteco.nitelm.core.Mode
import com.allniteco.nitelm.core.NativeBridge
import com.allniteco.nitelm.core.NativeEngine
import com.allniteco.nitelm.core.Preferences
import com.allniteco.nitelm.core.SentFile
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * How long a picture takes on this phone. Reads files/bench: model.gguf, eyes.mmproj and *.jpg, put there by hand and never listed in the app.
 * `-e tokens 1024` is the most tokens per picture, `-e threads 4`. Reports one line per picture with the test status, as some phones drop log lines.
 */
@RunWith(AndroidJUnit4::class)
class PictureBenchmarkTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val arguments = InstrumentationRegistry.getArguments()

    private fun heat() = "${(app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0} C, " +
        "thermal ${app.getSystemService(PowerManager::class.java).currentThermalStatus}"

    private fun memory(key: String) = File("/proc/self/status").readLines().first { it.startsWith(key) }.filter { it.isDigit() }.toLong() / 1024

    private fun say(line: String) = InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply { putString("nite", line) })

    @Test fun timesPictures() {
        val bench = File(app.filesDir, "bench")
        val model = File(bench, "model.gguf")
        val eyes = File(bench, "eyes.mmproj")
        assumeTrue("No files to measure with", model.isFile && eyes.isFile)
        val tokens = arguments.getString("tokens")?.toInt() ?: 1024
        val threads = arguments.getString("threads")?.toInt() ?: 4
        val id = NativeBridge.create()
        try {
            assertTrue(NativeBridge.load(id, model.path.encodeToByteArray()))
            say("start: $tokens tokens, $threads threads, ${heat()}, ${memory("VmRSS")} MB in use")
            // Ordinary text as well, so that a change made for pictures can't quietly slow chats down.
            val text = "The quick brown fox jumps over the lazy dog while seven wizards mix a potion. ".repeat(50)
            repeat(3) {
                val start = SystemClock.elapsedRealtime()
                val read = NativeBridge.prepare(id, arrayOf("s$text", "pWrite a long story about a fox.").map { it.encodeToByteArray() }.toTypedArray(),
                    2048, 96, threads, 0f, 1f, 0f, 1, 1, false, false, null, null, 0)
                val first = NativeBridge.next(id)
                val prepared = SystemClock.elapsedRealtime()
                val pieces = generateSequence { NativeBridge.next(id) }.count()
                val done = SystemClock.elapsedRealtime()
                NativeBridge.end(id, false)
                assertTrue(first != null && pieces > 0)
                say("text: $read tokens read at ${read * 1000L / (prepared - start)}/s, $pieces written at ${"%.1f".format(pieces * 1000.0 / (done - prepared))}/s, ${heat()}")
            }
            if (arguments.getString("only") == "text") return
            bench.listFiles { file -> file.extension == "jpg" }!!.sorted().forEach { picture ->
                val start = SystemClock.elapsedRealtime()
                val read = NativeBridge.prepare(id, arrayOf("sYou are NiteLM, a helpful assistant.", "pWhat is in this picture? Answer in two sentences.").map { it.encodeToByteArray() }.toTypedArray(),
                    2048, 64, threads, 0f, 1f, 0f, 1, 1, false, false, eyes.path.encodeToByteArray(), arrayOf(picture.path.encodeToByteArray()), tokens)
                val prepared = SystemClock.elapsedRealtime()
                val pieces = generateSequence { NativeBridge.next(id) }.toList()
                val done = SystemClock.elapsedRealtime()
                NativeBridge.end(id, false)
                assertTrue(pieces.isNotEmpty())
                say("${picture.name}: $read tokens read in ${prepared - start} ms, ${pieces.size} written in ${done - prepared} ms, ${heat()}, peak ${memory("VmHWM")} MB => " +
                    pieces.fold(ByteArray(0)) { all, piece -> all + piece }.decodeToString().replace('\n', ' '))
            }
        } finally { NativeBridge.destroy(id) }
    }

    /** The whole way a question with a picture goes in the app, in both modes. */
    @Test fun timesTheAppsOwnWay() = runBlocking {
        val bench = File(app.filesDir, "bench")
        assumeTrue("No files to measure with", File(bench, "model.gguf").isFile && File(bench, "eyes.mmproj").isFile)
        val picture = bench.listFiles { file -> file.extension == "jpg" }!!.min()
        Mode.entries.forEach { mode ->
            // A new engine each time: the same one still knows the picture and answers at once.
            val engine = NativeEngine(app)
            try {
                assertTrue(engine.load(File(bench, "model.gguf"), true, 2048))
                val question = Message(user = true, text = "What is in this picture?", files = listOf(SentFile("p", "p.jpg")))
                val start = SystemClock.elapsedRealtime()
                var first = 0L
                val answer = StringBuilder()
                engine.arm()
                engine.generate(GenerationRequest(question.asked, mode, listOf(question), Preferences(temperature = 0f), files = true, eyes = File(bench, "eyes.mmproj"), picture = { picture }))
                    .collect { if (it is GenerationEvent.Delta) { if (first == 0L) first = SystemClock.elapsedRealtime() - start; answer.append(it.text) } }
                say("$mode: first words after $first ms, ${heat()} => $answer")
                assertTrue(first > 0)
            } finally { engine.shutdown() }
        }
    }
}
