package com.allniteco.nitelm.core

import android.app.ActivityManager
import android.content.Context
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.concurrent.withLock
import kotlin.math.min
import kotlin.math.sqrt

/** [Ended]: the session is over for good; the microphone is off until a new session is started. */
enum class LiveState { Loading, Listening, Hearing, Thinking, Speaking, Ended }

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
 * Models are read from `files/voice/` (see [missing]).
 *
 * A session runs once: it ends on [stop], or by itself ([onEnded]) when it loses the microphone or the audio, and a new
 * one is needed to listen again. What it holds is released exactly once, after its last use:
 * - each worker thread releases what only it touches, as its last task; no wait for one has a time limit, because
 *   sherpa-onnx cannot be interrupted and freeing a model during a call crashes the app;
 * - the control thread loads first and retires last, so a session closed while loading retires what the load made;
 * - [gate] admits the next session's models only when this one's are gone.
 */
class LiveVoice internal constructor(
    private val platform: LivePlatform,
    private val onHeard: (String) -> Unit,
    private val onInterrupt: () -> Unit,
    private val onError: (String) -> Unit,
    /**
     * A pause is not always the end of what someone means to say. When speech resumes before any of the answer to the
     * previous turn has been heard, that answer is stopped and the turn continues: this gets the whole turn, previous
     * words included, to send in place of the previous one. Null: every turn is separate ([onHeard]).
     */
    private val onContinued: ((String) -> Unit)? = null,
    /** The session ended by itself, for this reason: nothing more will be heard or said. Null: [onError] gets it. */
    private val onEnded: ((String) -> Unit)? = null,
    /** Where the callbacks run. With the thread that calls [stop], none runs once [stop] has returned. */
    private val callbacks: Executor = Executor { it.run() },
    private val gate: SessionGate = sessions,
) {
    /**
     * [communication]: echo-cancellation candidate (ledger A6): play as a voice call (IN_COMMUNICATION mode,
     * voice-communication usage, loudspeaker), so the platform echo canceller has the voice as its reference. Off until the
     * speaker test decides. [streamingModel], [turnModel]: benchmarks, model folders other than `voice/asr-<lang>-stream`
     * and `voice/asr-<lang>-final`.
     */
    constructor(context: Context, bangla: Boolean, onHeard: (String) -> Unit, onInterrupt: () -> Unit, onError: (String) -> Unit,
        communication: Boolean = false, streamingModel: File? = null, turnModel: File? = null, onContinued: ((String) -> Unit)? = null,
        onEnded: ((String) -> Unit)? = null, callbacks: Executor = Executor { it.run() }) :
        this(AndroidLivePlatform(context.applicationContext, bangla, communication, streamingModel, turnModel),
            onHeard, onInterrupt, onError, onContinued, onEnded, callbacks)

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

    /** False from the moment the session ends; it never becomes true again. */
    @Volatile private var running = true
    private val ended = AtomicBoolean()
    /** [stop] was called: the caller is gone. */
    @Volatile private var abandoned = false
    @Volatile private var answering = false
    @Volatile private var turnEndedAt = 0L
    @Volatile private var firstAudioPending = false
    /** Bumped by every interruption: work queued for an older answer is dropped. */
    private val epoch = AtomicInteger()
    private val lock = Any()
    /** Loads the models, opens the audio and, as its last task, retires the session. */
    private val controlThread = worker("live-control")
    private val asrThread = worker("live-asr")
    private val ttsThread = worker("live-tts")
    /** Playback has its own thread, so the next sentence is made while this one is heard: no gaps between them. */
    private val playThread = worker("live-play")
    /** On [controlThread]. */
    private var mic: Thread? = null
    /** Guards [microphone], so the recorder is never started after the session ended, nor stopped after its release. */
    private val micLock = Any()
    private var microphone: LiveMicrophone? = null
    /** Guards the VADs: held for one frame at a time. */
    private val hearing = Any()
    private var vad: SpeechDetector? = null
    /** Streaming only: a VAD that trusts a single frame of speech, and may start a turn while nothing is answered. */
    private var onsetVad: SpeechDetector? = null
    private var recognizer: WholeRecognizer? = null
    /** Streaming recognition: [stream] is the current turn's, used only on [asrThread]. */
    private var online: StreamingRecognizer? = null
    private var stream: RecognizerStream? = null
    /**
     * Optional, with streaming: a larger offline model (Parakeet TDT 0.6B, `voice/asr-<lang>-final`) that transcribes the
     * whole turn once it ends; the streaming model still decides when that is. [turnAudio] is the open stream's audio,
     * on [asrThread], so a continued turn is transcribed whole.
     */
    private var turnRecognizer: WholeRecognizer? = null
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
    internal fun underruns() = synchronized(lock) { speaker?.underruns ?: 0 }
    /** Mic-thread turn state for streaming: audio from just before speech was detected, and silence since. */
    private val preRoll = ArrayDeque<FloatArray>()
    private var inTurn = false
    private var quietFrames = 0
    private var turnFrames = 0
    /** Mic-thread loudness of the last [LEVELS] frames and when each arrived, for timing barge-in from speech onset. */
    private val levels = FloatArray(LEVELS)
    private val levelTimes = LongArray(LEVELS)
    private var level = 0
    private var tts: LiveTts? = null
    /** Made, played and released on [playThread]; other threads only silence it, under [lock]. */
    private var speaker: LiveSpeaker? = null

    fun start() = controlThread.post({ e -> broke(if (e is SecurityException) NO_MICROPHONE else "The voice models could not be loaded", e) }) {
        val started = SystemClock.elapsedRealtime()
        if (mic != null || !open()) return@post
        _metrics.update { it.copy(loadMs = SystemClock.elapsedRealtime() - started) }
        // The voice's first sentence is about twice as slow as later ones: warm it up while the person speaks.
        ttsThread.post({ Log.w(TAG, "voice warm-up failed", it) }) { tts?.say("Hello.") { running } }
        if (!platform.takeAudio(::end)) return@post end(AUDIO_TAKEN)
        mic = thread(name = "live-mic", priority = Thread.MAX_PRIORITY) { listen() }
    }

    /** Loads the models without listening, for benchmarks and tests. */
    internal fun load() { controlThread.ask { open() } }

    /** On [controlThread]: waits for the previous session's models to be gone, then loads; false if the session ended first. */
    private fun open(): Boolean {
        if (tts != null) return true
        if (!gate.enter(this) { running }) return false
        val models = platform.load { running }
        synchronized(hearing) { vad = models.vad; onsetVad = models.onsetVad }
        online = models.online; recognizer = models.offline; turnRecognizer = models.turn; tts = models.voice
        return true
    }

    private fun worker(name: String): ExecutorService = Executors.newSingleThreadExecutor { Thread(it, name) }

    /** Queues [task]; once the session has ended it is dropped. What it throws goes to [failed]: uncaught, it would end the app. */
    private fun ExecutorService.post(failed: (Throwable) -> Unit = { broke("NiteLM Live stopped working. Tap Resume to try again", it) }, task: () -> Unit) {
        try {
            execute { if (running) try { task() } catch (e: Throwable) { if (running) failed(e) else Log.w(TAG, "failed after the session ended", e) } }
        } catch (_: RejectedExecutionException) { Log.i(TAG, "work dropped: the session is over") }
    }

    /** Runs [task] on this thread, which owns what it uses, and waits for it. Not for the main thread. */
    private fun <T> ExecutorService.ask(task: () -> T): T =
        try { submit(task).get() } catch (e: ExecutionException) { throw e.cause ?: e }

    /** Nothing overwrites [LiveState.Ended]. */
    private fun show(state: LiveState) = _state.update { if (it == LiveState.Ended) it else state }

    private fun tell(callback: () -> Unit) = callbacks.execute { if (running) callback() }

    private fun broke(message: String, e: Throwable) { Log.e(TAG, message, e); end(message) }

    /** Ends the session, once; [reason] is for the caller, null when it asked for this itself. Never blocks. */
    private fun end(reason: String?) {
        if (!ended.compareAndSet(false, true)) return
        Log.i(TAG, "session ended: ${reason ?: "stopped"}")
        running = false
        epoch.incrementAndGet()
        _state.value = LiveState.Ended
        gate.wake()
        controlThread.finish(::retire)
        if (reason != null) callbacks.execute { if (!abandoned) (onEnded ?: onError)(reason) }
    }

    /** Ends the session and releases everything it holds, in the background; no callback starts afterwards (see [callbacks]). */
    fun stop() {
        abandoned = true
        end(null)
    }

    /** The control thread's last task. Capture and sound stop first; the models follow as each thread finishes with them. */
    private fun retire() {
        synchronized(micLock) { microphone?.let { attempt("stopping the microphone") { it.halt() } } }
        synchronized(lock) {
            answering = false
            speaker?.let { attempt("silencing the voice") { it.silence() } }
            outputLevel = 0f; outputPitch = 0f
        }
        attempt("giving the audio back") { platform.giveAudioBack() }
        asrThread.finish {
            stream?.let { attempt("releasing the stream", it::release) }
            online?.let { attempt("releasing the recognizer", it::release) }
            recognizer?.let { attempt("releasing the recognizer", it::release) }
            turnRecognizer?.let { attempt("releasing the turn recognizer", it::release) }
            stream = null; online = null; recognizer = null; turnRecognizer = null
        }
        ttsThread.finish { tts?.let { attempt("releasing the voice", it::release) }; tts = null }
        mic?.join()
        synchronized(hearing) {
            vad?.let { attempt("releasing the VAD", it::release) }
            onsetVad?.let { attempt("releasing the VAD", it::release) }
            vad = null; onsetVad = null
        }
        asrThread.awaitEnd()
        ttsThread.awaitEnd()
        playThread.finish { dropSpeaker() } // only now: synthesis queues playback
        playThread.awaitEnd()
        gate.leave(this)
        Log.i(TAG, "session released")
    }

    /**
     * [release] is the thread's last task: whatever was queued before it has run, and [post] drops what comes after. The
     * thread shuts itself down: a shutdown from outside, while another thread's first task is still creating the worker,
     * leaves the pool with a queued [release] and nobody to run it.
     */
    private fun ExecutorService.finish(release: () -> Unit) = execute { try { release() } finally { shutdown() } }

    private fun ExecutorService.awaitEnd() { awaitTermination(Long.MAX_VALUE, TimeUnit.NANOSECONDS) }

    /** On [playThread]. */
    private fun dropSpeaker() = synchronized(lock) {
        speaker?.let { attempt("releasing the speaker", it::release) }
        speaker = null
    }

    /** The microphone thread: it alone makes, reads and releases the recorder. */
    private fun listen() {
        var recorder: LiveMicrophone? = null
        try {
            if (!running) return
            recorder = platform.microphone()
            synchronized(micLock) {
                if (!running) return
                recorder.start { end(MIC_SILENCED) }
                microphone = recorder
            }
            show(LiveState.Listening)
            val pcm = ShortArray(WINDOW)
            val frame = FloatArray(WINDOW)
            while (fill(recorder, pcm)) {
                tap?.invoke(pcm)
                var energy = 0.0
                for (i in 0 until WINDOW) {
                    val v = pcm[i] / 32768f
                    frame[i] = v
                    energy += v * v
                }
                if (muted) {
                    inputLevel = 0f; inputPitch = 0f
                    synchronized(hearing) { vad?.reset(); onsetVad?.reset(); dropTurn() }
                    continue
                }
                inputLevel = min(1f, sqrt(energy / WINDOW).toFloat() * 10f)
                inputPitch = if (energy / WINDOW > PITCH_FLOOR) Pitch.estimate(frame, 0, WINDOW, RATE) else 0f
                hear(frame)
            }
        } catch (e: Throwable) {
            broke(if (e is SecurityException) NO_MICROPHONE else "The microphone stopped working. Tap Resume to try again", e)
        } finally {
            inputLevel = 0f; inputPitch = 0f
            synchronized(micLock) {
                microphone = null
                recorder?.let { attempt("stopping the microphone") { it.halt() } }
            }
            recorder?.let { attempt("releasing the microphone") { it.release() } }
        }
    }

    /** Reads one whole frame, in as many parts as it comes; false once the session has ended. */
    private fun fill(recorder: LiveMicrophone, pcm: ShortArray): Boolean {
        var filled = 0
        var empty = 0
        while (running && filled < pcm.size) {
            val n = recorder.read(pcm, filled, pcm.size - filled)
            if (!running) break
            check(n >= 0) { "microphone read failed: $n" }
            // A blocking read that keeps returning nothing is a recorder that stopped by itself.
            if (n == 0) check(++empty < EMPTY_READS) { "the microphone gives no audio" } else empty = 0
            filled += n
        }
        return running
    }

    /**
     * One 32 ms microphone frame (tests feed recorded speech here). With a streaming recognizer, speech is transcribed
     * as it arrives, and the turn ends after [QUIET_S] of silence if the words so far sound finished, or after
     * [HESITATION_MS] more if they end on a word that needs a continuation ("and", "the", "um"). With Whisper, the
     * VAD's segment (after [END_OF_TURN_MS] of silence) is the turn.
     */
    internal fun hear(frame: FloatArray) = synchronized(hearing) { if (running) follow(frame) }

    private fun follow(frame: FloatArray) {
        val vad = vad ?: return
        val heardAt = SystemClock.elapsedRealtime()
        levels[level % LEVELS] = sqrt(frame.fold(0.0) { sum, v -> sum + v * v } / frame.size).toFloat()
        levelTimes[level++ % LEVELS] = heardAt
        vad.accept(frame)
        val speaking = vad.speaking
        if (speaking) {
            if (answering) interrupt(heardAt, speechOnset(), continuing = true)
            if (_state.value == LiveState.Listening) show(LiveState.Hearing)
        }
        if (online == null) {
            while (true) {
                val samples = vad.segment() ?: break
                turnEnded(SystemClock.elapsedRealtime(), END_OF_TURN_MS) { transcribeNow(samples) }
            }
            return
        }
        while (vad.segment() != null) { } // only its speech/silence decision is used
        // A turn hears speech where either VAD does (the one-frame one only while nothing is answered): a turn it started
        // must not end on the .5 VAD's silence a frame later.
        val voiced = speaking || onsetVad?.run { accept(frame); while (segment() != null) { }; this.speaking && !answering } == true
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
            asrThread.post {
                partial = ""
                if (onContinued == null || unanswered == null || kept == null) {
                    forgetTurn()
                    stream = online?.open()
                }
                audio.forEach(::decode)
            }
            return
        }
        asrThread.post { decode(copy) }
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
            stream.accept(FloatArray(TAIL_SAMPLES))
            decode(null)
            stream.text.trim()
        }
    }

    /** Adds [frame] (if any) to the current turn's stream and decodes what is ready; on [asrThread]. */
    private fun decode(frame: FloatArray?) {
        val stream = stream ?: return
        frame?.let { stream.accept(it); if (turnRecognizer != null) turnAudio += it }
        if (stream.decode()) partial = stream.text
    }

    /** On [asrThread]. */
    private fun forgetTurn() { stream?.release(); stream = null; kept = null; turnAudio.clear() }

    /** The muted microphone ends a streaming turn unheard. */
    private fun dropTurn() {
        preRoll.clear() // what was heard before muting is not the next turn's start
        if (!inTurn) return
        inTurn = false
        asrThread.post { forgetTurn() }
    }

    /** The turn is over [heldMs] after speech ended; [text] (on [asrThread]) is what was said. */
    private fun turnEnded(ended: Long, heldMs: Long, text: () -> String?) {
        if (platform.tooHot) {
            tell { onError(RuntimeState.ThermalRestricted.label) }
            asrThread.post { forgetTurn() }
            return
        }
        show(LiveState.Thinking)
        asrThread.post {
            val heard = text() ?: return@post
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
                else if (!answering) show(LiveState.Listening)
                return@post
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
        tell { if (continued) onContinued?.invoke(text) else onHeard(text) }
    }

    /** The recognizer's text for a whole 16 kHz recording; null if the models are not loaded. */
    internal fun transcribe(samples: FloatArray): String? = asrThread.ask { transcribeNow(samples) }

    private fun transcribeNow(samples: FloatArray): String? {
        (turnRecognizer ?: recognizer)?.let { return transcribeWith(it, listOf(samples)) }
        return online?.let { online ->
            val stream = online.open()
            try {
                stream.accept(samples)
                stream.accept(FloatArray(TAIL_SAMPLES)) // the silence a turn ends with
                stream.finish()
                stream.decode()
                stream.text.trim()
            } finally { stream.release() }
        }
    }

    private fun transcribeWith(recognizer: WholeRecognizer, audio: List<FloatArray>): String {
        val all = FloatArray(audio.sumOf { it.size })
        var at = 0
        audio.forEach { it.copyInto(all, at); at += it.size }
        return recognizer.transcribe(all)
    }

    /** The voice's audio for [text], with its sample rate; for benchmarks and tests. */
    internal fun synthesize(text: String, firstChunk: (Long) -> Unit = {}): Pair<FloatArray, Int>? = ttsThread.ask {
        val tts = tts ?: return@ask null
        val started = SystemClock.elapsedRealtime()
        var first = true
        val audio = tts.say(text) { if (first) { first = false; firstChunk(SystemClock.elapsedRealtime() - started) }; true }
        audio to tts.rate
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
        ttsThread.post({ unspoken(it) }) {
            val tts = tts ?: return@post
            if (answer != epoch.get()) return@post
            val started = SystemClock.elapsedRealtime()
            val rate = tts.rate
            val audio = tts.say(text) { chunk ->
                val samples = chunk.copyOf()
                playThread.post({ dropSpeaker(); unspoken(it) }) { play(samples, answer, rate) }
                answer == epoch.get() && running
            }
            Log.i(TAG, "tts ${audio.size} samples at $rate Hz in ${SystemClock.elapsedRealtime() - started} ms")
        }
    }

    private fun unspoken(e: Throwable) {
        Log.e(TAG, "speech output failed", e)
        tell { onError("The voice could not speak") }
    }

    /** The answer is complete: once everything queued has been said, the session listens again. */
    fun finishAnswer() {
        val answer = epoch.get()
        // After everything queued has been made (tts) and then heard (play).
        ttsThread.post {
            playThread.post {
                synchronized(lock) {
                    if (answer != epoch.get()) return@post
                    answering = false
                    unanswered = null
                    outputLevel = 0f; outputPitch = 0f
                    if (_state.value != LiveState.Hearing) show(LiveState.Listening)
                }
            }
        }
    }

    private fun play(samples: FloatArray, answer: Int, rate: Int) {
        val out = speaker ?: platform.speaker(rate).also { synchronized(lock) { speaker = it } }
        val pitchSpan = (rate / Pitch.MIN_HZ * 2).toInt()
        val slice = rate / 50 // 20 ms: the mouth follows the voice, and an interruption is never more than a slice late.
        var at = 0
        while (at < samples.size) {
            if (answer != epoch.get()) return
            val end = min(samples.size, at + slice)
            var energy = 0.0
            // Audio safety: samples are clamped, so a model glitch can never become a full-scale blast.
            for (i in at until end) { samples[i] = samples[i].coerceIn(-1f, 1f); energy += samples[i] * samples[i] }
            synchronized(lock) {
                if (answer != epoch.get()) return
                out.play()
                if (firstAudioPending) {
                    firstAudioPending = false
                    unanswered = null // heard: speech from now on interrupts it, as a new turn
                    val now = SystemClock.elapsedRealtime()
                    val first = now - turnEndedAt
                    _metrics.update { it.copy(firstAudioMs = first, firstAudioAt = now) }
                    Log.i(TAG, "first audio $first ms after end of speech")
                }
                show(LiveState.Speaking)
            }
            outputLevel = min(1f, sqrt(energy / (end - at)).toFloat() * 6f)
            // Read ahead from this slice: the lowest voices need two periods (about 29 ms) to be measured.
            outputPitch = if (energy / (end - at) > PITCH_FLOOR) Pitch.estimate(samples, at, min(samples.size - at, pitchSpan), rate) else 0f
            val written = out.write(samples, at, end - at)
            check(written >= 0) { "track write failed: $written" }
            at = end
        }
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
            if (!answering || !running) return
            answering = false
            epoch.incrementAndGet()
            speaker?.let { attempt("silencing the voice") { it.silence() } }
            outputLevel = 0f; outputPitch = 0f
            val stopped = SystemClock.elapsedRealtime()
            val took = stopped - detectedAt
            _metrics.update { it.copy(interruptMs = took, bargeInMs = onsetAt?.let { stopped - it }) }
            Log.i(TAG, "interrupted in $took ms, ${onsetAt?.let { stopped - it }} ms after the speech began")
            show(LiveState.Hearing)
        }
        tell(onInterrupt)
    }

    /** Tests: whether everything the session held was released within [timeoutMs]. */
    internal fun awaitReleased(timeoutMs: Long) = controlThread.awaitTermination(timeoutMs, TimeUnit.MILLISECONDS)

    companion object {
        private const val TAG = "NiteLive"
        const val VOICE_DIR = "voice"
        internal const val NO_MICROPHONE = "Microphone access is needed for NiteLM Live"
        internal const val AUDIO_TAKEN = "NiteLM Live paused because another app is using audio"
        internal const val MIC_SILENCED = "NiteLM Live paused because a call or your settings silenced the microphone"
        private val sessions = SessionGate()
        internal const val RATE = 16_000
        internal const val WINDOW = 512 // 32 ms, Silero's frame
        /** Mean power under which a frame is too quiet to have a pitch worth showing (about -50 dBFS). */
        private const val PITCH_FLOOR = 1e-5
        /** Whisper: silence this long ends a turn. */
        internal const val END_OF_TURN_MS = 500L
        /** Streaming: silence that ends a finished-sounding turn, the extra wait after an unfinished one, and the audio
         *  kept from before speech was detected (the VAD needs some speech before it is sure). */
        internal const val QUIET_S = .2f
        internal const val HESITATION_MS = 480
        private const val PRE_ROLL_FRAMES = 25 // 800 ms: Silero is slow to trust soft onsets ("oh", "if", "I")
        /** Silence that flushes the final words: one full encoder window (650 ms for the 480 ms NeMo model) and a margin. */
        private const val TAIL_SAMPLES = RATE * 7 / 10
        private const val EMPTY_READS = 10
        private const val LEVELS = 64 // 2 s of frames
        private const val MAX_TURN_S = 20
        private val CONTINUATIONS = setOf("and", "but", "or", "so", "because", "the", "a", "an", "to", "of", "in", "on",
            "at", "for", "with", "my", "your", "is", "are", "was", "what", "how", "um", "uh", "er", "like", "if", "that",
            "এবং", "আর", "কিন্তু", "যে", "কারণ", "অথবা", "তাহলে")

        /** Whether [text] stops on a word that is rarely the last of a sentence. */
        internal fun unfinished(text: String) = text.trim().substringAfterLast(' ').lowercase() in CONTINUATIONS

        /** What is missing for a Live session in this language, or null when every model is in place. */
        fun missing(context: Context, bangla: Boolean): String? {
            val root = File(context.filesDir, VOICE_DIR)
            val asr = (if (bangla) "asr-bn" else "asr-en").let { if (completeModel(File(root, "$it-stream"))) "$it-stream" else it }
            val parts = listOf("vad" to "silero_vad", asr to "encoder",
                (if (bangla) "tts-bn" else "tts-en") to (if (bangla) ".onnx" else "voice.wav"))
            return parts.firstOrNull { (dir, key) -> runCatching { pickModel(File(root, dir), key) }.isFailure }?.first
        }

        /** Rough memory check: speech models and the language model together need about this much free. */
        fun hasMemory(context: Context): Boolean {
            val info = ActivityManager.MemoryInfo()
            context.getSystemService(ActivityManager::class.java).getMemoryInfo(info)
            return info.availMem > (900L shl 20)
        }
    }
}

/** Admits one Live session at a time to the memory its models take: the next one waits until they are released. */
internal class SessionGate {
    private val lock = ReentrantLock()
    private val changed = lock.newCondition()
    private var holder: Any? = null

    /** Waits for a turn; false as soon as the session is no longer [wanted]. A change of mind needs [wake]. */
    fun enter(session: Any, wanted: () -> Boolean): Boolean = lock.withLock {
        while (wanted() && holder != null) changed.await()
        if (!wanted()) return false
        holder = session
        true
    }

    fun leave(session: Any) = lock.withLock { if (holder === session) { holder = null; changed.signalAll() } }

    fun wake() = lock.withLock { changed.signalAll() }
}
