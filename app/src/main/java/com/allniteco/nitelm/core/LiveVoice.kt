package com.allniteco.nitelm.core

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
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
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.GeneratedAudio
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsPocketModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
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
data class LiveMetrics(val loadMs: Long? = null, val asrMs: Long? = null, val firstAudioMs: Long? = null, val interruptMs: Long? = null, val firstAudioAt: Long? = null,
    /** Barge-in from the start of the speech in the microphone signal to the voice stopped. */
    val bargeInMs: Long? = null)

/**
 * NiteLM Live's audio side: the microphone (with the platform's echo canceller and noise suppressor), Silero VAD for
 * turn detection and barge-in, a streaming recognizer that transcribes while the person is still speaking (Whisper
 * after the turn when no streaming model is installed) and a local voice for speech, all through sherpa-onnx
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
    /** Echo-cancellation candidate (ledger A6): play as a voice call (IN_COMMUNICATION mode, voice-communication usage,
     *  loudspeaker), so the platform echo canceller has the voice as its reference. Off until the speaker test decides. */
    internal val communication: Boolean = false,
    /** Benchmarks: a streaming model folder other than `voice/asr-<lang>-stream`. */
    internal val streamingModel: File? = null,
    /** Benchmarks: a whole-turn model folder other than `voice/asr-<lang>-final`. */
    internal val turnModel: File? = null,
    /**
     * A pause is not always the end of what someone means to say. When speech resumes before any of the answer to the
     * previous turn has been heard, that answer is stopped and the turn continues: this gets the whole turn, previous
     * words included, to send in place of the previous one. Null: every turn is separate ([onHeard]).
     */
    private val onContinued: ((String) -> Unit)? = null,
) {
    private val _state = MutableStateFlow(LiveState.Loading)
    val state = _state.asStateFlow()
    private val _metrics = MutableStateFlow(LiveMetrics())
    val metrics = _metrics.asStateFlow()
    /** Loudness, 0..1, of what the microphone hears and of what the voice is saying. */
    @Volatile var inputLevel = 0f; private set
    @Volatile var outputLevel = 0f; private set
    /** Pitch in Hz of the last microphone frame and of the voice's current slice, or 0 when unvoiced. For display only. */
    @Volatile var inputPitch = 0f; private set
    @Volatile var outputPitch = 0f; private set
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
    /** Streaming only: a VAD that trusts a single frame of speech, and may start a turn while nothing is answered. */
    private var onsetVad: Vad? = null
    private var recognizer: OfflineRecognizer? = null
    /** Streaming recognition: [stream] is the current turn's, used only on [asrThread]. */
    private var online: OnlineRecognizer? = null
    private var stream: OnlineStream? = null
    /**
     * Optional, with streaming: a larger offline model (Parakeet TDT 0.6B, `voice/asr-<lang>-final`) that transcribes the
     * whole turn once it ends; the streaming model still decides when that is. [turnAudio] is the open stream's audio,
     * on [asrThread], so a continued turn is transcribed whole.
     */
    private var turnRecognizer: OfflineRecognizer? = null
    private val turnAudio = ArrayList<FloatArray>()
    /** The last delivered turn while none of its answer has been heard yet: the start of a continued turn. */
    @Volatile private var unanswered: String? = null
    /**
     * [asrThread]: what the open [stream] has delivered. A turn ends without closing its stream, so a continued turn decodes
     * on in it with all its context: a fresh stream misses short first words ("and", "the") after the pause.
     */
    private var kept: String? = null
    /** The current turn's words so far, for the end-of-turn decision. */
    @Volatile private var partial = ""
    internal val partialText get() = partial
    /** Tests: every microphone frame exactly as captured, before mute and VAD, so a missed turn can be replayed. */
    @Volatile internal var tap: ((ShortArray) -> Unit)? = null
    /** Playback underruns so far (gaps the listener hears). */
    internal fun underruns() = track?.underrunCount ?: 0
    /** Mic-thread turn state for streaming: audio from just before speech was detected, and silence since. */
    private val preRoll = ArrayDeque<FloatArray>()
    private var inTurn = false
    private var quietFrames = 0
    private var turnFrames = 0
    /** Mic-thread loudness of the last [LEVELS] frames and when each arrived, for timing barge-in from speech onset. */
    private val levels = FloatArray(LEVELS)
    private val levelTimes = LongArray(LEVELS)
    private var level = 0
    private var tts: OfflineTts? = null
    /** English voice (Pocket TTS): the reference recording it speaks like. */
    private var reference: GenerationConfig? = null
    @Volatile private var track: AudioTrack? = null
    private val audio = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(if (communication) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_ASSISTANT)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private var modeBefore = AudioManager.MODE_NORMAL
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
                if (communication) {
                    modeBefore = audio.mode
                    audio.mode = AudioManager.MODE_IN_COMMUNICATION
                    // A call defaults to the earpiece; Live talks out loud.
                    if (Build.VERSION.SDK_INT >= 31) audio.availableCommunicationDevices
                        .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }?.let(audio::setCommunicationDevice)
                    else @Suppress("DEPRECATION") audio.setSpeakerphoneOn(true)
                }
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
        val asr = File(root, if (bangla) "asr-bn" else "asr-en")
        val streaming = streamingModel ?: File(root, if (bangla) "asr-bn-stream" else "asr-en-stream")
        if (complete(streaming)) online = OnlineRecognizer(null, OnlineRecognizerConfig().apply {
            modelConfig = OnlineModelConfig().apply {
                transducer = OnlineTransducerModelConfig().apply {
                    encoder = pick(streaming, "encoder"); decoder = pick(streaming, "decoder"); joiner = pick(streaming, "joiner")
                }
                tokens = pick(streaming, "tokens.txt")
                numThreads = threads
            }
            decodingMethod = "greedy_search"
        }) else recognizer = OfflineRecognizer(config = OfflineRecognizerConfig().apply {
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
        val whole = turnModel ?: File(root, if (bangla) "asr-bn-final" else "asr-en-final")
        if (online != null && complete(whole)) {
            // About 900 MB while it decodes: phones without that to spare keep the streaming model's text.
            val info = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
            if (info.availMem > TURN_MODEL_BYTES) turnRecognizer = OfflineRecognizer(config = OfflineRecognizerConfig().apply {
                modelConfig = OfflineModelConfig().apply {
                    transducer = OfflineTransducerModelConfig().apply {
                        encoder = pick(whole, "encoder"); decoder = pick(whole, "decoder"); joiner = pick(whole, "joiner")
                    }
                    modelType = "nemo_transducer"
                    tokens = pick(whole, "tokens.txt")
                    numThreads = threads
                }
            }) else Log.w(TAG, "whole-turn model skipped: ${info.availMem shr 20} MB available")
        }
        fun silero(onset: Float) = Vad(config = VadModelConfig().apply {
            sileroVadModelConfig = SileroVadModelConfig().apply {
                model = pick(File(root, "vad"), "silero_vad")
                threshold = .5f
                // Streaming decides the end of a turn itself (see [hear]); Whisper takes the VAD's segment as the turn.
                minSilenceDuration = if (online != null) QUIET_S else END_OF_TURN_S
                minSpeechDuration = onset
                windowSize = WINDOW
                maxSpeechDuration = 20f
            }
            sampleRate = RATE
            numThreads = 1
        })
        vad = silero(SPEECH_ONSET_S)
        // One-syllable turns ("wait", "sure") can be speech for one frame only (ledger, spoken30b); a lower threshold
        // instead started turns on non-speech. Interrupting an answer keeps two frames, so its echo does not stop it.
        if (online != null) onsetVad = silero(ONE_FRAME_S)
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
        if (vad == null) return
        val pcm = ShortArray(WINDOW)
        val frame = FloatArray(WINDOW)
        _state.value = LiveState.Listening
        try {
            recorder.startRecording()
            while (running) {
                val n = recorder.read(pcm, 0, WINDOW)
                if (n < WINDOW) { if (n < 0) break else continue }
                tap?.invoke(pcm)
                var energy = 0.0
                for (i in 0 until WINDOW) {
                    val v = pcm[i] / 32768f
                    frame[i] = v
                    energy += v * v
                }
                if (muted) { inputLevel = 0f; inputPitch = 0f; vad?.reset(); onsetVad?.reset(); dropTurn(); continue }
                inputLevel = min(1f, sqrt(energy / WINDOW).toFloat() * 10f)
                inputPitch = if (energy / WINDOW > PITCH_FLOOR) Pitch.estimate(frame, 0, WINDOW, RATE) else 0f
                hear(frame)
            }
        } finally {
            recorder.stop()
            effects.forEach { it.release() }
            recorder.release()
        }
    }

    /**
     * One 32 ms microphone frame (tests feed recorded speech here). With a streaming recognizer, speech is transcribed
     * as it arrives, and the turn ends after [QUIET_S] of silence if the words so far sound finished, or after
     * [HESITATION_MS] more if they end on a word that needs a continuation ("and", "the", "um"). With Whisper, the
     * VAD's segment (after [END_OF_TURN_MS] of silence) is the turn.
     */
    internal fun hear(frame: FloatArray) {
        val vad = vad ?: return
        val heardAt = SystemClock.elapsedRealtime()
        levels[level % LEVELS] = sqrt(frame.fold(0.0) { sum, v -> sum + v * v } / frame.size).toFloat()
        levelTimes[level++ % LEVELS] = heardAt
        vad.acceptWaveform(frame)
        val speaking = vad.isSpeechDetected()
        if (speaking) {
            if (answering) interrupt(heardAt, speechOnset(), continuing = true)
            if (_state.value == LiveState.Listening) _state.value = LiveState.Hearing
        }
        if (online == null) {
            while (!vad.empty()) {
                val samples = vad.front().samples
                vad.pop()
                turnEnded(SystemClock.elapsedRealtime(), END_OF_TURN_MS) { transcribe(samples) }
            }
            return
        }
        while (!vad.empty()) vad.pop() // only its speech/silence decision is used
        // A turn hears speech where either VAD does (the one-frame one only while nothing is answered): a turn it started
        // must not end on the .5 VAD's silence a frame later.
        val voiced = speaking || onsetVad?.run { acceptWaveform(frame); while (!empty()) pop(); isSpeechDetected() && !answering } == true
        val copy = frame.copyOf()
        if (!inTurn) {
            preRoll.addLast(copy)
            if (preRoll.size > PRE_ROLL_FRAMES) preRoll.removeFirst()
            if (!voiced) return
            Log.i(TAG, "turn started")
            inTurn = true
            quietFrames = 0
            turnFrames = 0
            partial = "" // the end-of-turn check must not read the previous turn's words before asrThread catches up
            val audio = preRoll.toList()
            preRoll.clear()
            asrThread.execute {
                partial = ""
                if (onContinued == null || unanswered == null || kept == null) {
                    stream?.release()
                    stream = online?.createStream("")
                    kept = null
                    turnAudio.clear()
                }
                audio.forEach(::decode)
            }
            return
        }
        asrThread.execute { decode(copy) }
        quietFrames = if (voiced) 0 else quietFrames + 1
        // The VAD reports silence only after QUIET_S of it; then wait longer if the sentence sounds unfinished. Constant
        // speech-like noise (a TV) never goes quiet: a turn is cut at the VAD's own limit, as Whisper's segments are.
        val waitFrames = if (unfinished(partial)) HESITATION_MS * RATE / 1000 / WINDOW else 0
        val tooLong = ++turnFrames >= MAX_TURN_S * RATE / WINDOW
        if (!tooLong && (voiced || quietFrames <= waitFrames)) return
        inTurn = false
        val heldMs = (QUIET_S * 1000).toLong() + quietFrames * WINDOW * 1000L / RATE
        turnEnded(SystemClock.elapsedRealtime(), heldMs) {
            val stream = stream ?: return@turnEnded null
            turnRecognizer?.let { return@turnEnded transcribeWith(it, turnAudio) }
            // The model looks ahead (480 ms): without trailing silence its last chunk, the turn's last words, never decodes.
            // No inputFinished(): the stream stays open in case the turn continues.
            stream.acceptWaveform(FloatArray(TAIL_SAMPLES), RATE)
            decode(null)
            online?.getResult(stream)?.text?.trim()
        }
    }

    /** Adds [frame] (if any) to the current turn's stream and decodes what is ready; on [asrThread]. */
    private fun decode(frame: FloatArray?) {
        val online = online ?: return
        val stream = stream ?: return
        frame?.let { stream.acceptWaveform(it, RATE); if (turnRecognizer != null) turnAudio += it }
        var decoded = false
        while (online.isReady(stream)) { online.decode(stream); decoded = true }
        if (decoded) partial = online.getResult(stream).text
    }

    /** The muted microphone ends a streaming turn unheard. */
    private fun dropTurn() {
        preRoll.clear() // what was heard before muting is not the next turn's start
        if (!inTurn) return
        inTurn = false
        asrThread.execute { stream?.release(); stream = null; kept = null; turnAudio.clear() }
    }

    /** The turn is over [heldMs] after speech ended; [text] (on [asrThread]) is what was said. */
    private fun turnEnded(ended: Long, heldMs: Long, text: () -> String?) {
        if (Build.VERSION.SDK_INT >= 29 && power.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE) {
            onError(RuntimeState.ThermalRestricted.label)
            asrThread.execute { stream?.release(); stream = null; kept = null; turnAudio.clear() }
            return
        }
        _state.value = LiveState.Thinking
        asrThread.execute {
            val heard = text() ?: return@execute
            _metrics.update { it.copy(asrMs = SystemClock.elapsedRealtime() - ended) }
            Log.i(TAG, "asr ${SystemClock.elapsedRealtime() - ended} ms after $heldMs ms of silence")
            // Whisper writes noise and silence as "[BLANK_AUDIO]", "(music)" and the like: those are not a turn.
            val spoken = heard.replace(Regex("""[\[(][^\])]*[\])]"""), "").trim()
            // An open stream's text starts with what it already delivered; only the rest was said in this turn.
            val prior = kept
            val said = if (prior == null) spoken else spoken.split(' ').drop(prior.split(' ').size).joinToString(" ")
            // Decided under the lock the answer's first audio takes: either some of it has been heard (a new turn) or it is
            // stopped here before any of it plays (a continued turn), never both. Speech that began just before the turn
            // was delivered has not stopped it yet.
            val before = synchronized(lock) {
                unanswered?.takeIf { onContinued != null }
                    ?.also { if (answering && said.any { c -> c.isLetterOrDigit() }) interrupt(continuing = true) }
            }
            if (!running || said.none { it.isLetterOrDigit() }) {
                Log.i(TAG, "turn dropped: no words in \"$said\"")
                // A noise stopped the answer to the previous turn: ask it again rather than leave it unanswered.
                if (running && before != null && !answering) deliver(before, continued = true)
                else if (!answering) _state.value = LiveState.Listening
                return@execute
            }
            // Continued in its own open stream: the stream's text is the whole turn. Otherwise joined as text (Whisper).
            // The whole-turn model re-reads the earlier words too, perhaps punctuated differently.
            val whole = prior != null && before == prior && (turnRecognizer != null || spoken.startsWith(prior))
            val turn = when { before == null -> said; whole -> spoken; else -> "$before $said" }
            deliver(turn, before != null, ended - heldMs)
            // The stream carries on only from text that is exactly its own; otherwise the next turn starts a fresh one.
            kept = spoken.takeIf { online != null && turn == spoken }
        }
    }

    /** Hands a turn to the caller; [spokeUntil] is when its speech ended. On [asrThread]. */
    private fun deliver(text: String, continued: Boolean, spokeUntil: Long = SystemClock.elapsedRealtime()) {
        if (continued) Log.i(TAG, "turn continued")
        synchronized(lock) {
            answering = true
            // Measured from the end of speech, not from when the silence that follows it was long enough.
            turnEndedAt = spokeUntil
            firstAudioPending = true
            unanswered = text
        }
        if (continued) onContinued?.invoke(text) else onHeard(text)
    }

    /** The recognizer's text for a whole 16 kHz recording; null if the models are not loaded. */
    internal fun transcribe(samples: FloatArray): String? {
        (turnRecognizer ?: recognizer)?.let { return transcribeWith(it, listOf(samples)) }
        return online?.let { online ->
            val stream = online.createStream("")
            try {
                stream.acceptWaveform(samples, RATE)
                stream.acceptWaveform(FloatArray(TAIL_SAMPLES), RATE) // the silence a turn ends with
                stream.inputFinished()
                while (online.isReady(stream)) online.decode(stream)
                online.getResult(stream).text.trim()
            } finally { stream.release() }
        }
    }

    private fun transcribeWith(recognizer: OfflineRecognizer, audio: List<FloatArray>): String {
        val stream = recognizer.createStream()
        return try {
            // An offline stream takes its audio in one call: a second one aborts the process.
            val all = FloatArray(audio.sumOf { it.size })
            var at = 0
            audio.forEach { it.copyInto(all, at); at += it.size }
            stream.acceptWaveform(all, RATE)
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
                    unanswered = null
                    outputLevel = 0f; outputPitch = 0f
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
        val pitchSpan = (rate / Pitch.MIN_HZ * 2).toInt()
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
                    unanswered = null // heard: speech from now on interrupts it, as a new turn
                    val now = SystemClock.elapsedRealtime()
                    val first = now - turnEndedAt
                    _metrics.update { it.copy(firstAudioMs = first, firstAudioAt = now) }
                    Log.i(TAG, "first audio $first ms after end of speech")
                }
                _state.value = LiveState.Speaking
            }
            outputLevel = min(1f, sqrt(energy / (end - at)).toFloat() * 6f)
            // Read ahead from this slice: the lowest voices need two periods (about 29 ms) to be measured.
            outputPitch = if (energy / (end - at) > PITCH_FLOOR) Pitch.estimate(samples, at, min(samples.size - at, pitchSpan), rate) else 0f
            val written = out.write(samples, at, end - at, AudioTrack.WRITE_BLOCKING)
            if (written < 0) Log.e(TAG, "track write failed: $written")
            at = end
        }
        return true
    }

    /**
     * When the speech that is interrupting began, from the last [LEVELS] microphone frames: the start of the latest run
     * of frames well above the quiet before it (3x its median, the echo canceller's residue included). Mic thread only.
     */
    private fun speechOnset(): Long? {
        val n = minOf(level, LEVELS)
        if (n < 8) return null
        val recent = (1..n).map { level - it } // newest first
        val floor = recent.takeLast(n / 2).map { levels[it % LEVELS] }.sorted()[n / 4]
        val threshold = maxOf(floor * 3, 1e-3f)
        val run = recent.takeWhile { levels[it % LEVELS] > threshold || it == recent.first() }
        return levelTimes[run.last() % LEVELS] - WINDOW * 1000L / RATE // the frame began a frame before it arrived
    }

    /**
     * Stops the answer now: from speech heard ([detectedAt], the speech having begun at [onsetAt]) or a tap. Only speech
     * ([continuing]) may continue the previous turn; after a tap the next turn is a new one.
     */
    fun interrupt(detectedAt: Long = SystemClock.elapsedRealtime(), onsetAt: Long? = null, continuing: Boolean = false) {
        synchronized(lock) {
            if (!continuing) unanswered = null
            if (!answering) return
            answering = false
            epoch.incrementAndGet()
            track?.let { it.pause(); it.flush() }
            outputLevel = 0f; outputPitch = 0f
            val stopped = SystemClock.elapsedRealtime()
            val took = stopped - detectedAt
            _metrics.update { it.copy(interruptMs = took, bargeInMs = onsetAt?.let { stopped - it }) }
            Log.i(TAG, "interrupted in $took ms, ${onsetAt?.let { stopped - it }} ms after the speech began")
            _state.value = LiveState.Hearing
        }
        onInterrupt()
    }

    fun stop() {
        running = false
        epoch.incrementAndGet()
        audio.abandonAudioFocusRequest(focus)
        if (communication) {
            if (Build.VERSION.SDK_INT >= 31) audio.clearCommunicationDevice() else @Suppress("DEPRECATION") audio.setSpeakerphoneOn(false)
            audio.mode = modeBefore
        }
        thread(name = "live-release") {
            mic?.join(1_000)
            asrThread.shutdown()
            ttsThread.shutdown()
            // A decode still running past the wait would use freed native memory: leak the recognizers instead.
            val asrDone = asrThread.awaitTermination(5, TimeUnit.SECONDS)
            ttsThread.awaitTermination(5, TimeUnit.SECONDS)
            playThread.shutdown()
            playThread.awaitTermination(5, TimeUnit.SECONDS)
            track?.run { pause(); flush(); release() }
            if (asrDone) { stream?.release(); online?.release(); recognizer?.release(); turnRecognizer?.release() }
            vad?.release(); onsetVad?.release(); tts?.release()
        }
    }

    companion object {
        private const val TAG = "NiteLive"
        const val VOICE_DIR = "voice"
        private const val RATE = 16_000
        private const val WINDOW = 512 // 32 ms, Silero's frame
        /** Mean power under which a frame is too quiet to have a pitch worth showing (about -50 dBFS). */
        private const val PITCH_FLOOR = 1e-5
        /** Speech this long counts (and interrupts); silence this long ends a turn. */
        private const val SPEECH_ONSET_S = .064f
        /** Under one 32 ms frame: a single frame of speech starts a turn when nothing is being answered. */
        private const val ONE_FRAME_S = .016f
        internal const val END_OF_TURN_MS = 500L
        private const val END_OF_TURN_S = END_OF_TURN_MS / 1000f
        /** Streaming: silence that ends a finished-sounding turn, the extra wait after an unfinished one, and the audio
         *  kept from before speech was detected (the VAD needs some speech before it is sure). */
        internal const val QUIET_S = .2f
        internal const val HESITATION_MS = 480
        private const val PRE_ROLL_FRAMES = 25 // 800 ms: Silero is slow to trust soft onsets ("oh", "if", "I")
        /** Silence that flushes the final words: one full encoder window (650 ms for the 480 ms NeMo model) and a margin. */
        private const val TAIL_SAMPLES = RATE * 7 / 10
        private const val TURN_MODEL_BYTES = 1_536L shl 20
        private const val LEVELS = 64 // 2 s of frames
        private const val MAX_TURN_S = 20
        private val CONTINUATIONS = setOf("and", "but", "or", "so", "because", "the", "a", "an", "to", "of", "in", "on",
            "at", "for", "with", "my", "your", "is", "are", "was", "what", "how", "um", "uh", "er", "like", "if", "that",
            "এবং", "আর", "কিন্তু", "যে", "কারণ", "অথবা", "তাহলে")

        /** Whether [text] stops on a word that is rarely the last of a sentence. */
        internal fun unfinished(text: String) = text.trim().substringAfterLast(' ').lowercase() in CONTINUATIONS

        private fun pick(dir: File, key: String): String {
            val files = dir.listFiles().orEmpty().filter { it.isFile && it.name.contains(key) }
            return (files.firstOrNull { it.name.contains("int8") } ?: files.minByOrNull { it.name.length })?.path
                ?: throw IllegalStateException("Missing $key in ${dir.name}")
        }

        /** A streaming model is used only when all its files are there; a half-copied one falls back to Whisper. */
        private fun complete(dir: File) = listOf("encoder", "decoder", "joiner", "tokens.txt").all { runCatching { pick(dir, it) }.isSuccess }

        /** What is missing for a Live session in this language, or null when every model is in place. */
        fun missing(context: Context, bangla: Boolean): String? {
            val root = File(context.filesDir, VOICE_DIR)
            val asr = (if (bangla) "asr-bn" else "asr-en").let { if (complete(File(root, "$it-stream"))) "$it-stream" else it }
            val parts = listOf("vad" to "silero_vad", asr to "encoder",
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
