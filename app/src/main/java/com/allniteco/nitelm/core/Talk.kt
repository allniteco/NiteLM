package com.allniteco.nitelm.core

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.io.File
import java.util.Locale
import kotlin.math.exp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** [Ready]: the microphone is off. [Hearing]: words are being understood. */
internal enum class TalkState { Ready, Listening, Hearing, Thinking, Speaking }

internal interface Hearing {
    /** What has been understood so far. */
    fun words(text: String)
    /** Blank: nothing was said. */
    fun done(text: String)
    fun failed(message: String)
}

/** What Talk needs from the phone. Everything is called, and calls back, on the main thread. */
internal interface TalkPhone {
    fun listen(hearing: Hearing)
    /** The person is done: what was heard so far is the question. */
    fun finishListening()
    fun cancelListening()
    /** Says [text] after what is still being said; [said] follows once it is over, or could not be said. */
    fun say(text: String, said: () -> Unit)
    /** Ends what is being said, and gives the sound back to other apps. */
    fun hush()
}

/**
 * The turn-taking of Talk: it listens, answers aloud and listens again, until the microphone is switched off. The
 * microphone is never open while an answer is thought about or spoken, so NiteLM cannot hear itself; a tap interrupts.
 * Main thread only.
 */
internal class Talk(private val phone: TalkPhone, private val ask: (String) -> Unit, private val stopAnswer: () -> Unit) {
    private val now = MutableStateFlow(TalkState.Ready)
    val state = now.asStateFlow()
    private val words = MutableStateFlow("")
    /** The question, as it is being understood; the last one until new words are heard. */
    val heard = words.asStateFlow()
    private val switch = MutableStateFlow(false)
    /** Whether Talk listens when it is the person's turn. */
    val mic = switch.asStateFlow()
    private val trouble = MutableStateFlow<String?>(null)
    val problem = trouble.asStateFlow()
    /** Whatever an earlier turn still reports is ignored. */
    private var turn = 0
    private var handedOver = 0
    private var beingSaid = 0
    private var written = false
    private var silences = 0
    private val listening get() = now.value == TalkState.Listening || now.value == TalkState.Hearing

    /** The orb: sends the question now, interrupts the answer, or switches the microphone back on. */
    fun tap() {
        when (now.value) {
            TalkState.Ready -> { if (!switch.value) switchMic() else listen() }
            TalkState.Listening, TalkState.Hearing -> phone.finishListening()
            TalkState.Thinking, TalkState.Speaking -> { halt(); next() }
        }
    }

    /** An answer goes on when the microphone is switched off; a question that is not finished is dropped. */
    fun switchMic() {
        switch.value = !switch.value
        silences = 0
        if (switch.value) { if (now.value == TalkState.Ready) listen() } else if (listening) halt()
    }

    private fun next() { if (switch.value) listen() else now.value = TalkState.Ready }

    private fun listen() {
        val mine = ++turn
        trouble.value = null
        now.value = TalkState.Listening
        phone.listen(object : Hearing {
            private val current get() = mine == turn && listening
            override fun words(text: String) { if (current && text.isNotBlank()) { words.value = text; now.value = TalkState.Hearing } }
            override fun done(text: String) {
                if (!current) return
                val question = text.ifBlank { if (now.value == TalkState.Hearing) words.value else "" }.trim()
                if (question.isEmpty()) return if (++silences < SILENCES) listen() else fail(NOTHING_HEARD)
                silences = 0
                words.value = question
                handedOver = 0; beingSaid = 0; written = false
                now.value = TalkState.Thinking
                ask(question)
            }
            // Words that were understood before it broke off are still the question.
            override fun failed(message: String) { if (current) { if (now.value == TalkState.Hearing) done("") else fail(message) } }
        })
    }

    /** The answer so far; each sentence is said as soon as it is whole. [complete]: nothing more comes. */
    fun answer(text: String, complete: Boolean) {
        if (written || (now.value != TalkState.Thinking && now.value != TalkState.Speaking)) return
        while (true) say(nextUtterance(text, handedOver, final = false) ?: break)
        if (!complete) return
        nextUtterance(text, handedOver, final = true)?.let(::say)
        written = true
        if (beingSaid == 0) rest()
    }

    private fun say(piece: Pair<String, Int>) {
        val mine = turn
        handedOver = piece.second
        beingSaid++
        now.value = TalkState.Speaking
        phone.say(piece.first) {
            if (mine != turn) return@say
            beingSaid--
            if (beingSaid == 0) { if (written) rest() else now.value = TalkState.Thinking }
        }
    }

    private fun rest() { phone.hush(); next() }

    fun fail(message: String) { stop(); trouble.value = message }

    /** Everything ends, and the microphone stays off. */
    fun stop() { switch.value = false; halt() }

    private fun halt() {
        turn++
        val answering = now.value == TalkState.Thinking || now.value == TalkState.Speaking
        now.value = TalkState.Ready
        phone.cancelListening()
        phone.hush()
        if (answering) stopAnswer()
    }

    internal companion object {
        const val NOTHING_HEARD = "I haven't heard anything for a while, so the microphone is off. Tap the orb to go on."
        /** The phone gives up after about 5 s of silence: this many in a row, about a minute, switch the microphone off. */
        const val SILENCES = 12
    }
}

/**
 * The phone's own speech services. Speech is understood on the phone where it can be ([offline]); [online] lets the
 * phone's usual service do it otherwise, which may use the internet. The voice is NiteLM's own where its files are
 * installed ([NaturalVoice]), otherwise one of the phone's offline voices.
 */
internal open class AndroidTalkPhone(private val context: Context, private val online: Boolean, private val onTaken: () -> Unit) : TalkPhone {
    private val main = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(AudioManager::class.java)
    private val speech = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(speech)
        .setOnAudioFocusChangeListener({ if (it == AudioManager.AUDIOFOCUS_LOSS || it == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) onTaken() }, main).build()
    private var holdsAudio = false
    private var recognizer: SpeechRecognizer? = null
    private var hearing: Hearing? = null
    private var closed = false

    private enum class Voice { Starting, Works, Missing }
    private var voice = Voice.Starting
    private val waiting = mutableListOf<Pair<String, () -> Unit>>()
    private val saying = mutableMapOf<String, () -> Unit>()
    private var count = 0
    private val missing = MutableStateFlow(false)
    /** No offline voice: answers stay written. */
    val silent = missing.asStateFlow()

    @Volatile private var loud = 0f
    @Volatile private var wordAt = 0L
    /** How loud the person or the voice is, 0..1; the phone's voice only tells when each word begins. */
    val level: Float get() = if (hearing != null) loud else natural?.level ?: (.75f * exp(-(SystemClock.elapsedRealtime() - wordAt) / 220f))
    /** Pitch of the voice in Hz, or 0. */
    val pitch: Float get() = if (hearing != null) 0f else natural?.pitch ?: 0f

    private var natural: NaturalVoice? = File(context.filesDir, "${LiveVoice.VOICE_DIR}/tts-en").takeIf { NaturalVoice.complete(it) && LiveVoice.hasMemory(context) }
        ?.let { NaturalVoice(it, AndroidLivePlatform(context, false, false, null, null)::speaker) }
    private var tts: TextToSpeech? = if (natural == null) phoneVoice() else null

    private fun phoneVoice() = TextToSpeech(context) { status -> main.post { started(status) } }

    private fun started(status: Int) {
        val tts = tts
        if (closed || tts == null) return
        voice = if (status == TextToSpeech.SUCCESS && tts.choose(Locale.US)) Voice.Works else Voice.Missing
        missing.value = voice == Voice.Missing
        if (voice == Voice.Works) {
            tts.setAudioAttributes(speech)
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String) = Unit
                override fun onRangeStart(utteranceId: String, start: Int, end: Int, frame: Int) { wordAt = SystemClock.elapsedRealtime() }
                override fun onDone(utteranceId: String) = over(utteranceId)
                override fun onError(utteranceId: String, errorCode: Int) = over(utteranceId)
                @Deprecated("Deprecated in Java") override fun onError(utteranceId: String) = over(utteranceId)
            })
            // The first words load the voice (1.3 s on the CPH2719): said silently now, not when the answer waits for it.
            tts.speak("Hello.", TextToSpeech.QUEUE_ADD, Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 0f) }, "warm")
        }
        waiting.toList().also { waiting.clear() }.forEach { (text, said) -> say(text, said) }
    }

    private fun over(id: String) { main.post { saying.remove(id)?.invoke() } }

    override fun say(text: String, said: () -> Unit) {
        natural?.let { own ->
            if (!holdsAudio) holdsAudio = audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            if (!holdsAudio) { main.post(said); return }
            return own.say(text, { main.post(said) }) { main.post {
                if (natural === own) { natural = null; own.close() }
                if (closed) return@post
                if (tts == null) tts = phoneVoice()
                say(text, said)
            } }
        }
        when (voice) {
            Voice.Starting -> waiting += text to said
            Voice.Missing -> main.post(said)
            Voice.Works -> {
                if (!holdsAudio) holdsAudio = audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
                val id = "${++count}"
                saying[id] = said
                // Without the sound (a call, say) the answer is only written.
                if (!holdsAudio || tts?.speak(text, TextToSpeech.QUEUE_ADD, null, id) != TextToSpeech.SUCCESS) over(id)
            }
        }
    }

    override fun hush() {
        waiting.clear()
        natural?.hush()
        if (saying.isNotEmpty()) tts?.stop()
        saying.clear()
        release()
    }

    private fun release() { if (holdsAudio) { holdsAudio = false; audio.abandonAudioFocusRequest(focus) } }

    override fun listen(hearing: Hearing) = listen(hearing, again = false)

    private fun listen(hearing: Hearing, again: Boolean) {
        cancelListening()
        this.hearing = hearing
        loud = 0f
        val ears = recognizer ?: try {
            when {
                offline(context) && Build.VERSION.SDK_INT >= 31 -> SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                online && SpeechRecognizer.isRecognitionAvailable(context) -> SpeechRecognizer.createSpeechRecognizer(context)
                else -> null
            }
        } catch (_: RuntimeException) { null }
        if (ears == null) return end { it.failed("This phone has no speech service that works here.") }
        recognizer = ears
        ears.setRecognitionListener(object : RecognitionListener {
            private val current get() = this@AndroidTalkPhone.hearing === hearing
            private fun Bundle?.best() = this?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) { if (current) loud = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f) }
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() { loud = 0f }
            override fun onPartialResults(partialResults: Bundle?) { if (current) hearing.words(partialResults.best()) }
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
            override fun onResults(results: Bundle?) { if (current) end { it.done(results.best()) } }
            override fun onError(error: Int) {
                if (!current) return
                if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) return end { it.done("") }
                // A recognizer that failed is not used again.
                recognizer?.destroy(); recognizer = null
                // Asked again right after a turn, a service can still be busy with the last one.
                if (!again && (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || error == SpeechRecognizer.ERROR_CLIENT || error == 11))
                    main.postAtTime({ if (current) listen(hearing, again = true) }, LATE, SystemClock.uptimeMillis() + 300)
                else end { it.failed(explain(error)) }
            }
        })
        ears.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true))
    }

    private fun end(report: (Hearing) -> Unit) {
        val told = hearing ?: return
        hearing = null
        main.removeCallbacksAndMessages(LATE)
        report(told)
    }

    override fun finishListening() {
        val asked = hearing ?: return
        recognizer?.stopListening()
        // Some services never answer after this: then the words shown so far are the question.
        main.postAtTime({ if (hearing === asked) { recognizer?.cancel(); end { it.done("") } } }, LATE, SystemClock.uptimeMillis() + 2_500)
    }

    override fun cancelListening() {
        if (hearing == null) return
        hearing = null
        main.removeCallbacksAndMessages(LATE)
        recognizer?.cancel()
    }

    fun close() {
        closed = true
        cancelListening()
        hush()
        recognizer?.destroy(); recognizer = null
        natural?.close(); natural = null
        tts?.shutdown(); tts = null
    }

    private fun explain(error: Int) = when (error) {
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Talk needs the microphone. Allow it in the phone's settings."
        SpeechRecognizer.ERROR_AUDIO -> "The microphone is in use or switched off."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> "The phone's speech service needs the internet and could not reach it."
        12, 13 -> "English speech is not installed on this phone. Add it in the phone's speech settings."
        else -> "The phone's speech service stopped. Tap the orb to try again."
    }

    internal companion object {
        private val LATE = Any()
        /** Whether the phone turns speech into text by itself, without the internet. */
        fun offline(context: Context) = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
    }
}
