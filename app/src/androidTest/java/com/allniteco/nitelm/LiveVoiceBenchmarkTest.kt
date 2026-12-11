package com.allniteco.nitelm

import android.net.ConnectivityManager
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.allniteco.nitelm.core.GenerationEvent
import com.allniteco.nitelm.core.GenerationRequest
import com.allniteco.nitelm.core.LiveVoice
import com.allniteco.nitelm.core.Message
import com.allniteco.nitelm.core.Mode
import com.allniteco.nitelm.core.NativeEngine
import com.allniteco.nitelm.core.Preferences
import com.allniteco.nitelm.core.RuntimeState
import com.allniteco.nitelm.core.liveStyle
import com.allniteco.nitelm.core.nextUtterance
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * NiteLM Live's turn, stage by stage, on the device: a spoken question (synthesized by the voice itself) fed in real
 * time to the Live screen's listening, from the end of speech to the turn being heard; the active model up to its first
 * speakable sentence; the voice's first audio for that sentence. Their sum is speech end to first audio, without the
 * microphone and speaker. Needs the voice models in
 * `files/voice/` and an installed chat model; skipped otherwise. Results go to logcat (NiteLiveBench) and
 * `files/live-bench-<lang>.json`.
 */
@RunWith(AndroidJUnit4::class)
class LiveVoiceBenchmarkTest {
    private val target = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun english() = bench(false, "What is the tallest mountain in the world?")
    @Test fun bangla() = bench(true, "বাংলাদেশের রাজধানীর নাম কী?")

    private fun bench(bangla: Boolean, question: String) = runBlocking {
        assumeTrue(LiveVoice.missing(target, bangla) == null)
        // The smallest installed chat model, opened directly: the benchmark needs only its bytes.
        val model = File(target.filesDir, "models").listFiles().orEmpty().filter { it.extension == "gguf" }.minByOrNull { it.length() }
        assumeTrue(model != null)
        val turns = java.util.concurrent.LinkedBlockingQueue<Pair<String, Long>>()
        val voice = LiveVoice(target, bangla, { turns.put(it to SystemClock.elapsedRealtime()) }, {}, {})
        val identity = BenchIdentity()
        val engine = NativeEngine(target)
        val power = target.getSystemService(PowerManager::class.java)
        fun thermal() = if (Build.VERSION.SDK_INT >= 29) power.currentThermalStatus else -1
        val rows = JSONArray()
        try {
            var started = SystemClock.elapsedRealtime()
            voice.load()
            val voiceLoadMs = SystemClock.elapsedRealtime() - started
            started = SystemClock.elapsedRealtime()
            assertTrue(engine.load(identity.use(model!!.path).let(::File), true, 2048))
            recordVoiceFiles(identity, target.filesDir, bangla)
            val modelLoadMs = SystemClock.elapsedRealtime() - started
            val (spoken, rate) = requireNotNull(voice.synthesize(question))
            val speech = resample(spoken, rate, 16_000)
            val thermalBefore = thermal()
            repeat(InstrumentationRegistry.getArguments().getString("rounds")?.toInt() ?: ROUNDS) { round ->
                // Speech end to the turn being heard, through the same endpointing as the microphone (VAD hold,
                // hesitation wait, final decode), fed in real time.
                val (parts, speechEnd) = feedLive(voice, speech, turns)
                val heard = parts.joinToString(" ") { it.first }
                val asrMs = (parts.lastOrNull()?.second ?: speechEnd) - speechEnd

                engine.arm()
                val prefs = Preferences(context = 2048, outputTokens = 160, threads = 4, temperature = 0f)
                val history = listOf(Message(user = true, text = heard.ifBlank { question }))
                val text = StringBuilder()
                var sentence: String? = null
                var promptMs = -1L
                var firstTokenMs = -1L
                var deltas = 0
                var llmMs = -1L
                started = SystemClock.elapsedRealtime()
                // Stopped the way the Live screen stops an answer (engine.cancel), so the model's memory is kept between
                // rounds as in the app; abandoning the flow instead would drop it.
                engine.generate(GenerationRequest(history.last().text, Mode.Adaptive, history, prefs, thinking = false, style = liveStyle(bangla)))
                    .collect { event ->
                        if (event is GenerationEvent.Phase && event.state == RuntimeState.Generating)
                            promptMs = SystemClock.elapsedRealtime() - started
                        if (event is GenerationEvent.Delta && sentence == null) {
                            if (firstTokenMs < 0) firstTokenMs = SystemClock.elapsedRealtime() - started
                            deltas++
                            text.append(event.text)
                            sentence = nextUtterance(text.toString(), 0, final = false)?.first
                            if (sentence != null) {
                                llmMs = SystemClock.elapsedRealtime() - started
                                engine.cancel()
                            }
                        }
                    }
                if (llmMs < 0) llmMs = SystemClock.elapsedRealtime() - started
                val first = sentence ?: nextUtterance(text.toString(), 0, final = true)?.first.orEmpty()

                var ttsMs = -1L
                var ttsRtf = -1.0
                if (first.isNotEmpty()) {
                    val ttsStarted = SystemClock.elapsedRealtime()
                    voice.synthesize(first) { ttsMs = it }?.let { (samples, rate) ->
                        ttsRtf = (SystemClock.elapsedRealtime() - ttsStarted) / (samples.size * 1000.0 / rate)
                    }
                }
                val row = JSONObject().put("round", round).put("heard", heard).put("firstSentence", first)
                    .put("asrMs", asrMs).put("llmFirstSentenceMs", llmMs)
                    .put("promptMs", promptMs).put("firstTokenMs", firstTokenMs).put("deltas", deltas).put("ttsFirstChunkMs", ttsMs)
                    .put("ttsRtf", ttsRtf)
                    // The Live screen also waits this long in silence before it calls the turn over.
                    .put("speechEndToFirstAudioMs", asrMs + llmMs + ttsMs).put("turns", parts.size).put("thermal", thermal()).put("pssKiB", Debug.getPss())
                Log.i(TAG, row.toString())
                rows.put(row)
            }
            val result = JSONObject().put("language", if (bangla) "bn" else "en").put("device", Build.MODEL)
                .put("offline", target.getSystemService(ConnectivityManager::class.java).activeNetwork == null)
                .put("voiceLoadMs", voiceLoadMs).put("modelLoadMs", modelLoadMs).put("model", model.name).put("modelBytes", model.length())
                .put("thermalBefore", thermalBefore).put("identity", identity.toJson()).put("rows", rows)
            Log.i(TAG, result.toString())
            File(target.filesDir, "live-bench-${if (bangla) "bn" else "en"}.json").writeText(result.toString(2))
        } finally {
            voice.stop()
            engine.shutdown()
        }
    }

    /** Linear resampling: enough for a benchmark input. */
    private fun resample(input: FloatArray, from: Int, to: Int): FloatArray {
        val out = FloatArray((input.size.toLong() * to / from).toInt())
        for (i in out.indices) {
            val x = i.toDouble() * from / to
            val j = x.toInt().coerceAtMost(input.size - 2)
            val t = (x - j).toFloat()
            out[i] = input[j] * (1 - t) + input[j + 1] * t
        }
        return out
    }

    private companion object {
        const val TAG = "NiteLiveBench"
        const val ROUNDS = 5
    }
}
