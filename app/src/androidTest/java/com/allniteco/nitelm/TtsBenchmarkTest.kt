package com.allniteco.nitelm

import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.allniteco.nitelm.core.LiveVoice
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsPocketModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsSupertonicModelConfig
import com.k2fsa.sherpa.onnx.WaveReader
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The callback type sherpa-onnx looks up by name (see LiveVoice's AudioSink); [onChunk] returns false to stop. */
private class Chunks(private val onChunk: (FloatArray) -> Boolean) : (FloatArray) -> Int {
    override fun invoke(samples: FloatArray): Int = if (onChunk(samples)) 1 else 0
}

/**
 * Time to the voice's first audio against phrase length, for choosing the Live voice. Engines: `pocket` (the Live
 * voice, `files/voice/tts-en`) and `supertonic` (`files/tts-models/supertonic`); `-e steps N` sets Supertonic's
 * denoising steps (and Pocket's flow steps), `-e threads N` the threads. Intelligibility: each phrase's audio is
 * read back by the Live screen's recognizer and scored as word errors against the phrase. Each phrase is said [ROUNDS]
 * times after one warm-up. `-e seed N` makes Pocket's sampling repeatable (same frames from any build, so two builds'
 * audio can be compared sample by sample); `-e save <label>` writes each phrase's first round to
 * `files/tts-out/<label>/<n>.wav` with the sizes of the chunks it arrived in; `-e first N` / `-e chunk N` set the
 * patched build's chunking. Results go to logcat (NiteTtsBench) and `files/tts-bench-<engine>[-steps][-label].json`.
 */
@RunWith(AndroidJUnit4::class)
class TtsBenchmarkTest {
    private val target = InstrumentationRegistry.getInstrumentation().targetContext
    private val args = InstrumentationRegistry.getArguments()
    private val identity = BenchIdentity()
    private val phrases = listOf("Sure.", "Mount Everest is the tallest.",
        "Mount Everest is the tallest mountain in the world, at 8,849 metres.",
        "Mount Everest, on the border of Nepal and China, is the tallest mountain on Earth, rising 8,849 metres above sea level.",
        "Would you like me to tell you who climbed it first?",
        "Edmund Hillary and Tenzing Norgay reached the summit together in May 1953, after weeks of careful preparation.")

    @Test fun benchmark() {
        val engine = args.getString("engine") ?: "pocket"
        val steps = args.getString("steps")?.toInt()
        val threads = args.getString("threads")?.toInt() ?: 2
        val dir = File(target.filesDir, if (engine == "pocket") "voice/tts-en" else "tts-models/$engine")
        assumeTrue("missing $dir", dir.isDirectory)
        fun pick(key: String) = dir.listFiles().orEmpty().filter { it.name.startsWith(key) }.minBy { it.length() }.path.let(identity::use)
        var started = SystemClock.elapsedRealtime()
        val tts = OfflineTts(config = OfflineTtsConfig().apply {
            maxNumSentences = 1
            model = OfflineTtsModelConfig().apply {
                numThreads = threads
                if (engine == "pocket") pocket = OfflineTtsPocketModelConfig().apply {
                    lmMain = pick("lm_main"); lmFlow = pick("lm_flow"); encoder = pick("encoder"); decoder = pick("decoder")
                    textConditioner = pick("text_conditioner"); vocabJson = pick("vocab.json"); tokenScoresJson = pick("token_scores.json")
                } else supertonic = OfflineTtsSupertonicModelConfig().apply {
                    durationPredictor = pick("duration_predictor"); textEncoder = pick("text_encoder")
                    vectorEstimator = pick("vector_estimator"); vocoder = pick("vocoder"); ttsJson = pick("tts.json")
                    unicodeIndexer = pick("unicode_indexer"); voiceStyle = pick("voice.bin")
                }
            }
        })
        val loadMs = SystemClock.elapsedRealtime() - started
        val config = GenerationConfig().apply {
            if (engine == "pocket") WaveReader.readWave(pick("voice.wav")).let { referenceAudio = it.samples; referenceSampleRate = it.sampleRate }
            if (steps != null) numSteps = steps
            extra = mapOf("seed" to "seed", "first_chunk_size" to "first", "chunk_size" to "chunk")
                .mapNotNull { (key, arg) -> args.getString(arg)?.let { key to it } }.toMap()
        }
        val label = args.getString("save")
        val out = label?.let { File(target.filesDir, "tts-out/$it").apply { deleteRecursively(); mkdirs() } }
        out?.let { File(it, "phrases.json").writeText(JSONArray(phrases).toString()) }
        val power = target.getSystemService(PowerManager::class.java)
        // Whisper, to hear what the voice said; loaded after the voice under test, so both fit in memory together.
        val listener = LiveVoice(target, false, {}, {}, {}).also { it.load() }
        recordVoiceFiles(identity, target.filesDir, false)
        val rows = JSONArray()
        try {
            tts.generateWithConfigAndCallback("Hello.", config, Chunks { true }) // warm-up, as the Live screen does
            for ((index, phrase) in phrases.withIndex()) repeat(ROUNDS) { round ->
                var first = -1L
                val chunks = mutableListOf<Int>()
                started = SystemClock.elapsedRealtime()
                val audio = tts.generateWithConfigAndCallback(phrase, config, Chunks {
                    if (first < 0) first = SystemClock.elapsedRealtime() - started
                    chunks += it.size
                    true
                })
                if (round == 0 && out != null) {
                    writeWav(File(out, "$index.wav"), audio.samples, audio.sampleRate)
                    File(out, "$index.chunks").writeText(chunks.joinToString(","))
                }
                val total = SystemClock.elapsedRealtime() - started
                val seconds = audio.samples.size.toDouble() / audio.sampleRate
                val heard = listener.transcribe(resample(audio.samples, audio.sampleRate)).orEmpty()
                val errors = editDistance(words(phrase), words(heard))
                val row = JSONObject().put("chars", phrase.length).put("round", round).put("firstChunkMs", first).put("totalMs", total)
                    .put("audioMs", (seconds * 1000).toLong()).put("rtf", total / 1000.0 / seconds).put("errors", errors).put("heard", heard).put("thermal", power.currentThermalStatus).put("chunks", chunks.size)
                Log.i(TAG, row.toString())
                rows.put(row)
            }
        } finally { tts.release(); listener.stop() }
        val name = engine + (steps?.let { "-$it" } ?: "") + (label?.let { "-$it" } ?: "")
        val result = JSONObject().put("engine", name).put("device", Build.MODEL).put("threads", threads).put("loadMs", loadMs)
            .put("extra", JSONObject(config.extra ?: emptyMap<String, String>())).put("identity", identity.toJson()).put("rows", rows)
        File(target.filesDir, "tts-bench-$name.json").writeText(result.toString(2))
    }

    /**
     * Stopping: a callback that refuses the first chunk must end the generation promptly (the Live screen stops a
     * sentence this way on barge-in), and many generations and stops in a row must not grow memory. Logs the time from
     * the refused chunk to the return, and PSS before and after; `-e cycles N` (default 60).
     */
    @Test fun stopAndMemory() {
        val dir = File(target.filesDir, "voice/tts-en")
        assumeTrue(dir.isDirectory)
        fun pick(key: String) = dir.listFiles().orEmpty().filter { it.name.startsWith(key) }.minBy { it.length() }.path.let(identity::use)
        val tts = OfflineTts(config = OfflineTtsConfig().apply {
            maxNumSentences = 1
            model = OfflineTtsModelConfig().apply {
                numThreads = 2
                pocket = OfflineTtsPocketModelConfig().apply {
                    lmMain = pick("lm_main"); lmFlow = pick("lm_flow"); encoder = pick("encoder"); decoder = pick("decoder")
                    textConditioner = pick("text_conditioner"); vocabJson = pick("vocab.json"); tokenScoresJson = pick("token_scores.json")
                }
            }
        })
        val config = GenerationConfig().apply { WaveReader.readWave(pick("voice.wav")).let { referenceAudio = it.samples; referenceSampleRate = it.sampleRate } }
        val stops = mutableListOf<Long>()
        val pss = mutableListOf<Int>()
        try {
            val cycles = args.getString("cycles")?.toInt() ?: 60
            repeat(cycles) { cycle ->
                if (cycle == 2) { System.gc(); pss += android.os.Debug.getPss().toInt() } // after warm-up
                var refused = 0L
                val audio = tts.generateWithConfigAndCallback(phrases.last(), config, Chunks {
                    if (cycle % 2 == 0) return@Chunks true // every other one runs to the end
                    refused = SystemClock.elapsedRealtime()
                    false
                })
                if (cycle % 2 == 1) {
                    stops += SystemClock.elapsedRealtime() - refused
                    Log.i(TAG, "stop: returned ${stops.last()} ms after the refused chunk, ${audio.samples.size} samples")
                }
            }
            System.gc(); pss += android.os.Debug.getPss().toInt()
        } finally { tts.release() }
        stops.sort()
        val result = JSONObject().put("identity", identity.toJson()).put("stopP50Ms", stops[stops.size / 2]).put("stopMaxMs", stops.last())
            .put("pssAfterWarmupKiB", pss[0]).put("pssEndKiB", pss[1]).put("stops", JSONArray(stops))
        Log.i(TAG, "STOP " + result)
        File(target.filesDir, "tts-stop-${args.getString("save") ?: "run"}.json").writeText(result.toString(2))
    }

    /** 16-bit mono PCM WAV. */
    private fun writeWav(file: File, samples: FloatArray, rate: Int) {
        val data = java.nio.ByteBuffer.allocate(44 + samples.size * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        data.put("RIFF".toByteArray()).putInt(36 + samples.size * 2).put("WAVEfmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(samples.size * 2)
        samples.forEach { data.putShort((it.coerceIn(-1f, 1f) * 32767).toInt().toShort()) }
        file.writeBytes(data.array())
    }

    /** Linear resampling to Whisper's 16 kHz: enough for a benchmark. */
    private fun resample(input: FloatArray, from: Int): FloatArray {
        val out = FloatArray((input.size.toLong() * 16_000 / from).toInt())
        for (i in out.indices) {
            val x = i.toDouble() * from / 16_000
            val j = x.toInt().coerceAtMost(input.size - 2)
            val t = (x - j).toFloat()
            out[i] = input[j] * (1 - t) + input[j + 1] * t
        }
        return out
    }

    private companion object {
        const val TAG = "NiteTtsBench"
        const val ROUNDS = 5
    }
}
