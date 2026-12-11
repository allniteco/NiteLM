package com.allniteco.nitelm

import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.allniteco.nitelm.core.GenerationEvent
import com.allniteco.nitelm.core.GenerationRequest
import com.allniteco.nitelm.core.LiveState
import com.allniteco.nitelm.core.LiveVoice
import com.allniteco.nitelm.core.Message
import com.allniteco.nitelm.core.Mode
import com.allniteco.nitelm.core.NativeEngine
import com.allniteco.nitelm.core.Preferences
import com.allniteco.nitelm.core.liveStyle
import com.allniteco.nitelm.core.nextUtterance
import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A whole Live conversation, the way the Live screen runs it, everything concurrent: each spoken question (the voice's
 * own recording) is fed in real time to the listening path; the heard turn goes to the model, whose answer is spoken
 * sentence by sentence through the real playback while the model keeps writing and the VAD keeps listening. Per turn:
 * partial-transcript latency (speech onset to first partial words), endpointing (turns per question, word errors of
 * what was heard), speech end to first audio handed to the speaker, model speed while the voice speaks, playback
 * underruns and gaps, battery current, PSS; per run: peak RSS and thermal status. `-e stream <asr-models folder>` picks
 * the streaming recognizer (default: the installed Live one). Plays sound. Turn 0 is warm-up. Writes
 * `files/live-conv-<stream>.json`.
 */
@RunWith(AndroidJUnit4::class)
class LiveConversationBenchmarkTest {
    private val target = InstrumentationRegistry.getInstrumentation().targetContext
    private val args = InstrumentationRegistry.getArguments()
    private val questions = listOf("Hello, can you hear me?", "What is the tallest mountain in the world?",
        "How long does it take to climb it?", "Who were the first people to reach the top?",
        "What is the weather usually like up there?", "Thanks. Can you recommend an easier mountain for a beginner?")

    @Test fun conversation() = runBlocking {
        assumeTrue(LiveVoice.missing(target, false) == null)
        val model = File(target.filesDir, "models").listFiles().orEmpty().filter { it.extension == "gguf" }.minByOrNull { it.length() }
        assumeTrue(model != null)
        val streamName = args.getString("stream")
        val identity = BenchIdentity()
        val streamDir = streamName?.let { File(target.filesDir, "asr-models/$it") }
        streamDir?.listFiles()?.filter { it.extension == "onnx" || it.name == "tokens.txt" }?.forEach { identity.use(it.path) }
        recordVoiceFiles(identity, target.filesDir, false)
        val power = target.getSystemService(PowerManager::class.java)
        val battery = target.getSystemService(BatteryManager::class.java)
        ActivityScenario.launch(MainActivity::class.java).use {
            val turns = LinkedBlockingQueue<Pair<String, Long>>()
            val voice = LiveVoice(target, false, { turns.put(it to SystemClock.elapsedRealtime()) }, {}, {}, streamingModel = streamDir)
            val engine = NativeEngine(target)
            val rows = JSONArray()
            // Battery current every 200 ms (µA, negative = discharging; on USB this is net of the charger's supply).
            val current = mutableListOf<Pair<Long, Int>>()
            val sampling = java.util.concurrent.atomic.AtomicBoolean(true)
            val sampler = thread(name = "bench-current") {
                while (sampling.get()) { synchronized(current) { current += SystemClock.elapsedRealtime() to battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) }; SystemClock.sleep(200) }
            }
            fun meanCurrent(from: Long, to: Long) = synchronized(current) { current.filter { it.first in from..to }.map { it.second } }.average()
            try {
                voice.load()
                assertTrue(engine.load(File(identity.use(model!!.path)), true, 2048))
                val idleFrom = SystemClock.elapsedRealtime()
                SystemClock.sleep(10_000)
                val idleMicroA = meanCurrent(idleFrom, SystemClock.elapsedRealtime())
                val history = mutableListOf<Message>()
                for ((index, question) in questions.withIndex()) {
                    val (spoken, rate) = requireNotNull(voice.synthesize(question))
                    val speech = FloatArray((spoken.size.toLong() * 16_000 / rate).toInt()) { spoken[(it.toLong() * rate / 16_000).toInt()] }
                    val turnFrom = SystemClock.elapsedRealtime()
                    // The answer runs on its own thread as soon as the turn is heard, as on the Live screen.
                    var heardAt = 0L
                    var heard = ""
                    var firstTokenAt = 0L
                    var firstSentenceAt = 0L
                    var tokens = 0
                    var answerDoneAt = 0L
                    val answer = StringBuilder()
                    val underrunsBefore = voice.underruns()
                    val answering = thread(name = "bench-answer") {
                        val (text, at) = turns.poll(30, TimeUnit.SECONDS) ?: return@thread
                        heardAt = at; heard = text
                        history += Message(user = true, text = text)
                        engine.arm()
                        val prefs = Preferences(context = 2048, outputTokens = 160, threads = 4, temperature = 0f)
                        var spokenTo = 0
                        runBlocking {
                            engine.generate(GenerationRequest(text, Mode.Adaptive, history.toList(), prefs, thinking = false, style = liveStyle(false)))
                                .collect { event ->
                                    if (event !is GenerationEvent.Delta) return@collect
                                    if (firstTokenAt == 0L) firstTokenAt = SystemClock.elapsedRealtime()
                                    tokens++
                                    answer.append(event.text)
                                    while (true) {
                                        val (piece, end) = nextUtterance(answer.toString(), spokenTo, final = false) ?: break
                                        if (firstSentenceAt == 0L) firstSentenceAt = SystemClock.elapsedRealtime()
                                        voice.speak(piece); spokenTo = end
                                    }
                                }
                        }
                        answerDoneAt = SystemClock.elapsedRealtime()
                        nextUtterance(answer.toString(), spokenTo, final = true)?.let { voice.speak(it.first) }
                        voice.finishAnswer()
                        history += Message(user = false, text = answer.toString())
                    }
                    // Feed the question in real time, watching the partial transcript.
                    val loudness = (0 until speech.size / FRAME).map { f -> (0 until FRAME).sumOf { speech[f * FRAME + it].toDouble().let { v -> v * v } } }
                    val firstSpeech = loudness.indexOfFirst { it >= loudness.max() / 400 } * FRAME
                    val lastSpeech = (loudness.indexOfLast { it >= loudness.max() / 400 } + 1) * FRAME
                    val padded = speech + FloatArray(16_000)
                    val start = SystemClock.elapsedRealtime()
                    var onsetAt = 0L; var speechEnd = 0L; var firstPartialAt = 0L
                    for ((i, from) in (0 until padded.size - FRAME step FRAME).withIndex()) {
                        SystemClock.sleep((start + i * FRAME / 16 - SystemClock.elapsedRealtime()).coerceAtLeast(0))
                        voice.hear(padded.copyOfRange(from, from + FRAME))
                        val now = SystemClock.elapsedRealtime()
                        if (from >= firstSpeech && onsetAt == 0L) onsetAt = now
                        if (from < lastSpeech) speechEnd = now
                        if (firstPartialAt == 0L && voice.partialText.isNotBlank()) firstPartialAt = now
                    }
                    // Keep the microphone path running (silence) while the answer is written and spoken, as in the app.
                    val silence = FloatArray(FRAME)
                    var next = SystemClock.elapsedRealtime()
                    val until = next + 90_000
                    var spokeFrom = 0L
                    while (SystemClock.elapsedRealtime() < until) {
                        voice.hear(silence); next += 32
                        SystemClock.sleep((next - SystemClock.elapsedRealtime()).coerceAtLeast(0))
                        if (spokeFrom == 0L && voice.state.value == LiveState.Speaking) spokeFrom = SystemClock.elapsedRealtime()
                        if (!answering.isAlive && spokeFrom != 0L && voice.state.value == LiveState.Listening) break
                    }
                    answering.join(5_000)
                    val doneAt = SystemClock.elapsedRealtime()
                    val firstAudioAt = voice.metrics.value.firstAudioAt ?: 0L
                    val extraTurns = generateSequence { turns.poll() }.count()
                    val row = JSONObject().put("turn", index).put("question", question).put("heard", heard)
                        .put("heardErrors", editDistance(words(question), words(heard))).put("questionWords", words(question).size)
                        .put("extraTurns", extraTurns)
                        .put("onsetToFirstPartialMs", if (firstPartialAt > 0) firstPartialAt - onsetAt else -1)
                        .put("speechEndToHeardMs", if (heardAt > 0) heardAt - speechEnd else -1)
                        .put("speechEndToFirstTokenMs", if (firstTokenAt > 0) firstTokenAt - speechEnd else -1)
                        .put("speechEndToFirstSentenceMs", if (firstSentenceAt > 0) firstSentenceAt - speechEnd else -1)
                        .put("speechEndToFirstAudioMs", if (firstAudioAt > speechEnd) firstAudioAt - speechEnd else -1)
                        .put("tokens", tokens).put("tokensPerS", if (answerDoneAt > firstTokenAt && firstTokenAt > 0) tokens * 1000.0 / (answerDoneAt - firstTokenAt) else -1.0)
                        .put("speakingMs", if (spokeFrom > 0) doneAt - spokeFrom else -1).put("answerChars", answer.length)
                        .put("underruns", voice.underruns() - underrunsBefore)
                        .put("meanCurrentMicroA", meanCurrent(turnFrom, doneAt)).put("idleCurrentMicroA", idleMicroA)
                        .put("pssKiB", Debug.getPss()).put("thermal", power.currentThermalStatus)
                    Log.i(TAG, row.toString())
                    rows.put(row)
                }
            } finally {
                sampling.set(false)
                sampler.join(1_000)
                voice.stop()
                engine.shutdown()
            }
            val peakRss = File("/proc/self/status").readLines().firstOrNull { it.startsWith("VmHWM") }?.filter(Char::isDigit)?.toLong()
            val result = JSONObject().put("stream", streamName ?: "installed").put("device", Build.MODEL).put("model", model!!.name)
                .put("peakRssKiB", peakRss).put("identity", identity.toJson()).put("rows", rows)
            File(target.filesDir, "live-conv-${streamName ?: "installed"}.json").writeText(result.toString(2))
        }
    }

    private companion object {
        const val TAG = "NiteLiveConv"
        const val FRAME = 512
    }
}
