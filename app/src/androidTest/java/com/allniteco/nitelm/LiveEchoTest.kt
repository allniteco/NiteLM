package com.allniteco.nitelm

import android.media.AudioManager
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
import kotlin.concurrent.thread

/**
 * NiteLM Live speaks a sentence out loud through the speaker while its microphone is open. With working echo
 * cancellation it never hears itself: no barge-in and no turn. Plays sound; needs microphone permission and the
 * English voice models. Results go to logcat (NiteLiveEcho).
 */
@RunWith(AndroidJUnit4::class)
class LiveEchoTest {
    /** Without the permission AudioRecord records nothing; a fresh install has none, and some phones refuse `pm grant`. */
    @org.junit.Before fun microphone() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val mic = android.Manifest.permission.RECORD_AUDIO
        runCatching { InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(target.packageName, mic) }
        if (target.checkSelfPermission(mic) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            // Refused (OnePlus): ask in the app and give the tester a minute to allow it on the phone.
            Log.i(TAG, "MIC PERMISSION REQUESTED")
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { it.requestPermissions(arrayOf(mic), 1) }
                waitFor(60_000) { target.checkSelfPermission(mic) == android.content.pm.PackageManager.PERMISSION_GRANTED }
            }
        }
        assertEquals("microphone permission", android.content.pm.PackageManager.PERMISSION_GRANTED,
            target.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO))
    }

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

    /**
     * Echo soak for ledger A6: the voice talks out loud for `-e minutes N` (default 5) with the microphone open, at
     * `-e volume P` percent of the output stream's maximum (default 50), in normal mode or as a voice call
     * (`-e communication true`). Counts self-interruptions and turns made of its own voice, per minute spoken. A quiet
     * room is assumed: any interruption counts as false. Writes `files/live-echo-<mode>-<volume>.json`.
     */
    @Test fun echoSoak() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(LiveVoice.missing(target, false) == null)
        val args = InstrumentationRegistry.getArguments()
        val minutes = args.getString("minutes")?.toDouble() ?: 5.0
        val volume = args.getString("volume")?.toInt() ?: 50
        val communication = args.getString("communication") == "true"
        val audio = target.getSystemService(AudioManager::class.java)
        val stream = if (communication) AudioManager.STREAM_VOICE_CALL else AudioManager.STREAM_MUSIC
        val volumeBefore = audio.getStreamVolume(stream)
        val passage = listOf("Mount Everest, on the border of Nepal and China, is the tallest mountain on Earth.",
            "Edmund Hillary and Tenzing Norgay reached the summit together in May 1953, after weeks of careful preparation.",
            "Today, hundreds of climbers try each spring, and the weather decides who reaches the top.")
        ActivityScenario.launch(MainActivity::class.java).use {
            val interrupts = AtomicInteger()
            val heard = CopyOnWriteArrayList<String>()
            val errors = CopyOnWriteArrayList<String>()
            val voice = LiveVoice(target, false, { heard += it }, { interrupts.incrementAndGet() }, { errors += it }, communication)
            voice.start()
            var spokeMs = 0L
            var answers = 0
            try {
                waitFor(30_000) { voice.state.value == LiveState.Listening }
                assertTrue("never started listening: $errors", voice.state.value == LiveState.Listening)
                audio.setStreamVolume(stream, (audio.getStreamMaxVolume(stream) * volume + 50) / 100, 0)
                while (spokeMs < minutes * 60_000 && errors.isEmpty()) {
                    voice.beginAnswer()
                    passage.forEach(voice::speak)
                    voice.finishAnswer()
                    answers++
                    waitFor(15_000) { voice.state.value == LiveState.Speaking }
                    val at = SystemClock.elapsedRealtime()
                    waitFor(60_000) { voice.state.value != LiveState.Speaking }
                    spokeMs += SystemClock.elapsedRealtime() - at
                    SystemClock.sleep(1_500) // a turn made of echo ends here
                }
            } finally {
                voice.stop()
                audio.setStreamVolume(stream, volumeBefore, 0)
            }
            val perMinute = interrupts.get() * 60_000.0 / spokeMs.coerceAtLeast(1)
            val result = org.json.JSONObject().put("communication", communication).put("volumePercent", volume)
                .put("spokeMs", spokeMs).put("answers", answers).put("interrupts", interrupts.get())
                .put("interruptsPerMinute", perMinute).put("heardTurns", heard.size).put("heard", org.json.JSONArray(heard))
                .put("errors", org.json.JSONArray(errors)).put("metrics", voice.metrics.value.toString())
            Log.i(TAG, "SOAK $result")
            java.io.File(target.filesDir, "live-echo-${if (communication) "comm" else "normal"}-$volume.json").writeText(result.toString(2))
            assertEquals("errors: $errors", 0, errors.size)
        }
    }

    /**
     * Barge-in while the voice is speaking out loud: speech (the voice's own recording of a question, so no person is
     * needed) is fed to the listening path in real time, as the microphone would, and the time from its first sample to
     * playback paused and flushed is measured, `-e trials N` times (default 20). Covers VAD onset, the interruption and
     * the track stop; not covered: microphone capture buffering (~20-40 ms) and audio already in the speaker's hardware
     * buffer. Writes `files/live-bargein.json`.
     */
    @Test fun bargeInLatency() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(LiveVoice.missing(target, false) == null)
        val trials = InstrumentationRegistry.getArguments().getString("trials")?.toInt() ?: 20
        ActivityScenario.launch(MainActivity::class.java).use {
            var interruptedAt = 0L
            val voice = LiveVoice(target, false, {}, { interruptedAt = SystemClock.elapsedRealtime() }, {})
            voice.load()
            val (spoken, rate) = requireNotNull(voice.synthesize("Wait, stop, I have another question."))
            val speech = FloatArray((spoken.size.toLong() * 16_000 / rate).toInt()) { spoken[(it.toLong() * rate / 16_000).toInt()] }
            val silence = FloatArray(FRAME)
            val latencies = mutableListOf<Long>()
            val misses = mutableListOf<Int>()
            val estimated = mutableListOf<Long>() // the app's own onset-based barge-in figure, checked against the truth
            try {
                repeat(trials) { trial ->
                    interruptedAt = 0L
                    voice.beginAnswer()
                    voice.speak("Mount Everest, on the border of Nepal and China, is the tallest mountain on Earth, rising high above the clouds.")
                    waitFor(15_000) { voice.state.value == LiveState.Speaking }
                    // Silence for a varying while, so speech starts at a different point of the playback each time.
                    var next = SystemClock.elapsedRealtime()
                    repeat(10 + trial % 7 * 5) { next += 32; voice.hear(silence); SystemClock.sleep((next - SystemClock.elapsedRealtime()).coerceAtLeast(0)) }
                    val speechAt = SystemClock.elapsedRealtime()
                    next = speechAt
                    for (from in 0 until speech.size - FRAME step FRAME) {
                        voice.hear(speech.copyOfRange(from, from + FRAME))
                        if (interruptedAt != 0L) break
                        next += 32
                        SystemClock.sleep((next - SystemClock.elapsedRealtime()).coerceAtLeast(0))
                    }
                    if (interruptedAt == 0L) misses += trial else {
                        latencies += interruptedAt - speechAt
                        voice.metrics.value.bargeInMs?.let { estimated += it }
                    }
                    voice.finishAnswer()
                    repeat(40) { voice.hear(silence) } // let the heard turn end before the next trial
                    SystemClock.sleep(1_500)
                }
            } finally {
                voice.stop()
            }
            latencies.sort()
            val result = org.json.JSONObject().put("trials", trials).put("misses", org.json.JSONArray(misses))
                .put("p50Ms", latencies.getOrNull(latencies.size / 2)).put("p95Ms", latencies.getOrNull((latencies.size * 95 - 1) / 100))
                .put("maxMs", latencies.lastOrNull()).put("latenciesMs", org.json.JSONArray(latencies)).put("onsetEstimateMs", org.json.JSONArray(estimated))
            Log.i(TAG, "BARGEIN $result")
            java.io.File(target.filesDir, "live-bargein.json").writeText(result.toString(2))
            assertEquals("speech that never interrupted: $misses", 0, misses.size)
        }
    }

    /**
     * Microphone accuracy: listens through the real microphone for `-e seconds N` (default 600) while the PC plays a test
     * set out loud (`tools` script on the PC), and logs every heard turn with its wall-clock time, for matching against
     * the PC's playback log. `-e bangla true` for the Bangla models. Writes `files/live-mic-<label>.json` (`-e label`)
     * and the captured audio as `files/live-mic-<label>.pcm` (16 kHz mono s16le; `capturedAt` = wall clock of its first
     * sample). `-e replay <label>` feeds that recording to the same listening path in real time instead of the
     * microphone, with turn times on the recording's clock: a miss is then either not in the capture, or a pipeline drop.
     * `-e final <asr-models folder>` picks the whole-turn model (default: the installed `voice/asr-en-final`, if any).
     */
    @Test fun micTranscripts() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val args = InstrumentationRegistry.getArguments()
        val bangla = args.getString("bangla") == "true"
        val label = args.getString("label") ?: "run"
        val replay = args.getString("replay")
        assumeTrue(LiveVoice.missing(target, bangla) == null)
        val turns = org.json.JSONArray()
        val errors = CopyOnWriteArrayList<String>()
        var capturedAt = 0L
        var clock = { System.currentTimeMillis() }
        ActivityScenario.launch(MainActivity::class.java).use {
            val identity = BenchIdentity()
            recordVoiceFiles(identity, target.filesDir, bangla)
            // The app answers each turn; its first audio ends the chance to continue that turn. Modelled as 1.5 s after the
            // turn, shorter than the measured speech-end-to-first-audio p50 (ledger): continuations are under-, not over-counted.
            lateinit var voice: LiveVoice
            val latest = AtomicInteger()
            val answered = { val turn = latest.incrementAndGet(); thread(name = "answer") { SystemClock.sleep(ANSWER_MS); if (latest.get() == turn) voice.finishAnswer() }; Unit }
            voice = LiveVoice(target, bangla, { text ->
                synchronized(turns) { turns.put(org.json.JSONObject().put("at", clock()).put("text", text)) }
                answered()
            }, { latest.incrementAndGet() } /* as in the app: an interrupted answer never finishes */, { errors += it }, onContinued = { text ->
                synchronized(turns) {
                    turns.remove(turns.length() - 1)
                    turns.put(org.json.JSONObject().put("at", clock()).put("text", text).put("continued", true))
                }
                answered()
            }, turnModel = args.getString("final")?.let { java.io.File(target.filesDir, "asr-models/$it") })
            if (replay != null) {
                val source = java.io.File(target.filesDir, "live-mic-$replay.pcm").readBytes()
                capturedAt = org.json.JSONObject(java.io.File(target.filesDir, "live-mic-$replay.json").readText()).getLong("capturedAt")
                val pcm = java.nio.ByteBuffer.wrap(source).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                voice.load()
                var fed = 0L
                clock = { capturedAt + fed * 1000 / 16_000 }
                val frame = FloatArray(FRAME)
                var next = SystemClock.elapsedRealtime()
                while (pcm.remaining() >= FRAME) {
                    for (i in 0 until FRAME) frame[i] = pcm.get() / 32768f
                    voice.hear(frame)
                    fed += FRAME
                    next += 32 // real time: the recognizer thread keeps the pace it has with the microphone
                    SystemClock.sleep((next - SystemClock.elapsedRealtime()).coerceAtLeast(0))
                }
                SystemClock.sleep(3_000)
                voice.stop()
            } else {
                val capture = java.io.BufferedOutputStream(java.io.FileOutputStream(java.io.File(target.filesDir, "live-mic-$label.pcm")), 1 shl 16)
                val bytes = java.nio.ByteBuffer.allocate(FRAME * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                voice.tap = { pcm ->
                    if (capturedAt == 0L) capturedAt = System.currentTimeMillis() - FRAME * 1000L / 16_000
                    bytes.clear(); bytes.asShortBuffer().put(pcm, 0, FRAME); capture.write(bytes.array())
                }
                voice.start()
                try {
                    waitFor(30_000) { voice.state.value == LiveState.Listening }
                    assertTrue("never started listening: $errors", voice.state.value == LiveState.Listening)
                    Log.i(TAG, "MIC LISTENING")
                    SystemClock.sleep((args.getString("seconds")?.toLong() ?: 600) * 1000)
                } finally {
                    voice.stop()
                    SystemClock.sleep(1_500) // the mic thread stops within its 1 s join
                    voice.tap = null
                    capture.close()
                }
            }
            val result = org.json.JSONObject().put("bangla", bangla).put("identity", identity.toJson()).put("errors", org.json.JSONArray(errors))
                .put("capturedAt", capturedAt).put("replayOf", replay)
                .put("turns", synchronized(turns) { org.json.JSONArray(turns.toString()) })
            java.io.File(target.filesDir, "live-mic-$label.json").writeText(result.toString(2))
        }
    }

    /**
     * Acoustic barge-in, microphone to speaker: the voice speaks out loud and the PC (`barge_in.py`) plays someone
     * talking over it at a random moment after each "BARGE SPEAKING" log line. Per trial: when the voice stopped
     * (wall clock, matched with the PC's play times afterwards), the app's figure from speech onset in the microphone
     * signal to playback stopped, and the detection-to-stop time. `-e trials N` (default 20). Writes
     * `files/live-bargein-acoustic.json`.
     */
    @Test fun acousticBargeIn() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(LiveVoice.missing(target, false) == null)
        val trials = InstrumentationRegistry.getArguments().getString("trials")?.toInt() ?: 20
        ActivityScenario.launch(MainActivity::class.java).use {
            var interruptedAt = 0L
            val errors = CopyOnWriteArrayList<String>()
            val voice = LiveVoice(target, false, {}, { interruptedAt = System.currentTimeMillis() }, { errors += it })
            voice.start()
            val rows = org.json.JSONArray()
            try {
                waitFor(30_000) { voice.state.value == LiveState.Listening }
                assertTrue("never started listening: $errors", voice.state.value == LiveState.Listening)
                repeat(trials) { trial ->
                    interruptedAt = 0L
                    voice.beginAnswer()
                    listOf("Mount Everest, on the border of Nepal and China, is the tallest mountain on Earth.",
                        "Edmund Hillary and Tenzing Norgay reached the summit together in May 1953, after weeks of careful preparation.",
                        "Today, hundreds of climbers try each spring, and the weather decides who reaches the top.").forEach(voice::speak)
                    voice.finishAnswer()
                    waitFor(15_000) { voice.state.value == LiveState.Speaking }
                    val speakingAt = System.currentTimeMillis()
                    Log.i(TAG, "BARGE SPEAKING $trial")
                    waitFor(25_000) { interruptedAt != 0L || voice.state.value == LiveState.Listening }
                    val m = voice.metrics.value
                    rows.put(org.json.JSONObject().put("trial", trial).put("speakingAt", speakingAt).put("interruptedAt", interruptedAt)
                        .put("bargeInMs", if (interruptedAt != 0L) m.bargeInMs else null).put("interruptMs", if (interruptedAt != 0L) m.interruptMs else null))
                    Log.i(TAG, "BARGE DONE $trial")
                    waitFor(10_000) { voice.state.value == LiveState.Listening } // the PC's speech ends its turn
                    SystemClock.sleep(1_000)
                }
            } finally {
                voice.stop()
            }
            java.io.File(target.filesDir, "live-bargein-acoustic.json").writeText(org.json.JSONObject().put("errors", org.json.JSONArray(errors)).put("rows", rows).toString(2))
            assertEquals("errors: $errors", 0, errors.size)
        }
    }

    /**
     * What the microphone actually captures: `-e seconds N` (default 8) from `-e source voice|mic|recognition`
     * (VOICE_COMMUNICATION with the Live screen's echo canceller and noise suppressor, plain MIC, or VOICE_RECOGNITION),
     * written to `files/mic-probe-<source>.wav` with its level in dBFS per second in logcat.
     */
    @android.annotation.SuppressLint("MissingPermission")
    private fun wav(pcm: ShortArray, rate: Int): ByteArray {
        val data = java.nio.ByteBuffer.allocate(44 + pcm.size * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        data.put("RIFF".toByteArray()).putInt(36 + pcm.size * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
            .putInt(rate).putInt(rate * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(pcm.size * 2)
        pcm.forEach { data.putShort(it) }
        return data.array()
    }

    @Test fun micProbe() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val args = InstrumentationRegistry.getArguments()
        val source0 = args.getString("source") ?: "voice"
        // `-e mode communication`: capture as NiteLM Live's hands-free candidate does (IN_COMMUNICATION, loudspeaker).
        val communication = args.getString("mode") == "communication"
        val name = if (communication) "$source0-comm" else source0
        val seconds = args.getString("seconds")?.toInt() ?: 8
        val source = mapOf("voice" to android.media.MediaRecorder.AudioSource.VOICE_COMMUNICATION, "mic" to android.media.MediaRecorder.AudioSource.MIC,
            "recognition" to android.media.MediaRecorder.AudioSource.VOICE_RECOGNITION).getValue(source0)
        val audio = target.getSystemService(AudioManager::class.java)
        val modeBefore = audio.mode
        if (communication) {
            audio.mode = AudioManager.MODE_IN_COMMUNICATION
            audio.availableCommunicationDevices.firstOrNull { it.type == android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }?.let(audio::setCommunicationDevice)
        }
        try { ActivityScenario.launch(MainActivity::class.java).use {
            val rate = 16_000
            val recorder = android.media.AudioRecord(source, rate, android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT, rate)
            val effects = if (source0 == "voice") listOfNotNull(
                android.media.audiofx.AcousticEchoCanceler.create(recorder.audioSessionId), android.media.audiofx.NoiseSuppressor.create(recorder.audioSessionId)
            ).onEach { it.enabled = true } else emptyList()
            // `-e dual recognition|mic|unprocessed`: a second recorder on that source at the same time, so the processed and
            // unprocessed captures hold the same speech.
            val dual = args.getString("dual")?.let { d ->
                d to android.media.AudioRecord(mapOf("mic" to android.media.MediaRecorder.AudioSource.MIC,
                    "recognition" to android.media.MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    "unprocessed" to android.media.MediaRecorder.AudioSource.UNPROCESSED).getValue(d),
                    rate, android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT, rate)
            }
            val pcm = ShortArray(rate * seconds)
            val pcm2 = ShortArray(if (dual != null) rate * seconds else 0)
            recorder.startRecording()
            dual?.second?.startRecording()
            Log.i(TAG, "PROBE RECORDING $name at ${System.currentTimeMillis()}")
            val other = dual?.let { (_, r) -> kotlin.concurrent.thread {
                var at = 0
                while (at < pcm2.size) { val n = r.read(pcm2, at, pcm2.size - at); if (n <= 0) break; at += n }
            } }
            var at = 0
            while (at < pcm.size) { val n = recorder.read(pcm, at, pcm.size - at); if (n <= 0) break; at += n }
            other?.join()
            recorder.stop(); effects.forEach { it.release() }; recorder.release()
            dual?.let { (d, r) -> r.stop(); r.release(); java.io.File(target.filesDir, "mic-probe-$d.wav").writeBytes(wav(pcm2, rate)) }
            val levels = (0 until seconds).map { s ->
                val rms = Math.sqrt((s * rate until (s + 1) * rate).sumOf { (pcm[it] / 32768.0).let { v -> v * v } } / rate)
                Math.round(20 * Math.log10(rms.coerceAtLeast(1e-9)))
            }
            Log.i(TAG, "PROBE $name dBFS per second: $levels peak=${pcm.maxOf { Math.abs(it.toInt()) }}")
            java.io.File(target.filesDir, "mic-probe-$name.wav").writeBytes(wav(pcm, rate))
        } } finally {
            if (communication) { audio.clearCommunicationDevice(); audio.mode = modeBefore }
        }
    }

    private fun waitFor(ms: Long, done: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + ms
        while (!done() && SystemClock.elapsedRealtime() < end) SystemClock.sleep(50)
    }

    private companion object {
        const val TAG = "NiteLiveEcho"
        const val FRAME = 512 // 32 ms at 16 kHz, the microphone frame
        const val ANSWER_MS = 1_500L
    }
}
