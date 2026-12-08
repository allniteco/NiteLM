package com.allniteco.nitelm.core

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.GeneratedAudio
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsPocketModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import com.k2fsa.sherpa.onnx.WaveReader
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.math.min
import kotlin.math.sqrt

/**
 * sherpa-onnx's native code finds the callback's `invoke([F)Ljava/lang/Integer;` by name. A Kotlin lambda only has
 * the erased `invoke(Object)`, and the lookup aborts the process; a class that implements the function type has both.
 */
private class AudioSink(private val sink: (FloatArray) -> Boolean) : (FloatArray) -> Int {
    override fun invoke(samples: FloatArray): Int = if (sink(samples)) 1 else 0
}

enum class LiveState { Loading, Listening, Hearing, Thinking, Speaking }

/** Timings of the latest turn, in milliseconds. [interruptMs] runs from the moment speech is detected to silence. */
data class LiveMetrics(val loadMs: Long? = null, val asrMs: Long? = null, val firstAudioMs: Long? = null, val interruptMs: Long? = null)

/**
 * NiteLM Live's audio side: the microphone (with the platform's echo canceller and noise suppressor), Silero VAD for
 * turn detection and barge-in, Whisper for speech recognition and a local voice for speech, all through sherpa-onnx
 * and all on the device. The answer itself comes from the active NiteLM model: [onHeard] hands over each finished
 * turn, the caller streams the answer back with [speak] and ends it with [finishAnswer]. Speech while an answer is
 * being prepared or spoken interrupts it at once ([onInterrupt]).
 *
 * Models are read from `files/voice/` (see [missing]). The callbacks run on background threads.
 */
class LiveVoice(
    private val context: Context,
    private val bangla: Boolean,
    private val onHeard: (String) -> Unit,
    private val onInterrupt: () -> Unit,
    private val onError: (String) -> Unit,
) {
    private val _state = MutableStateFlow(LiveState.Loading)
    val state = _state.asStateFlow()
    private val _metrics = MutableStateFlow(LiveMetrics())
    val metrics = _metrics.asStateFlow()
    /** Loudness, 0..1, of what the microphone hears and of what the voice is saying. */
    @Volatile var inputLevel = 0f; private set
    @Volatile var outputLevel = 0f; private set
    @Volatile var muted = false

    @Volatile private var running = true
    @Volatile private var answering = false
    @Volatile private var turnEndedAt = 0L
    @Volatile private var firstAudioPending = false
    /** Bumped by every interruption: work queued for an older answer is dropped. */
    private val epoch = AtomicInteger()
    private val lock = Any()
    private val asrThread = Executors.newSingleThreadExecutor { Thread(it, "live-asr") }
    private val ttsThread = Executors.newSingleThreadExecutor { Thread(it, "live-tts") }
    /** Playback has its own thread, so the next sentence is made while this one is heard: no gaps between them. */
    private val playThread = Executors.newSingleThreadExecutor { Thread(it, "live-play") }
    private var mic: Thread? = null
    private var vad: Vad? = null
    private var recognizer: OfflineRecognizer? = null
    private var tts: OfflineTts? = null
    /** English voice (Pocket TTS): the reference recording it speaks like. */
    private var reference: GenerationConfig? = null
    @Volatile private var track: AudioTrack? = null
    private val audio = context.getSystemService(AudioManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener { change ->
            if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                interrupt()
                onError("NiteLM Live paused because another app is using audio")
            }
        }.build()

    fun start() {
        thread(name = "live-load") {
            val started = SystemClock.elapsedRealtime()
            try {
                load()
                _metrics.update { it.copy(loadMs = SystemClock.elapsedRealtime() - started) }
                if (!running) return@thread
                // The voice's first sentence is about twice as slow as later ones: warm it up while the person speaks.
                ttsThread.execute { tts?.let { if (running) say(it, "Hello.") { running } } }
                audio.requestAudioFocus(focus)
                mic = thread(name = "live-mic", priority = Thread.MAX_PRIORITY) { listen() }
            } catch (e: Throwable) {
                Log.e(TAG, "Live voice failed to start", e)
                onError(if (e is SecurityException) "Microphone access is needed for NiteLM Live" else "The voice models could not be loaded")
            }
        }
    }

    internal fun load() {
        val root = File(context.filesDir, VOICE_DIR)
        // Hardware-aware: speech work shares the CPU with the language model, so it takes at most half the cores.
        val threads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
        vad = Vad(config = VadModelConfig().apply {
            sileroVadModelConfig = SileroVadModelConfig().apply {
                model = pick(File(root, "vad"), "silero_vad")
                threshold = .5f
                minSilenceDuration = END_OF_TURN_S
                minSpeechDuration = SPEECH_ONSET_S
                windowSize = WINDOW
                maxSpeechDuration = 20f
            }
            sampleRate = RATE
            numThreads = 1
        })
        val asr = File(root, if (bangla) "asr-bn" else "asr-en")
        recognizer = OfflineRecognizer(config = OfflineRecognizerConfig().apply {
            modelConfig = OfflineModelConfig().apply {
                whisper = OfflineWhisperModelConfig().apply {
                    encoder = pick(asr, "encoder")
                    decoder = pick(asr, "decoder")
                    language = if (bangla) "bn" else "en"
                    task = "transcribe"
                }
                tokens = pick(asr, "tokens.txt")
                numThreads = threads
            }
        })
        val voice = File(root, if (bangla) "tts-bn" else "tts-en")
        // sherpa-onnx 2 has no built-in phonemizer, so the voices read text directly: Pocket TTS (English) through its
        // own tokenizer, the Bangla VITS voice by characters.
        tts = OfflineTts(config = OfflineTtsConfig().apply {
            maxNumSentences = 1
            model = OfflineTtsModelConfig().apply {
                numThreads = min(threads, 2)
                if (bangla) vits = OfflineTtsVitsModelConfig().apply {
                    model = pick(voice, ".onnx")
                    tokens = pick(voice, "tokens.txt")
                } else pocket = OfflineTtsPocketModelConfig().apply {
                    lmMain = pick(voice, "lm_main")
                    lmFlow = pick(voice, "lm_flow")
                    encoder = pick(voice, "encoder")
                    decoder = pick(voice, "decoder")
                    textConditioner = pick(voice, "text_conditioner")
                    vocabJson = pick(voice, "vocab.json")
                    tokenScoresJson = pick(voice, "token_scores.json")
                }
            }
        })
        if (!bangla) {
            val wave = WaveReader.readWave(pick(voice, "voice.wav"))
            reference = GenerationConfig().apply { referenceAudio = wave.samples; referenceSampleRate = wave.sampleRate }
        }
    }

    @SuppressLint("MissingPermission") // The Live screen asks for the microphone before it starts a session.
    private fun listen() {
        val minimum = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        // Voice communication input turns on the device's echo canceller, so the bot does not hear itself.
        val recorder = AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, RATE, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, maxOf(minimum, RATE / 5 * 2))
        val effects = listOfNotNull(
            if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(recorder.audioSessionId) else null,
            if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(recorder.audioSessionId) else null,
        ).onEach { it.enabled = true }
        Log.i(TAG, "effects: ${effects.joinToString { it.descriptor.name }}")
        val vad = vad ?: return
        val pcm = ShortArray(WINDOW)
        val frame = FloatArray(WINDOW)
        _state.value = LiveState.Listening
        try {
            recorder.startRecording()
            while (running) {
                val n = recorder.read(pcm, 0, WINDOW)
                if (n < WINDOW) { if (n < 0) break else continue }
                var energy = 0.0
                for (i in 0 until WINDOW) {
                    val v = pcm[i] / 32768f
                    frame[i] = v
                    energy += v * v
                }
                if (muted) { inputLevel = 0f; vad.reset(); continue }
                inputLevel = min(1f, sqrt(energy / WINDOW).toFloat() * 10f)
                vad.acceptWaveform(frame)
                if (vad.isSpeechDetected()) {
                    if (answering) interrupt(SystemClock.elapsedRealtime())
                    if (_state.value == LiveState.Listening) _state.value = LiveState.Hearing
                }
                while (!vad.empty()) {
                    val samples = vad.front().samples
                    vad.pop()
                    turnEnded(samples)
                }
            }
        } finally {
            recorder.stop()
            effects.forEach { it.release() }
            recorder.release()
        }
    }

    private fun turnEnded(samples: FloatArray) {
        val ended = SystemClock.elapsedRealtime()
        if (Build.VERSION.SDK_INT >= 29 && power.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE) {
            onError(RuntimeState.ThermalRestricted.label)
            return
        }
        _state.value = LiveState.Thinking
        asrThread.execute {
            val text = transcribe(samples) ?: return@execute
            _metrics.update { it.copy(asrMs = SystemClock.elapsedRealtime() - ended) }
            Log.i(TAG, "asr ${SystemClock.elapsedRealtime() - ended} ms for ${samples.size * 1000L / RATE} ms of speech")
            // Whisper writes noise and silence as "[BLANK_AUDIO]", "(music)" and the like: those are not a turn.
            val spoken = text.replace(Regex("""[\[(][^\])]*[\])]"""), "").trim()
            if (!running || spoken.none { it.isLetterOrDigit() }) {
                if (!answering) _state.value = LiveState.Listening
                return@execute
            }
            synchronized(lock) {
                answering = true
                // Measured from the end of speech, not from when the silence that follows it was long enough.
                turnEndedAt = ended - (END_OF_TURN_S * 1000).toLong()
                firstAudioPending = true
            }
            onHeard(spoken)
        }
    }

    /** Whisper's text for 16 kHz [samples]; null if the models are not loaded. */
    internal fun transcribe(samples: FloatArray): String? {
        val recognizer = recognizer ?: return null
        val stream = recognizer.createStream()
        return try {
            stream.acceptWaveform(samples, RATE)
            recognizer.decode(stream)
            recognizer.getResult(stream).text.trim()
        } finally { stream.release() }
    }

    /** The voice's audio for [text], with its sample rate; for benchmarks and tests. */
    internal fun synthesize(text: String, firstChunk: (Long) -> Unit = {}): Pair<FloatArray, Int>? {
        val tts = tts ?: return null
        val started = SystemClock.elapsedRealtime()
        var first = true
        val audio = say(tts, text) { if (first) { first = false; firstChunk(SystemClock.elapsedRealtime() - started) }; true }
        return audio.samples to audio.sampleRate
    }

    /** Speaks [text], handing each piece of audio to [sink] as it is made; [sink] returns false to stop. */
    private fun say(tts: OfflineTts, text: String, sink: (FloatArray) -> Boolean): GeneratedAudio {
        val callback = AudioSink(sink)
        return reference?.let { tts.generateWithConfigAndCallback(text, it, callback) } ?: tts.generateWithCallback(text, 0, 1f, callback)
    }

    /** Starts an answer with no heard turn before it, so the voice can be tested on its own. */
    internal fun beginAnswer() = synchronized(lock) {
        answering = true
        turnEndedAt = SystemClock.elapsedRealtime()
        firstAudioPending = true
    }

    /** Says one piece of the current answer; ignored once the answer was interrupted. */
    fun speak(text: String) {
        val answer = epoch.get()
        Log.i(TAG, "speak ${text.length} chars, answering=$answering")
        if (!answering) return
        ttsThread.execute {
            val tts = tts ?: return@execute
            if (answer != epoch.get() || !running) return@execute
            try {
                val started = SystemClock.elapsedRealtime()
                val rate = tts.sampleRate()
                val audio = say(tts, text) { chunk ->
                    val samples = chunk.copyOf()
                    playThread.execute { play(samples, answer, rate) }
                    answer == epoch.get() && running
                }
                Log.i(TAG, "tts ${audio.samples.size} samples at ${audio.sampleRate} Hz in ${SystemClock.elapsedRealtime() - started} ms")
            } catch (e: Throwable) {
                Log.e(TAG, "speech output failed", e)
                onError("The voice could not speak")
            }
        }
    }

    /** The answer is complete: once everything queued has been said, the session listens again. */
    fun finishAnswer() {
        val answer = epoch.get()
        // After everything queued has been made (tts) and then heard (play).
        ttsThread.execute {
            playThread.execute {
                synchronized(lock) {
                    if (answer != epoch.get()) return@execute
                    answering = false
                    outputLevel = 0f
                    if (_state.value != LiveState.Hearing) _state.value = LiveState.Listening
                }
            }
        }
    }

    private fun play(samples: FloatArray, answer: Int, rate: Int): Boolean {
        val out = track ?: AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(rate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT), rate / 10 * 4))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build().also {
                track = it
                Log.i(TAG, "track state=${it.state} rate=$rate device=${it.routedDevice?.type} " +
                    "music=${audio.getStreamVolume(AudioManager.STREAM_MUSIC)}/${audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)} " +
                    "voice=${audio.getStreamVolume(AudioManager.STREAM_VOICE_CALL)} mode=${audio.mode}")
            }
        val slice = rate / 50 // 20 ms: the mouth follows the voice, and an interruption is never more than a slice late.
        var at = 0
        while (at < samples.size) {
            if (answer != epoch.get() || !running) return false
            val end = min(samples.size, at + slice)
            var energy = 0.0
            // Audio safety: samples are clamped, so a model glitch can never become a full-scale blast.
            for (i in at until end) { samples[i] = samples[i].coerceIn(-1f, 1f); energy += samples[i] * samples[i] }
            synchronized(lock) {
                if (answer != epoch.get()) return false
                if (out.playState != AudioTrack.PLAYSTATE_PLAYING) out.play()
                if (firstAudioPending) {
                    firstAudioPending = false
                    val first = SystemClock.elapsedRealtime() - turnEndedAt
                    _metrics.update { it.copy(firstAudioMs = first) }
                    Log.i(TAG, "first audio $first ms after end of speech")
                }
                _state.value = LiveState.Speaking
            }
            outputLevel = min(1f, sqrt(energy / (end - at)).toFloat() * 6f)
            val written = out.write(samples, at, end - at, AudioTrack.WRITE_BLOCKING)
            if (written < 0) Log.e(TAG, "track write failed: $written")
            at = end
        }
        return true
    }

    /** Stops the answer now: from speech heard ([detectedAt]) or a tap. */
    fun interrupt(detectedAt: Long = SystemClock.elapsedRealtime()) {
        synchronized(lock) {
            if (!answering) return
            answering = false
            epoch.incrementAndGet()
            track?.let { it.pause(); it.flush() }
            outputLevel = 0f
            val took = SystemClock.elapsedRealtime() - detectedAt
            _metrics.update { it.copy(interruptMs = took) }
            Log.i(TAG, "interrupted in $took ms")
            _state.value = LiveState.Hearing
        }
        onInterrupt()
    }

    fun stop() {
        running = false
        epoch.incrementAndGet()
        audio.abandonAudioFocusRequest(focus)
        thread(name = "live-release") {
            mic?.join(1_000)
            asrThread.shutdown()
            ttsThread.shutdown()
            asrThread.awaitTermination(5, TimeUnit.SECONDS)
            ttsThread.awaitTermination(5, TimeUnit.SECONDS)
            playThread.shutdown()
            playThread.awaitTermination(5, TimeUnit.SECONDS)
            track?.run { pause(); flush(); release() }
            vad?.release(); recognizer?.release(); tts?.release()
        }
    }

    companion object {
        private const val TAG = "NiteLive"
        const val VOICE_DIR = "voice"
        private const val RATE = 16_000
        private const val WINDOW = 512 // 32 ms, Silero's frame
        /** Speech this long counts (and interrupts); silence this long ends a turn. */
        private const val SPEECH_ONSET_S = .064f
        internal const val END_OF_TURN_MS = 500L
        private const val END_OF_TURN_S = END_OF_TURN_MS / 1000f
        private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()

        private fun pick(dir: File, key: String): String {
            val files = dir.listFiles().orEmpty().filter { it.isFile && it.name.contains(key) }
            return (files.firstOrNull { it.name.contains("int8") } ?: files.minByOrNull { it.name.length })?.path
                ?: throw IllegalStateException("Missing $key in ${dir.name}")
        }

        /** What is missing for a Live session in this language, or null when every model is in place. */
        fun missing(context: Context, bangla: Boolean): String? {
            val root = File(context.filesDir, VOICE_DIR)
            val parts = listOf("vad" to "silero_vad", (if (bangla) "asr-bn" else "asr-en") to "encoder",
                (if (bangla) "tts-bn" else "tts-en") to (if (bangla) ".onnx" else "voice.wav"))
            return parts.firstOrNull { (dir, key) -> runCatching { pick(File(root, dir), key) }.isFailure }?.first
        }

        /** Rough memory check: speech models and the language model together need about this much free. */
        fun hasMemory(context: Context): Boolean {
            val info = ActivityManager.MemoryInfo()
            context.getSystemService(ActivityManager::class.java).getMemoryInfo(info)
            return info.availMem > (900L shl 20)
        }
    }
}
