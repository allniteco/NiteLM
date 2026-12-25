package com.allniteco.nitelm

import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.allniteco.nitelm.core.LiveVoice
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineMoonshineModelConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.k2fsa.sherpa.onnx.OfflineOmnilingualAsrCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import com.k2fsa.sherpa.onnx.WaveReader
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Speech recognition accuracy and latency on recorded speech, for choosing the Live recognizer. A test set is
 * `files/asr-bench/<set>/list.tsv` (wav file, reference text) with 16 kHz wavs; the engine is `whisper` (the Live
 * screen's current batch recognizer, run once the utterance is over) or a streaming transducer in
 * `files/asr-models/<name>/`, fed in 100 ms chunks as a microphone would. Latency is what remains after the last
 * sample: Whisper's whole run, or the streaming recognizer's flush. Engine `live` runs the Live screen's own listening
 * (`LiveVoice.hear`: VAD, streaming recognition, end-of-turn decision) in real time, followed by silence: its latency
 * runs from the end of speech (the last 32 ms frame within 26 dB of the loudest; recordings end in silence) to the
 * heard turn, end-of-turn wait included, and `turns` > 1 means the
 * utterance was cut into several turns. Arguments: `-e set`, `-e engine`, `-e limit`.
 * Results go to logcat (NiteAsrBench) and `files/asr-bench-<set>-<engine>.json`.
 */
@RunWith(AndroidJUnit4::class)
class AsrBenchmarkTest {
    private val target = InstrumentationRegistry.getInstrumentation().targetContext
    private val args = InstrumentationRegistry.getArguments()
    private val identity = BenchIdentity()

    @Test fun benchmark() {
        assertEquals(2, editDistance(words("The cat, sat."), words("a cat sat on")))
        val set = args.getString("set") ?: "en-clean"
        val engine = args.getString("engine") ?: "whisper"
        val dir = File(target.filesDir, "asr-bench/$set")
        assumeTrue("no test set $dir", File(dir, "list.tsv").exists())
        val items = File(dir, "list.tsv").readLines().filter { it.isNotBlank() }.map { it.split('\t', limit = 2) }
            .take(args.getString("limit")?.toInt() ?: Int.MAX_VALUE)
        val bangla = set.startsWith("bn")
        var turns = 0
        val recognize: (FloatArray) -> Triple<String, Long, Long> = when (engine) {
            "whisper" -> whisper(bangla)
            "live" -> live(bangla) { turns++ }
            else -> when {
                engine.startsWith("omni") -> omnilingual(engine)
                engine.startsWith("moonshine") -> moonshine(engine)
                engine.startsWith("whisper-") -> whisper(bangla, File(target.filesDir, "asr-models/$engine"))
                engine.startsWith("parakeet") && "stream" !in engine -> transducer(engine)
                else -> streaming(engine)
            }
        }
        val power = target.getSystemService(PowerManager::class.java)
        val rows = JSONArray()
        var errors = 0
        var total = 0
        var audioMs = 0L
        var computeMs = 0L
        val latencies = mutableListOf<Long>()
        recognize(FloatArray(16_000)) // warm-up
        var cut = 0
        for ((file, reference) in items) {
            turns = 0
            val wave = WaveReader.readWave(File(dir, file).path)
            check(wave.sampleRate == 16_000) { "$file is ${wave.sampleRate} Hz" }
            val started = SystemClock.elapsedRealtime()
            val (heard, latency, slowestChunk) = recognize(wave.samples)
            val compute = SystemClock.elapsedRealtime() - started
            val ref = words(reference)
            val e = editDistance(ref, words(heard))
            if (turns > 1) cut++
            errors += e; total += ref.size; audioMs += wave.samples.size / 16; computeMs += compute; latencies += latency
            rows.put(JSONObject().put("file", file).put("ref", reference).put("hyp", heard).put("errors", e).put("words", ref.size)
                .put("audioMs", wave.samples.size / 16).put("latencyMs", latency).put("computeMs", compute).put("slowestChunkMs", slowestChunk).put("turns", turns).put("thermal", power.currentThermalStatus))
            Log.i(TAG, "$file e=$e/${ref.size} latency=$latency | $heard")
        }
        latencies.sort()
        val result = JSONObject().put("set", set).put("engine", engine).put("identity", identity.toJson())
            .put("threads", args.getString("threads")?.toInt() ?: (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)).put("device", Build.MODEL).put("utterances", items.size)
            .put("wer", errors.toDouble() / total).put("words", total)
            .put("latencyP50Ms", latencies[latencies.size / 2]).put("latencyP95Ms", latencies[(latencies.size * 95 / 100).coerceAtMost(latencies.size - 1)])
            .put("rtf", computeMs.toDouble() / audioMs).put("cutUtterances", cut).put("thermal", power.currentThermalStatus).put("rows", rows)
        Log.i(TAG, "SUMMARY " + JSONObject(result.toString()).apply { remove("rows") })
        File(target.filesDir, "asr-bench-$set-$engine${args.getString("stream")?.let { "-$it" } ?: ""}.json").writeText(result.toString(2))
    }

    /** Whisper as the Live screen used it before streaming (`files/voice/asr-en` or `asr-bn`), built here directly:
     *  LiveVoice prefers a streaming model when one is installed. */
    private fun whisper(bangla: Boolean, dir: File = File(target.filesDir, "voice/" + if (bangla) "asr-bn" else "asr-en")): (FloatArray) -> Triple<String, Long, Long> {
        assumeTrue("no Whisper in $dir", dir.isDirectory)
        fun pick(key: String) = dir.listFiles().orEmpty().filter { it.name.contains(key) }.let { f -> f.firstOrNull { "int8" in it.name } ?: f.minBy { it.name.length } }.path.let(identity::use)
        val recognizer = OfflineRecognizer(config = OfflineRecognizerConfig().apply {
            modelConfig = OfflineModelConfig().apply {
                whisper = OfflineWhisperModelConfig().apply {
                    encoder = pick("encoder"); decoder = pick("decoder"); language = if (bangla) "bn" else "en"; task = "transcribe"
                }
                tokens = pick("tokens.txt")
                numThreads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
            }
        })
        return { samples ->
            val started = SystemClock.elapsedRealtime()
            val stream = recognizer.createStream()
            val text = try { stream.acceptWaveform(samples, 16_000); recognizer.decode(stream); recognizer.getResult(stream).text.trim() } finally { stream.release() }
            val ms = SystemClock.elapsedRealtime() - started
            Triple(text, ms, ms)
        }
    }

    /** An offline NeMo transducer (Parakeet TDT) in `files/asr-models/<name>/` (encoder, decoder, joiner, tokens.txt), run
     *  once the utterance is over, like Whisper. */
    private fun transducer(name: String): (FloatArray) -> Triple<String, Long, Long> {
        val dir = File(target.filesDir, "asr-models/$name")
        fun pick(key: String) = dir.listFiles().orEmpty().filter { it.name.startsWith(key) && it.extension == "onnx" }.minBy { it.length() }.path.let(identity::use)
        val recognizer = OfflineRecognizer(config = OfflineRecognizerConfig().apply {
            modelConfig = OfflineModelConfig().apply {
                transducer = OfflineTransducerModelConfig().apply { encoder = pick("encoder"); decoder = pick("decoder"); joiner = pick("joiner") }
                modelType = "nemo_transducer"
                tokens = identity.use(File(dir, "tokens.txt").path)
                numThreads = args.getString("threads")?.toInt() ?: (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
            }
        })
        return { samples ->
            val started = SystemClock.elapsedRealtime()
            val stream = recognizer.createStream()
            val text = try { stream.acceptWaveform(samples, 16_000); recognizer.decode(stream); recognizer.getResult(stream).text.trim() } finally { stream.release() }
            val ms = SystemClock.elapsedRealtime() - started
            Triple(text, ms, ms)
        }
    }

    /** An offline Moonshine v2 model in `files/asr-models/<name>/` (encoder*, merged decoder*, tokens.txt), run once the
     *  utterance is over, like Whisper. */
    private fun moonshine(name: String): (FloatArray) -> Triple<String, Long, Long> {
        val dir = File(target.filesDir, "asr-models/$name")
        fun pick(key: String) = dir.listFiles().orEmpty().filter { key in it.name && it.extension in setOf("onnx", "ort") }.minBy { it.length() }.path.let(identity::use)
        val recognizer = OfflineRecognizer(config = OfflineRecognizerConfig().apply {
            modelConfig = OfflineModelConfig().apply {
                moonshine = OfflineMoonshineModelConfig().apply { encoder = pick("encoder"); mergedDecoder = pick("decoder") }
                tokens = identity.use(File(dir, "tokens.txt").path)
                numThreads = args.getString("threads")?.toInt() ?: (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
            }
        })
        return { samples ->
            val started = SystemClock.elapsedRealtime()
            val stream = recognizer.createStream()
            val text = try { stream.acceptWaveform(samples, 16_000); recognizer.decode(stream); recognizer.getResult(stream).text.trim() } finally { stream.release() }
            val ms = SystemClock.elapsedRealtime() - started
            Triple(text, ms, ms)
        }
    }

    /** An offline Omnilingual ASR CTC model in `files/asr-models/<name>/` (model*.onnx, tokens.txt), run once the
     *  utterance is over, like Whisper. */
    private fun omnilingual(name: String): (FloatArray) -> Triple<String, Long, Long> {
        val dir = File(target.filesDir, "asr-models/$name")
        val recognizer = OfflineRecognizer(config = OfflineRecognizerConfig().apply {
            modelConfig = OfflineModelConfig().apply {
                omnilingual = OfflineOmnilingualAsrCtcModelConfig().apply {
                    model = dir.listFiles().orEmpty().filter { it.extension == "onnx" }.minBy { it.length() }.path.let(identity::use)
                }
                tokens = identity.use(File(dir, "tokens.txt").path)
                numThreads = args.getString("threads")?.toInt() ?: (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
            }
        })
        return { samples ->
            val started = SystemClock.elapsedRealtime()
            val stream = recognizer.createStream()
            val text = try { stream.acceptWaveform(samples, 16_000); recognizer.decode(stream); recognizer.getResult(stream).text.trim() } finally { stream.release() }
            val ms = SystemClock.elapsedRealtime() - started
            Triple(text, ms, ms)
        }
    }

    /** One Live session holds the speech models at a time: without this the next test would wait for them forever. */
    private var live: LiveVoice? = null
    @org.junit.After fun releaseLive() { live?.stop() }

    /** The Live screen's listening, fed [samples] in real time and then silence until the turn is heard. */
    private fun live(bangla: Boolean, onTurn: () -> Unit): (FloatArray) -> Triple<String, Long, Long> {
        val heard = java.util.concurrent.LinkedBlockingQueue<Pair<String, Long>>()
        // `-e stream <asr-models folder>`: the Live path with another streaming recognizer.
        val streamDir = args.getString("stream")?.let { File(target.filesDir, "asr-models/$it") }
        streamDir?.listFiles()?.filter { it.extension == "onnx" || it.name == "tokens.txt" }?.forEach { identity.use(it.path) }
        val voice = LiveVoice(target, bangla, { heard.put(it to SystemClock.elapsedRealtime()) }, {}, {}, streamingModel = streamDir)
        live = voice
        voice.load()
        recordVoiceFiles(identity, target.filesDir, bangla)
        return { samples ->
            val (parts, speechEnd) = feedLive(voice, samples, heard)
            parts.forEach { onTurn() }
            Triple(parts.joinToString(" ") { it.first }, (parts.lastOrNull()?.second ?: speechEnd) - speechEnd, 0L)
        }
    }

    private fun streaming(name: String): (FloatArray) -> Triple<String, Long, Long> {
        val dir = File(target.filesDir, "asr-models/$name")
        fun pick(key: String) = dir.listFiles().orEmpty().filter { it.name.startsWith(key) && it.extension == "onnx" }
            .minBy { it.length() }.path.let(identity::use) // the int8 file when both exist
        val recognizer = OnlineRecognizer(null, OnlineRecognizerConfig().apply {
            modelConfig = OnlineModelConfig().apply {
                transducer = OnlineTransducerModelConfig().apply { encoder = pick("encoder"); decoder = pick("decoder"); joiner = pick("joiner") }
                tokens = identity.use(File(dir, "tokens.txt").path)
                numThreads = args.getString("threads")?.toInt() ?: (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
            }
            decodingMethod = "greedy_search"
        })
        return { samples ->
            val stream = recognizer.createStream("")
            var slowest = 0L
            try {
                // Real time: one 100 ms chunk at a time, decoded as soon as the recognizer has enough of it.
                for (from in samples.indices step CHUNK) {
                    val started = SystemClock.elapsedRealtime()
                    stream.acceptWaveform(samples.copyOfRange(from, minOf(from + CHUNK, samples.size)), 16_000)
                    while (recognizer.isReady(stream)) recognizer.decode(stream)
                    slowest = maxOf(slowest, SystemClock.elapsedRealtime() - started)
                }
                val ended = SystemClock.elapsedRealtime()
                // The model looks a little ahead: flush with trailing silence, as the microphone would deliver.
                stream.acceptWaveform(FloatArray(TAIL), 16_000)
                stream.inputFinished()
                while (recognizer.isReady(stream)) recognizer.decode(stream)
                Triple(recognizer.getResult(stream).text.trim(), SystemClock.elapsedRealtime() - ended, slowest)
            } finally { stream.release() }
        }
    }

    private companion object {
        const val TAG = "NiteAsrBench"
        const val CHUNK = 1_600
        const val TAIL = 11_200 // 700 ms: one full encoder window of the 480 ms NeMo model; 300 ms cut final words (ledger)
    }
}

private const val FRAME = 512

/**
 * Feeds 16 kHz [samples] to the Live screen's listening in real time, as the microphone would, then 1.5 s of silence,
 * and collects the turns it hears (text, time heard). Returns them with the time the speech ended: the last frame
 * within 26 dB of the loudest, since recordings end in silence.
 */
internal fun feedLive(voice: LiveVoice, samples: FloatArray, heard: java.util.concurrent.BlockingQueue<Pair<String, Long>>): Pair<List<Pair<String, Long>>, Long> {
    val padded = samples + FloatArray(16_000 * 3 / 2)
    val loudness = (0 until samples.size / FRAME).map { f -> (0 until FRAME).sumOf { samples[f * FRAME + it].toDouble().let { v -> v * v } } }
    val lastSpeech = (loudness.indexOfLast { it >= loudness.max() / 400 } + 1) * FRAME
    val start = SystemClock.elapsedRealtime()
    var speechEnd = 0L
    for ((i, from) in (0 until padded.size - FRAME step FRAME).withIndex()) {
        SystemClock.sleep((start + i * FRAME / 16 - SystemClock.elapsedRealtime()).coerceAtLeast(0))
        voice.hear(padded.copyOfRange(from, from + FRAME))
        if (from < lastSpeech) speechEnd = SystemClock.elapsedRealtime()
    }
    return generateSequence { heard.poll(300, java.util.concurrent.TimeUnit.MILLISECONDS) }.toList() to speechEnd
}

/** Lower-case words without punctuation; Bangla vowel signs are marks, not letters, so marks are kept. */
internal fun words(text: String) = text.lowercase().map { c ->
    if (c.isLetterOrDigit() || c == '\'' || Character.getType(c).let { it == Character.NON_SPACING_MARK.toInt() || it == Character.COMBINING_SPACING_MARK.toInt() }) c else ' '
}.joinToString("").split(' ').filter { it.isNotEmpty() }

internal fun editDistance(a: List<String>, b: List<String>): Int {
    var row = IntArray(b.size + 1) { it }
    for (i in a.indices) {
        val next = IntArray(b.size + 1).also { it[0] = i + 1 }
        for (j in b.indices) next[j + 1] = minOf(row[j + 1] + 1, next[j] + 1, row[j] + if (a[i] == b[j]) 0 else 1)
        row = next
    }
    return row[b.size]
}
