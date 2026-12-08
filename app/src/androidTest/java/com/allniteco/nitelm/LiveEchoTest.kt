package com.allniteco.nitelm

import android.os.SystemClock
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.allniteco.nitelm.core.LiveState
import com.allniteco.nitelm.core.LiveVoice
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * NiteLM Live speaks a sentence out loud through the speaker while its microphone is open. With working echo
 * cancellation it never hears itself: no barge-in and no turn. Plays sound; needs microphone permission and the
 * English voice models. Results go to logcat (NiteLiveEcho).
 */
@RunWith(AndroidJUnit4::class)
class LiveEchoTest {
    @Test fun ownVoiceDoesNotInterrupt() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(LiveVoice.missing(target, false) == null)
        // The microphone is only available to an app in the foreground.
        ActivityScenario.launch(MainActivity::class.java).use {
            val interrupts = AtomicInteger()
            val heard = CopyOnWriteArrayList<String>()
            val errors = CopyOnWriteArrayList<String>()
            val voice = LiveVoice(target, false, { heard += it }, { interrupts.incrementAndGet() }, { errors += it })
            voice.start()
            try {
                waitFor(30_000) { voice.state.value == LiveState.Listening }
                assertTrue("never started listening: $errors", voice.state.value == LiveState.Listening)
                voice.beginAnswer()
                voice.speak("Hello! This is NiteLM speaking out loud, to check that I do not hear my own voice.")
                voice.speak("If echo cancellation works, nothing I say here will interrupt me.")
                voice.finishAnswer()
                waitFor(10_000) { voice.state.value == LiveState.Speaking }
                val spokeAt = SystemClock.elapsedRealtime()
                waitFor(30_000) { voice.state.value != LiveState.Speaking }
                SystemClock.sleep(2_000) // a turn made of echo would end here
                Log.i(TAG, "spoke ${SystemClock.elapsedRealtime() - spokeAt} ms; interrupts=${interrupts.get()} heard=$heard " +
                    "errors=$errors metrics=${voice.metrics.value}")
                assertEquals("errors: $errors", 0, errors.size)
                assertEquals("the voice interrupted itself", 0, interrupts.get())
                assertEquals("the voice heard itself", emptyList<String>(), heard.toList())
            } finally {
                voice.stop()
            }
        }
    }

    /** Sentences follow each other without gaps: speaking takes no longer than the audio itself. Mic muted, so room noise can't interrupt. */
    @Test fun speechHasNoGaps() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(LiveVoice.missing(target, false) == null)
        ActivityScenario.launch(MainActivity::class.java).use {
            val errors = CopyOnWriteArrayList<String>()
            val voice = LiveVoice(target, false, {}, {}, { errors += it })
            voice.start()
            try {
                waitFor(30_000) { voice.state.value == LiveState.Listening }
                voice.muted = true
                val sentences = listOf("The tallest mountain in the world is Mount Everest.",
                    "It stands about eight thousand eight hundred metres high.", "Climbers usually start from a base camp in Nepal.")
                val audioMs = sentences.sumOf { s -> voice.synthesize(s)!!.let { (a, rate) -> a.size * 1000L / rate } }
                voice.beginAnswer()
                sentences.forEach(voice::speak)
                voice.finishAnswer()
                waitFor(15_000) { voice.state.value == LiveState.Speaking }
                val spokeAt = SystemClock.elapsedRealtime()
                waitFor(60_000) { voice.state.value != LiveState.Speaking }
                val spokeMs = SystemClock.elapsedRealtime() - spokeAt
                Log.i(TAG, "gaps: audio $audioMs ms, spoke $spokeMs ms, first=${voice.metrics.value.firstAudioMs} errors=$errors")
                assertEquals("errors: $errors", 0, errors.size)
                // Each sentence's audio length varies a little from run to run; a real gap is over a second.
                assertTrue("gaps between sentences: audio $audioMs ms took $spokeMs ms", spokeMs < audioMs * 1.15 + 500)
            } finally {
                voice.stop()
            }
        }
    }

    private fun waitFor(ms: Long, done: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + ms
        while (!done() && SystemClock.elapsedRealtime() < end) SystemClock.sleep(50)
    }

    private companion object { const val TAG = "NiteLiveEcho" }
}
