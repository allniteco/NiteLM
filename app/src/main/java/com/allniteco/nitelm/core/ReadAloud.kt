package com.allniteco.nitelm.core

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.textclassifier.TextClassificationManager
import android.view.textclassifier.TextLanguage
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Reads an answer aloud with a voice installed on the phone; voices that need the internet are never used. */
internal class ReadAloud(private val context: Context, private val scope: CoroutineScope, private val notice: (String) -> Unit) {
    private val current = MutableStateFlow<String?>(null)
    /** The message being read. */
    val reading = current.asStateFlow()
    private var engine: TextToSpeech? = null
    private var job: Job? = null
    private val audio = context.getSystemService(AudioManager::class.java)
    private val speech = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    // A call or another player takes over: reading stops instead of talking over it.
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(speech)
        .setOnAudioFocusChangeListener { if (it == AudioManager.AUDIOFOCUS_LOSS || it == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) stop() }.build()

    /** Starts reading [text], or stops when [id] is already being read. */
    fun toggle(id: String, text: String) {
        val stopping = current.value == id
        stop()
        if (stopping) return
        val parts = spokenParts(text, PART)
        if (parts.isEmpty()) return notice("There is nothing to read aloud in this answer.")
        current.value = id
        job = scope.launch {
            val tts = ready()
            val language = withContext(Dispatchers.Default) { languageOf(parts.joinToString(" ").take(1_000)) }
            val problem = when {
                tts == null -> "This phone has no text-to-speech voice."
                !tts.choose(language) -> "No offline ${language.displayLanguage} voice is installed. Add one in the phone's text-to-speech settings."
                audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED -> "Another app is using the sound right now."
                else -> null
            }
            if (problem != null || tts == null) { current.value = null; return@launch notice(problem.orEmpty()) }
            tts.setAudioAttributes(speech)
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String) = Unit
                override fun onDone(utteranceId: String) { if (utteranceId == "$id#${parts.lastIndex}") ended(id) }
                @Deprecated("Deprecated in Java") override fun onError(utteranceId: String) = ended(id)
            })
            parts.forEachIndexed { i, part ->
                if (tts.speak(part, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "$id#$i") != TextToSpeech.SUCCESS) ended(id)
            }
        }
    }

    fun stop() {
        job?.cancel()
        if (current.value == null) return
        current.value = null
        engine?.stop()
        audio.abandonAudioFocusRequest(focus)
    }

    fun close() { stop(); engine?.shutdown(); engine = null }

    private fun ended(id: String) { scope.launch { if (current.value == id) stop() } }

    /** The phone's speech engine, started on first use; null when there is none. */
    private suspend fun ready(): TextToSpeech? {
        engine?.let { return it }
        val started = CompletableDeferred<Boolean>()
        val tts = TextToSpeech(context) { started.complete(it == TextToSpeech.SUCCESS) }
        val works = try { started.await() } catch (e: kotlinx.coroutines.CancellationException) { tts.shutdown(); throw e }
        if (!works) { tts.shutdown(); return null }
        return tts.also { engine = it }
    }

    /** Sets a voice for [language] that is on the phone. */
    private fun TextToSpeech.choose(language: Locale): Boolean {
        if (setLanguage(language) < TextToSpeech.LANG_AVAILABLE) return false
        fun usable(v: android.speech.tts.Voice) = !v.isNetworkConnectionRequired && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in v.features
        val chosen = voice
        if (chosen != null && usable(chosen)) return true
        val local = try { voices } catch (_: Exception) { null }?.filter { it.locale.language == language.language && usable(it) }?.maxByOrNull { it.quality } ?: return false
        return setVoice(local) == TextToSpeech.SUCCESS
    }

    /** The language [text] is written in, or the phone's own when Android cannot tell. */
    private fun languageOf(text: String): Locale {
        val phone = Locale.getDefault()
        if (Build.VERSION.SDK_INT < 29) return phone
        return try {
            val found = context.getSystemService(TextClassificationManager::class.java).textClassifier.detectLanguage(TextLanguage.Request.Builder(text).build())
            if (found.localeHypothesisCount == 0) phone
            else found.getLocale(0).let { if (it.language == phone.language) phone else Locale(it.language) }
        } catch (_: RuntimeException) { phone }
    }

    private companion object { const val PART = 400 }
}
