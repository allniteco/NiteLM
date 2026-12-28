package com.allniteco.nitelm.core

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.AppOpsManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AudioEffect
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.util.Log
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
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
import java.io.File
import java.util.concurrent.CancellationException
import kotlin.math.min

/**
 * What a Live session uses of the phone and of sherpa-onnx, so its lifecycle can be tested without either. Everything
 * here is native or holds a system resource: [LiveVoice] decides which thread may touch each one, and releases it once.
 */
internal interface LivePlatform {
    val tooHot: Boolean
    /** Loads the speech models. Throws when it cannot, or when [wanted] turns false meanwhile; then nothing stays loaded. */
    fun load(wanted: () -> Boolean): LiveModels
    /** Audio focus, call mode and microphone access; [onLost] says why the session must end. False: not available now. */
    fun takeAudio(onLost: (String) -> Unit): Boolean
    fun giveAudioBack()
    /** An initialized recorder, not recording yet. Throws when there is none. */
    fun microphone(): LiveMicrophone
    fun speaker(rate: Int): LiveSpeaker
}

/** One session's models. The detectors belong to listening, the recognizers to the ASR thread, the voice to the TTS thread. */
internal class LiveModels(val vad: SpeechDetector, val onsetVad: SpeechDetector?, val online: StreamingRecognizer?,
    val offline: WholeRecognizer?, val turn: WholeRecognizer?, val voice: LiveTts)

internal interface SpeechDetector {
    fun accept(frame: FloatArray)
    val speaking: Boolean
    /** The next finished stretch of speech, if any. */
    fun segment(): FloatArray?
    fun reset()
    fun release()
}

internal interface StreamingRecognizer { fun open(): RecognizerStream; fun release() }

internal interface RecognizerStream {
    fun accept(samples: FloatArray)
    fun finish()
    /** Decodes what is ready; false when nothing was. */
    fun decode(): Boolean
    val text: String
    fun release()
}

internal interface WholeRecognizer { fun transcribe(samples: FloatArray): String; fun release() }

internal interface LiveTts {
    val rate: Int
    /** Blocks until [text] is made, handing each piece to [sink] on the calling thread; [sink] returns false to stop. */
    fun say(text: String, sink: (FloatArray) -> Boolean): FloatArray
    fun release()
}

internal interface LiveMicrophone {
    /** [onSilenced], on any thread: Android lets the recorder run but gives it only silence, as during another app's call. */
    fun start(onSilenced: () -> Unit)
    /** Samples read, or a negative AudioRecord error. */
    fun read(buffer: ShortArray, from: Int, count: Int): Int
    /** Stops capture; also unblocks a [read] on another thread. */
    fun halt()
    fun release()
}

internal interface LiveSpeaker {
    fun play()
    fun write(samples: FloatArray, from: Int, count: Int): Int
    /** Drops what is still to be heard; also unblocks a [write] on another thread. */
    fun silence()
    val underruns: Int
    fun release()
}

/** For cleanup steps that must not keep the next one from running. */
internal inline fun attempt(what: String, act: () -> Unit) =
    try { act() } catch (e: Exception) { Log.w("NiteLive", "$what failed", e); Unit }

internal fun pickModel(dir: File, key: String): String {
    val files = dir.listFiles().orEmpty().filter { it.isFile && it.name.contains(key) }
    return (files.firstOrNull { it.name.contains("int8") } ?: files.minByOrNull { it.name.length })?.path
        ?: throw IllegalStateException("Missing $key in ${dir.name}")
}

/** A streaming model is used only when all its files are there; a half-copied one falls back to Whisper. */
internal fun completeModel(dir: File) = listOf("encoder", "decoder", "joiner", "tokens.txt").all { runCatching { pickModel(dir, it) }.isSuccess }

internal class AndroidLivePlatform(private val context: Context, private val bangla: Boolean, private val communication: Boolean,
    private val streamingModel: File?, private val turnModel: File?) : LivePlatform {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)
    private val ops = context.getSystemService(AppOpsManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(if (communication) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_ASSISTANT)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private var modeBefore: Int? = null
    private var focus: AudioFocusRequest? = null
    private var access: AppOpsManager.OnOpChangedListener? = null

    override val tooHot get() = Build.VERSION.SDK_INT >= 29 && power.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE

    override fun load(wanted: () -> Boolean): LiveModels {
        val made = Made(wanted)
        try { return build(made) } catch (e: Throwable) {
            made.release()
            throw e
        }
    }

    /** The models built so far, so a load that fails or is no longer wanted leaves none behind. */
    private class Made(private val wanted: () -> Boolean) {
        private val releases = ArrayList<() -> Unit>()
        /** Building one model can take seconds: a session closed meanwhile stops before the next one. */
        fun <T> add(make: () -> T, release: (T) -> Unit): T {
            if (!wanted()) throw CancellationException("The Live session ended while loading")
            return make().also { releases += { release(it) } }
        }
        fun release() = releases.asReversed().forEach { attempt("releasing a model", it) }
    }

    private fun build(made: Made): LiveModels {
        val root = File(context.filesDir, LiveVoice.VOICE_DIR)
        // Hardware-aware: speech work shares the CPU with the language model, so it takes at most half the cores.
        val cpus = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
        val asr = File(root, if (bangla) "asr-bn" else "asr-en")
        val streaming = streamingModel ?: File(root, if (bangla) "asr-bn-stream" else "asr-en-stream")
        val online = if (!completeModel(streaming)) null else made.add({
            SherpaStreaming(OnlineRecognizer(null, OnlineRecognizerConfig().apply {
                modelConfig = OnlineModelConfig().apply {
                    transducer = OnlineTransducerModelConfig().apply {
                        encoder = pickModel(streaming, "encoder"); decoder = pickModel(streaming, "decoder"); joiner = pickModel(streaming, "joiner")
                    }
                    tokens = pickModel(streaming, "tokens.txt")
                    numThreads = cpus
                }
                decodingMethod = "greedy_search"
            }))
        }) { it.release() }
        val offline = if (online != null) null else made.add({
            SherpaWhole(OfflineRecognizer(config = OfflineRecognizerConfig().apply {
                modelConfig = OfflineModelConfig().apply {
                    whisper = OfflineWhisperModelConfig().apply {
                        encoder = pickModel(asr, "encoder")
                        decoder = pickModel(asr, "decoder")
                        language = if (bangla) "bn" else "en"
                        task = "transcribe"
                    }
                    tokens = pickModel(asr, "tokens.txt")
                    numThreads = cpus
                }
            }))
        }) { it.release() }
        val whole = turnModel ?: File(root, if (bangla) "asr-bn-final" else "asr-en-final")
        var turn: WholeRecognizer? = null
        if (online != null && completeModel(whole)) {
            // About 900 MB while it decodes: phones without that to spare keep the streaming model's text.
            val info = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
            if (info.availMem > TURN_MODEL_BYTES) turn = made.add({
                SherpaWhole(OfflineRecognizer(config = OfflineRecognizerConfig().apply {
                    modelConfig = OfflineModelConfig().apply {
                        transducer = OfflineTransducerModelConfig().apply {
                            encoder = pickModel(whole, "encoder"); decoder = pickModel(whole, "decoder"); joiner = pickModel(whole, "joiner")
                        }
                        modelType = "nemo_transducer"
                        tokens = pickModel(whole, "tokens.txt")
                        numThreads = cpus
                    }
                }))
            }) { it.release() } else Log.w(TAG, "whole-turn model skipped: ${info.availMem shr 20} MB available")
        }
        fun silero(onset: Float) = made.add({
            SherpaDetector(Vad(config = VadModelConfig().apply {
                sileroVadModelConfig = SileroVadModelConfig().apply {
                    model = pickModel(File(root, "vad"), "silero_vad")
                    threshold = .5f
                    // Streaming decides the end of a turn itself (see LiveVoice.hear); Whisper takes the VAD's segment as the turn.
                    minSilenceDuration = if (online != null) LiveVoice.QUIET_S else LiveVoice.END_OF_TURN_MS / 1000f
                    minSpeechDuration = onset
                    windowSize = LiveVoice.WINDOW
                    maxSpeechDuration = 20f
                }
                sampleRate = LiveVoice.RATE
                numThreads = 1
            }))
        }) { it.release() }
        val vad = silero(SPEECH_ONSET_S)
        // One-syllable turns ("wait", "sure") can be speech for one frame only (ledger, spoken30b); a lower threshold
        // instead started turns on non-speech. Interrupting an answer keeps two frames, so its echo does not stop it.
        val onsetVad = if (online != null) silero(ONE_FRAME_S) else null
        val voice = File(root, if (bangla) "tts-bn" else "tts-en")
        // sherpa-onnx 2 has no built-in phonemizer, so the voices read text directly: Pocket TTS (English) through its
        // own tokenizer, the Bangla VITS voice by characters.
        val tts = made.add({
            if (!bangla) englishVoice(voice, min(cpus, 2)) else SherpaTts(OfflineTts(config = OfflineTtsConfig().apply {
                maxNumSentences = 1
                model = OfflineTtsModelConfig().apply {
                    numThreads = min(cpus, 2)
                    vits = OfflineTtsVitsModelConfig().apply {
                        model = pickModel(voice, ".onnx")
                        tokens = pickModel(voice, "tokens.txt")
                    }
                }
            }), null)
        }) { it.release() }
        return LiveModels(vad, onsetVad, online, offline, turn, tts)
    }

    override fun takeAudio(onLost: (String) -> Unit): Boolean {
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener { change ->
                if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) onLost(LiveVoice.AUDIO_TAKEN)
            }.build()
        focus = request
        if (audio.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
        // Revoking the permission in Settings kills the app, but "ask every time" and the system's own rules only change
        // the app-op: the recorder would keep delivering silence.
        access = AppOpsManager.OnOpChangedListener { _, _ -> if (!microphoneAllowed()) onLost(LiveVoice.NO_MICROPHONE) }
            .also { ops.startWatchingMode(AppOpsManager.OPSTR_RECORD_AUDIO, context.packageName, it) }
        if (communication) {
            modeBefore = audio.mode
            audio.mode = AudioManager.MODE_IN_COMMUNICATION
            // A call defaults to the earpiece; Live talks out loud.
            if (Build.VERSION.SDK_INT >= 31) audio.availableCommunicationDevices
                .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }?.let(audio::setCommunicationDevice)
            else @Suppress("DEPRECATION") audio.setSpeakerphoneOn(true)
        }
        return true
    }

    private fun microphoneAllowed(): Boolean {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return false
        val mode = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_RECORD_AUDIO, Process.myUid(), context.packageName)
        else @Suppress("DEPRECATION") ops.checkOpNoThrow(AppOpsManager.OPSTR_RECORD_AUDIO, Process.myUid(), context.packageName)
        return mode != AppOpsManager.MODE_IGNORED && mode != AppOpsManager.MODE_ERRORED
    }

    override fun giveAudioBack() {
        access?.let { attempt("ending the microphone access watch") { ops.stopWatchingMode(it) } }
        access = null
        focus?.let { attempt("abandoning audio focus") { audio.abandonAudioFocusRequest(it) } }
        focus = null
        modeBefore?.let { before ->
            attempt("leaving call mode") {
                if (Build.VERSION.SDK_INT >= 31) audio.clearCommunicationDevice() else @Suppress("DEPRECATION") audio.setSpeakerphoneOn(false)
                audio.mode = before
            }
        }
        modeBefore = null
    }

    override fun microphone(): LiveMicrophone {
        if (!microphoneAllowed()) throw SecurityException("RECORD_AUDIO is not allowed")
        return AndroidMicrophone()
    }

    override fun speaker(rate: Int): LiveSpeaker = AndroidSpeaker(AudioTrack.Builder()
        .setAudioAttributes(attributes)
        .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(rate)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
        .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT), rate / 10 * 4))
        .setTransferMode(AudioTrack.MODE_STREAM)
        .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
        .build().also {
            Log.i(TAG, "track state=${it.state} rate=$rate device=${it.routedDevice?.type} " +
                "music=${audio.getStreamVolume(AudioManager.STREAM_MUSIC)}/${audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)} " +
                "voice=${audio.getStreamVolume(AudioManager.STREAM_VOICE_CALL)} mode=${audio.mode}")
        })

    private companion object {
        const val TAG = "NiteLive"
        /** Speech this long counts (and interrupts). */
        const val SPEECH_ONSET_S = .064f
        /** Under one 32 ms frame: a single frame of speech starts a turn when nothing is being answered. */
        const val ONE_FRAME_S = .016f
        const val TURN_MODEL_BYTES = 1_536L shl 20
    }
}

private class SherpaDetector(private val vad: Vad) : SpeechDetector {
    override fun accept(frame: FloatArray) = vad.acceptWaveform(frame)
    override val speaking get() = vad.isSpeechDetected()
    override fun segment() = if (vad.empty()) null else vad.front().samples.also { vad.pop() }
    override fun reset() = vad.reset()
    override fun release() = vad.release()
}

private class SherpaStreaming(private val recognizer: OnlineRecognizer) : StreamingRecognizer {
    override fun open(): RecognizerStream = Stream(recognizer.createStream(""))
    override fun release() = recognizer.release()

    private inner class Stream(private val stream: OnlineStream) : RecognizerStream {
        override fun accept(samples: FloatArray) = stream.acceptWaveform(samples, LiveVoice.RATE)
        override fun finish() = stream.inputFinished()
        override fun decode(): Boolean {
            var decoded = false
            while (recognizer.isReady(stream)) { recognizer.decode(stream); decoded = true }
            return decoded
        }
        override val text get() = recognizer.getResult(stream).text
        override fun release() = stream.release()
    }
}

private class SherpaWhole(private val recognizer: OfflineRecognizer) : WholeRecognizer {
    override fun transcribe(samples: FloatArray): String {
        val stream = recognizer.createStream()
        return try {
            // An offline stream takes its audio in one call: a second one aborts the process.
            stream.acceptWaveform(samples, LiveVoice.RATE)
            recognizer.decode(stream)
            recognizer.getResult(stream).text.trim()
        } finally { stream.release() }
    }
    override fun release() = recognizer.release()
}

/**
 * sherpa-onnx's native code finds the callback's `invoke([F)Ljava/lang/Integer;` by name. A Kotlin lambda only has
 * the erased `invoke(Object)`, and the lookup aborts the process; a class that implements the function type has both.
 */
private class AudioSink(private val sink: (FloatArray) -> Boolean) : (FloatArray) -> Int {
    override fun invoke(samples: FloatArray): Int = if (sink(samples)) 1 else 0
}

/** Pocket TTS from [folder]. [chunks]: sizes of the pieces it hands over, as sherpa-onnx options. */
internal fun englishVoice(folder: File, threads: Int, chunks: Map<String, String>? = null): LiveTts {
    val wave = WaveReader.readWave(pickModel(folder, "voice.wav"))
    val reference = GenerationConfig().apply {
        referenceAudio = wave.samples; referenceSampleRate = wave.sampleRate
        if (chunks != null) extra = chunks
    }
    return SherpaTts(OfflineTts(config = OfflineTtsConfig().apply {
        maxNumSentences = 1
        model = OfflineTtsModelConfig().apply {
            numThreads = threads
            pocket = OfflineTtsPocketModelConfig().apply {
                lmMain = pickModel(folder, "lm_main")
                lmFlow = pickModel(folder, "lm_flow")
                encoder = pickModel(folder, "encoder")
                decoder = pickModel(folder, "decoder")
                textConditioner = pickModel(folder, "text_conditioner")
                vocabJson = pickModel(folder, "vocab.json")
                tokenScoresJson = pickModel(folder, "token_scores.json")
            }
        }
    }), reference)
}

/** [reference]: the English voice (Pocket TTS) speaks like this recording. */
private class SherpaTts(private val tts: OfflineTts, private val reference: GenerationConfig?) : LiveTts {
    override val rate = tts.sampleRate()
    override fun say(text: String, sink: (FloatArray) -> Boolean): FloatArray {
        val callback = AudioSink(sink)
        return (reference?.let { tts.generateWithConfigAndCallback(text, it, callback) } ?: tts.generateWithCallback(text, 0, 1f, callback)).samples
    }
    override fun release() = tts.release()
}

/** Voice communication input turns on the device's echo canceller, so the bot does not hear itself. */
@SuppressLint("MissingPermission") // Checked in [AndroidLivePlatform.microphone].
private class AndroidMicrophone : LiveMicrophone {
    private val recorder = AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, LiveVoice.RATE, AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT, maxOf(LiveVoice.RATE / 5 * 2,
            AudioRecord.getMinBufferSize(LiveVoice.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)))
    private val effects = ArrayList<AudioEffect>()
    private var silencing: AudioManager.AudioRecordingCallback? = null

    init {
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            throw IllegalStateException("The microphone could not be opened")
        }
        // Without an effect Live still hears; it only copes worse with its own voice.
        attempt("echo canceller") { if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(recorder.audioSessionId)?.let { effects += it; it.enabled = true } }
        attempt("noise suppressor") { if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(recorder.audioSessionId)?.let { effects += it; it.enabled = true } }
        Log.i("NiteLive", "effects: ${effects.joinToString { it.descriptor.name }}")
    }

    override fun start(onSilenced: () -> Unit) {
        // Android 9 and older have no way to tell.
        if (Build.VERSION.SDK_INT >= 29) recorder.registerAudioRecordingCallback({ it.run() }, object : AudioManager.AudioRecordingCallback() {
            override fun onRecordingConfigChanged(configs: List<AudioRecordingConfiguration>) {
                if (configs.any { it.isClientSilenced }) onSilenced()
            }
        }.also { silencing = it })
        recorder.startRecording()
        check(recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "The microphone did not start" }
    }
    override fun read(buffer: ShortArray, from: Int, count: Int) = recorder.read(buffer, from, count)
    override fun halt() { if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) recorder.stop() }
    override fun release() {
        if (Build.VERSION.SDK_INT >= 29) silencing?.let { attempt("ending the silencing watch") { recorder.unregisterAudioRecordingCallback(it) } }
        effects.forEach { attempt("releasing an audio effect") { it.release() } }
        recorder.release()
    }
}

private class AndroidSpeaker(private val track: AudioTrack) : LiveSpeaker {
    override fun play() { if (track.playState != AudioTrack.PLAYSTATE_PLAYING) track.play() }
    override fun write(samples: FloatArray, from: Int, count: Int) = track.write(samples, from, count, AudioTrack.WRITE_BLOCKING)
    override fun silence() { track.pause(); track.flush() }
    override val underruns get() = track.underrunCount
    override fun release() = track.release()
}
