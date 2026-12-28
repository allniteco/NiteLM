package com.allniteco.nitelm

import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * How soon the phone's own offline voice has its first sound ready (Talk uses it), said at volume 0. The phrases are
 * [TtsBenchmarkTest]'s, so the figures stand beside Live's own voice. Logs to NiteTalk.
 */
@RunWith(AndroidJUnit4::class)
class PhoneVoiceBenchmarkTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext
    private val phrases = listOf("Sure.", "Mount Everest is the tallest.",
        "Mount Everest is the tallest mountain in the world, at 8,849 metres.",
        "Mount Everest, on the border of Nepal and China, is the tallest mountain on Earth, rising 8,849 metres above sea level.")

    @Test fun firstSound() {
        val began = SystemClock.elapsedRealtime()
        val ready = CountDownLatch(1)
        var status = TextToSpeech.ERROR
        val tts = TextToSpeech(target) { status = it; ready.countDown() }
        try {
            assumeTrue("no speech engine", ready.await(15, TimeUnit.SECONDS) && status == TextToSpeech.SUCCESS)
            Log.i(TAG, "engine ${tts.defaultEngine} ready in ${SystemClock.elapsedRealtime() - began} ms")
            tts.setLanguage(Locale.US)
            val voice = tts.voices.filter { it.locale.language == "en" && !it.isNetworkConnectionRequired && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features }
                .let { offline -> offline.firstOrNull { it.name == tts.voice?.name } ?: offline.maxByOrNull { it.quality } }
            assumeTrue("no offline English voice", voice != null)
            tts.voice = voice
            Log.i(TAG, "voice ${voice!!.name} quality ${voice.quality} latency ${voice.latency}")
            for (text in phrases) {
                val times = List(7) { say(tts, text, "$it") }
                // The first round loads the voice.
                val sorted = times.drop(1).sorted()
                Log.i(TAG, "${text.length} chars: first round ${times[0]} ms, then $sorted ms, median ${sorted[sorted.size / 2]} ms")
            }
        } finally { tts.shutdown() }
    }

    private fun say(tts: TextToSpeech, text: String, id: String): Long {
        val done = CountDownLatch(1)
        var asked = 0L
        var first = -1L
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String) = Unit
            override fun onAudioAvailable(utteranceId: String, audio: ByteArray) {
                if (first < 0) { first = SystemClock.elapsedRealtime() - asked; done.countDown() }
            }
            override fun onDone(utteranceId: String) = done.countDown()
            @Deprecated("Deprecated in Java") override fun onError(utteranceId: String) = done.countDown()
        })
        asked = SystemClock.elapsedRealtime()
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 0f) }, id)
        assertTrue("no sound for \"$text\"", done.await(10, TimeUnit.SECONDS) && first >= 0)
        tts.stop()
        Thread.sleep(150)
        return first
    }

    /** Which languages the phone can understand without the internet. */
    @Test fun understandsOffline() {
        assumeTrue(Build.VERSION.SDK_INT >= 33)
        val available = SpeechRecognizer.isOnDeviceRecognitionAvailable(target)
        Log.i(TAG, "on-device recognition available: $available; any: ${SpeechRecognizer.isRecognitionAvailable(target)}")
        assumeTrue(available)
        val answered = CountDownLatch(1)
        var recognizer: SpeechRecognizer? = null
        instrumentation.runOnMainSync {
            recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(target)
            recognizer!!.checkRecognitionSupport(android.content.Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US"),
                target.mainExecutor, object : RecognitionSupportCallback {
                    override fun onSupportResult(support: RecognitionSupport) {
                        Log.i(TAG, "installed ${support.installedOnDeviceLanguages}, pending ${support.pendingOnDeviceLanguages}, online ${support.onlineLanguages.size}, supported ${support.supportedOnDeviceLanguages}")
                        answered.countDown()
                    }
                    override fun onError(error: Int) { Log.i(TAG, "support check failed: $error"); answered.countDown() }
                })
        }
        answered.await(10, TimeUnit.SECONDS)
        instrumentation.runOnMainSync { recognizer?.destroy() }
    }

    private companion object { const val TAG = "NiteTalk" }
}
