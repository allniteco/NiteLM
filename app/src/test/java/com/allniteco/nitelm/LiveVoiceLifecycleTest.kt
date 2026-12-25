package com.allniteco.nitelm

import com.allniteco.nitelm.core.LiveMicrophone
import com.allniteco.nitelm.core.LiveModels
import com.allniteco.nitelm.core.LivePlatform
import com.allniteco.nitelm.core.LiveSpeaker
import com.allniteco.nitelm.core.LiveState
import com.allniteco.nitelm.core.LiveTts
import com.allniteco.nitelm.core.LiveVoice
import com.allniteco.nitelm.core.RecognizerStream
import com.allniteco.nitelm.core.SessionGate
import com.allniteco.nitelm.core.SpeechDetector
import com.allniteco.nitelm.core.StreamingRecognizer
import com.allniteco.nitelm.core.WholeRecognizer
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.random.Random
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The real [LiveVoice] on its real threads, over a phone and speech models that record every misuse: a call into a
 * released model, a release during a call, a second release, two sessions' models at once. Workers wait at latches the
 * tests open, so each stop meets them exactly where the test says.
 */
class LiveVoiceLifecycleTest {
    private val uncaught = CopyOnWriteArrayList<Throwable>()
    private var handlerBefore: Thread.UncaughtExceptionHandler? = null

    @Before fun catchCrashes() {
        handlerBefore = Thread.getDefaultUncaughtExceptionHandler()
        // On Android any of these ends the process.
        Thread.setDefaultUncaughtExceptionHandler { _, e -> uncaught += e }
    }

    @After fun noCrashes() {
        Thread.setDefaultUncaughtExceptionHandler(handlerBefore)
        assertEquals("uncaught on a worker thread", emptyList<Throwable>(), uncaught.toList())
    }

    // T1: synthesis outlives any wait

    /** NITELM_LONG_HOLD=1 also holds synthesis for 15 and 60 seconds (one minute in all: the cases run side by side). */
    @Test fun aVoiceStillSynthesizingIsNeverReleased() {
        val holds = if (System.getenv("NITELM_LONG_HOLD") == "1") listOf(6L, 15L, 60L) else listOf(6L)
        val failures = CopyOnWriteArrayList<String>()
        holds.flatMap { s -> listOf("warm-up", "answer").map { s to it } }.map { (seconds, phase) ->
            thread {
                val world = World()
                val live = Session(world, gate = SessionGate())
                try {
                    if (phase == "warm-up") world.holdSpeech = true
                    live.voice.start()
                    if (phase == "answer") {
                        live.listening()
                        eventually("warm-up") { world.said.get() == 1 }
                        world.holdSpeech = true
                        live.voice.beginAnswer()
                        live.voice.speak("A long sentence.")
                    }
                    eventually("synthesis under way") { world.speaking.get() == 1 }
                    live.voice.stop()
                    val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds)
                    while (System.nanoTime() < until) {
                        assertEquals("$phase, $seconds s", emptyList<String>(), world.misuse.toList())
                        if (live.voice.awaitReleased(50)) { Thread.sleep(50); throw AssertionError("called done during synthesis: ${world.misuse}") }
                    }
                    // What synthesis does not use is not kept waiting for it.
                    assertEquals("microphone", 0, world.recorders.get())
                    assertTrue("recognizers", world.natives.filter { it.name != "voice" }.all { it.releases.get() == 1 })
                    world.openSpeech()
                    live.released()
                    world.check()
                } catch (e: Throwable) { failures += "$phase, $seconds s: $e" } finally { world.openAll() }
            }
        }.forEach { it.join() }
        assertEquals(emptyList<String>(), failures.toList())
    }

    @Test fun aSessionClosedWhileLoadingReleasesWhatTheLoadStillMakes() {
        val world = World().apply { holdLoads = true }
        val live = Session(world)
        live.voice.start()
        eventually("loading") { world.loading.get() == 1 }
        live.voice.stop()
        live.voice.stop()
        assertFalse(live.voice.awaitReleased(100))
        world.openLoads()
        live.released()
        world.check()
        assertEquals("the microphone was never opened", 0, world.opened.get())
        assertEquals(emptyList<String>(), live.events.toList())
    }

    @Test fun blockedPlaybackEndsWithTheSession() {
        val world = World()
        val live = Session(world)
        live.voice.start()
        live.listening()
        world.holdPlayback = true
        live.voice.beginAnswer()
        live.voice.speak("Hello there.")
        eventually("playing") { world.writing.get() == 1 }
        live.voice.stop()
        live.released()
        world.check()
    }

    @Test fun aVoiceThatIsStoppedBeforeStartingNeverLoads() {
        val world = World()
        val live = Session(world)
        live.voice.stop()
        live.voice.start()
        live.released()
        assertEquals(0, world.natives.size)
        world.check()
    }

    @Test fun aSessionStoppedWhileTheMicrophoneOpensStaysEnded() {
        val world = World()
        val live = Session(world)
        world.onRecording = { live.voice.stop() }
        live.voice.start()
        live.released()
        assertEquals(LiveState.Ended, live.voice.state.value)
        world.check()
    }

    // T2: 500 schedules of what a person, the system and the workers can do, in seeded orders

    @Test fun anyOrderOfEventsReleasesEverythingOnce() {
        val reached = sortedMapOf<String, Int>()
        repeat(SCHEDULES) { seed ->
            val random = Random(seed)
            val world = World().apply { holdLoads = random.nextInt(4) == 0; holdSpeech = random.nextInt(3) == 0; holdPlayback = random.nextBoolean() }
            val gate = SessionGate()
            val sessions = mutableListOf<Session>()
            val steps = mutableListOf<String>()
            /** Gives the workers time to get somewhere, or to block, before the next step. */
            fun settle(done: (LiveState?) -> Boolean) {
                val until = System.nanoTime() + 5_000_000
                while (System.nanoTime() < until && !done(sessions.lastOrNull()?.voice?.state?.value)) Thread.yield()
            }
            fun step(name: String, act: () -> Unit) {
                sessions.lastOrNull()?.let { if (!it.stopped) reached.merge("$name while ${it.voice.state.value}", 1, Int::plus) }
                steps += name; act(); world.main.drain()
            }
            try {
                repeat(6 + random.nextInt(14)) {
                    val current = sessions.lastOrNull()
                    when (random.nextInt(20)) {
                        // The Live screen's order: the old session is stopped, then the next one starts.
                        0, 1, 2 -> step("reopen") { current?.stop(); sessions += Session(world, gate, world.main).also { it.voice.start() }; if (random.nextInt(4) > 0) settle { it == LiveState.Listening } }
                        3 -> step("stop") { current?.stop() }
                        4 -> step("stop twice") { current?.stop(); current?.stop() }
                        5 -> step("finish a load") { world.loads.release() }
                        6 -> step("finish a sentence") { world.speech.release() }
                        7 -> step("speech") { world.hear(LOUD, LOUD, LOUD) }
                        8 -> step("silence") { world.hear(QUIET, QUIET, QUIET) }
                        9 -> step("answer") { current?.voice?.run { beginAnswer(); speak("One."); speak("Two."); finishAnswer() }; settle { it == LiveState.Speaking } }
                        10 -> step("tap") { current?.voice?.interrupt() }
                        11 -> step("focus lost") { world.loseAudio() }
                        12 -> step("microphone fails") { world.failMicrophone() }
                        15 -> step("microphone silenced") { world.silenceMicrophone() }
                        13, 14 -> step("whole turn") { world.hear(LOUD, LOUD, QUIET, QUIET); settle { it == LiveState.Thinking } }
                        else -> step("wait") { current?.voice?.state?.value.let { from -> settle { it != from } } }
                    }
                    if (random.nextBoolean()) Thread.yield()
                }
                sessions.forEach { it.stop() }
                world.openAll()
                sessions.forEach { it.released() }
                world.main.drain()
                world.check()
                assertEquals("callbacks after stop", emptyList<String>(), sessions.flatMap { it.late })
                assertTrue("not over: ${sessions.map { it.voice.state.value }}", sessions.all { it.voice.state.value == LiveState.Ended })
                assertTrue("one ending each", sessions.all { s -> s.events.count { it.startsWith("ended") } <= 1 })
            } catch (e: Throwable) {
                world.openAll()
                throw AssertionError("schedule $seed ($steps): ${e.message}", e)
            }
        }
        println("schedules reached: $reached")
        for (state in LiveState.entries) assertTrue("no session was left while $state: $reached",
            state == LiveState.Ended || listOf("stop", "stop twice", "reopen", "focus lost").any { "$it while $state" in reached })
    }

    @Test fun reopeningWaitsForThePreviousSessionsModels() {
        val world = World().apply { holdSpeech = true }
        val gate = SessionGate()
        val first = Session(world, gate).also { it.voice.start() }
        eventually("warm-up") { world.speaking.get() == 1 }
        first.voice.stop()
        // Opened and closed again while the first still synthesizes: these never load at all.
        repeat(5) { Session(world, gate).run { voice.start(); voice.stop(); released() } }
        val last = Session(world, gate).also { it.voice.start() }
        Thread.sleep(100) // a wrong second load would show up here; the right one cannot start
        assertEquals("sets loaded while the first is still in use", 1, world.sets.get())
        world.openSpeech()
        last.listening()
        assertEquals(2, world.sets.get())
        last.voice.stop()
        first.released(); last.released()
        world.check()
    }

    // T3: losing the audio or the microphone ends the session, in every state

    @Test fun deniedFocusNeverOpensTheMicrophone() {
        val world = World().apply { grantAudio = false }
        val live = Session(world)
        live.voice.start()
        live.released()
        assertEquals(listOf("ended: ${LiveVoice.AUDIO_TAKEN}"), live.events.toList())
        assertEquals(LiveState.Ended, live.voice.state.value)
        assertEquals("recorders opened", 0, world.opened.get())
        world.check()
    }

    @Test fun losingAudioEndsTheSessionInEveryState() {
        for (state in listOf(LiveState.Listening, LiveState.Hearing, LiveState.Thinking, LiveState.Speaking))
            for (reason in listOf(LiveVoice.AUDIO_TAKEN, LiveVoice.NO_MICROPHONE)) {
                val world = World()
                val live = Session(world)
                live.voice.start()
                live.listening()
                eventually("warm-up") { world.said.get() == 1 }
                when (state) {
                    LiveState.Hearing -> world.hear(LOUD, LOUD)
                    LiveState.Thinking -> world.hear(LOUD, LOUD, QUIET, QUIET)
                    LiveState.Speaking -> { world.holdPlayback = true; live.voice.beginAnswer(); live.voice.speak("An answer.") }
                    else -> Unit
                }
                eventually("$state") { live.voice.state.value == state && (state != LiveState.Thinking || live.events.size == 1) }
                val before = live.events.size
                world.loseAudio(reason)
                world.loseAudio(reason)
                live.released()
                assertEquals("$state", LiveState.Ended, live.voice.state.value)
                assertEquals("$state: told once", listOf("ended: $reason"), live.events.drop(before))
                assertEquals("$state: still recording", 0, world.recording.get())
                // Nothing brings it back: not more speech, an answer, a tap or another start.
                live.voice.start(); live.voice.beginAnswer(); live.voice.speak("Late."); live.voice.finishAnswer(); live.voice.interrupt()
                live.voice.hear(FloatArray(LiveVoice.WINDOW) { .9f })
                assertEquals("$state", LiveState.Ended, live.voice.state.value)
                assertEquals("$state: reopened", 1, world.opened.get())
                assertEquals("$state", before + 1, live.events.size)
                world.check()
            }
    }

    @Test fun aWithdrawnPermissionIsReportedAsSuch() {
        val world = World().apply { openFailure = SecurityException("no") }
        val live = Session(world)
        live.voice.start()
        live.released()
        assertEquals(listOf("ended: ${LiveVoice.NO_MICROPHONE}"), live.events.toList())
        world.check()
    }

    // T4: every way a recorder can fail

    @Test fun aFailingRecorderEndsTheSessionOnce() {
        val cases = mapOf<String, World.() -> Unit>(
            "constructor" to { openFailure = IllegalArgumentException("bad rate") },
            "start" to { startFailure = IllegalStateException("startRecording") },
            "read throws" to { frames.put(IllegalStateException("read")) },
            "ERROR" to { frames.put(-1) }, "ERROR_BAD_VALUE" to { frames.put(-2) },
            "ERROR_INVALID_OPERATION" to { frames.put(-3) }, "ERROR_DEAD_OBJECT" to { frames.put(-6) },
            "endless empty reads" to { emptyReads = true },
            "stop throws too" to { haltFailure = IllegalStateException("stop"); frames.put(-6) },
            "release throws too" to { releaseFailure = IllegalStateException("release"); frames.put(-6) },
        )
        for ((name, fail) in cases) {
            val world = World().apply(fail)
            val live = Session(world)
            live.voice.start()
            live.released()
            assertEquals("$name: ${live.events}", 1, live.events.size)
            assertTrue("$name: ${live.events}", live.events.single().startsWith("ended: "))
            assertEquals(name, LiveState.Ended, live.voice.state.value)
            assertEquals("$name: recorders left open", 0, world.recorders.get())
            world.check()
        }
    }

    /** What Android does to Live during another app's call: the recorder runs, and hears nothing. */
    @Test fun aSilencedMicrophoneEndsTheSession() {
        for (fromTheStart in listOf(true, false)) {
            val world = World()
            val live = Session(world)
            if (fromTheStart) world.onRecording = { world.silenceMicrophone() }
            live.voice.start()
            if (!fromTheStart) { live.listening(); world.silenceMicrophone(); world.silenceMicrophone() }
            eventually("ended, silenced from the start: $fromTheStart") { live.voice.state.value == LiveState.Ended }
            live.released()
            assertEquals(listOf("ended: ${LiveVoice.MIC_SILENCED}"), live.events.toList())
            assertEquals("recorders left open", 0, world.recorders.get())
            assertEquals("reopened", 1, world.opened.get())
            world.check()
        }
    }

    @Test fun modelsThatCannotLoadAreReportedOnce() {
        val world = World().apply { loadFailure = IllegalStateException("corrupt") }
        val live = Session(world)
        live.voice.start()
        live.released()
        assertEquals(listOf("ended: The voice models could not be loaded"), live.events.toList())
        // The next session is not locked out.
        world.loadFailure = null
        val next = Session(world, live.gate)
        next.voice.start(); next.listening(); next.voice.stop(); next.released()
        world.check()
    }

    @Test fun shortReadsLoseNoAudio() {
        val world = World()
        val live = Session(world)
        val captured = CopyOnWriteArrayList<Short>()
        live.voice.tap = { pcm -> pcm.forEach { captured += it } }
        val sent = ShortArray(LiveVoice.WINDOW * 3) { it.toShort() }
        for (part in listOf(sent.copyOfRange(0, 100), sent.copyOfRange(100, 700), sent.copyOfRange(700, sent.size))) world.frames.put(part)
        live.voice.start()
        eventually("three frames") { captured.size == sent.size }
        live.voice.stop(); live.released()
        assertEquals(sent.toList(), captured.toList())
        world.check()
    }

    // T5: an old session cannot reach the next one

    @Test fun callbacksOfAStoppedSessionNeverRun() {
        val world = World()
        val gate = SessionGate()
        val old = Session(world, gate, world.main)
        old.voice.start()
        old.listening()
        world.hear(LOUD, LOUD, QUIET, QUIET)
        eventually("a turn waits for the main thread") { world.main.size == 1 }
        old.voice.interrupt() // a second one: the interruption
        world.loseAudio() // and a third: the ending
        old.stop()
        val next = Session(world, gate, world.main).also { it.voice.start() }
        next.listening()
        world.main.drain()
        assertEquals("delivered after stop", emptyList<String>(), old.events.toList())
        // The old session's commands do nothing either, and the new one's callbacks still arrive.
        old.voice.speak("Stale."); old.voice.finishAnswer(); old.voice.interrupt()
        world.hear(LOUD, LOUD, QUIET, QUIET)
        eventually("the new session's turn") { world.main.drain(); next.events.isNotEmpty() }
        assertEquals(listOf("heard: word word"), next.events.toList())
        assertEquals(LiveState.Thinking, next.voice.state.value)
        next.stop()
        old.released(); next.released()
        world.check()
    }

    @Test fun workThatFinishesLateSaysNothingInTheNextSession() {
        val world = World()
        val gate = SessionGate()
        val old = Session(world, gate).also { it.voice.start() }
        old.listening()
        eventually("warm-up") { world.said.get() == 1 }
        world.holdSpeech = true
        old.voice.beginAnswer(); old.voice.speak("Old answer.")
        eventually("synthesis") { world.speaking.get() == 1 }
        old.voice.stop()
        val next = Session(world, gate).also { it.voice.start() }
        val playedBefore = world.played.get()
        world.openSpeech()
        next.listening()
        assertEquals("the old answer was played", playedBefore, world.played.get())
        next.voice.stop()
        old.released(); next.released()
        world.check()
    }

    // T6: commands racing the shutdown

    /** The first frame of speech creates the recognizer's thread: a session closed at that moment once never let go. */
    @Test fun closingOnTheFirstFrameOfSpeechReleasesEverything() {
        repeat(1_000) {
            // The frame is being heard when the session ends, and queues its recognition just as the release is queued.
            val world = World().apply { hearUntilRetired = CountDownLatch(1) }
            val live = Session(world)
            live.voice.load()
            val hearing = thread { live.voice.hear(FloatArray(LiveVoice.WINDOW) { .9f }) }
            eventually("hearing") { world.heard.get() == 1 }
            live.voice.stop()
            hearing.join()
            live.released()
            world.check()
        }
    }

    @Test fun commandsDuringShutdownNeverThrow() {
        repeat(100) {
            val world = World()
            val live = Session(world)
            live.voice.start()
            live.listening()
            val go = CountDownLatch(1)
            val thrown = CopyOnWriteArrayList<Throwable>()
            val racers = List(4) { n ->
                thread {
                    go.await()
                    try {
                        repeat(20) {
                            when (n) {
                                0 -> { live.voice.beginAnswer(); live.voice.speak("Hi.") }
                                1 -> live.voice.finishAnswer()
                                2 -> live.voice.interrupt()
                                else -> live.voice.hear(FloatArray(LiveVoice.WINDOW) { i -> if (i % 2 == 0) .9f else 0f })
                            }
                        }
                    } catch (e: Throwable) { thrown += e }
                }
            }
            go.countDown()
            live.voice.stop()
            racers.forEach { it.join() }
            live.released()
            assertEquals(emptyList<Throwable>(), thrown.toList())
            world.check()
        }
    }

    @Test fun aRecognizerThatFailsEndsTheSessionInsteadOfTheApp() {
        val world = World().apply { decodeFailure = IllegalStateException("decode") }
        val live = Session(world)
        live.voice.start()
        live.listening()
        world.hear(LOUD, LOUD)
        live.released()
        assertEquals(1, live.events.size)
        world.check()
    }

    @Test fun aSpeakerThatFailsIsReportedAndListeningGoesOn() {
        val world = World().apply { speakerFailure = UnsupportedOperationException("no track") }
        val live = Session(world)
        live.voice.start()
        live.listening()
        live.voice.beginAnswer(); live.voice.speak("Hi."); live.voice.finishAnswer()
        eventually("reported") { live.events.isNotEmpty() }
        eventually("listening again") { live.voice.state.value == LiveState.Listening }
        assertEquals(listOf("error: The voice could not speak"), live.events.toList())
        live.voice.stop(); live.released()
        world.check()
    }

    private companion object { const val SCHEDULES = 500; const val LOUD = 1; const val QUIET = 0 }
}

private fun eventually(what: String, met: () -> Boolean) {
    val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
    while (!met()) { check(System.nanoTime() < until) { "never happened: $what" }; Thread.sleep(1) }
}

/** The Live screen's main thread: callbacks wait here until the test runs them. */
private class MainThread : Executor {
    private val queue = ConcurrentLinkedQueue<Runnable>()
    val size get() = queue.size
    override fun execute(task: Runnable) { queue += task }
    fun drain() { while (true) (queue.poll() ?: return).run() }
}

/** One [LiveVoice] and what it told its caller. */
private class Session(world: World, val gate: SessionGate = SessionGate(), callbacks: Executor = Executor { it.run() }) {
    val events = CopyOnWriteArrayList<String>()
    val late = CopyOnWriteArrayList<String>()
    @Volatile var stopped = false; private set
    private fun event(text: String) { events += text; if (stopped) late += text }
    val voice = LiveVoice(world, { event("heard: $it") }, { event("interrupted") }, { event("error: $it") },
        onEnded = { event("ended: $it") }, callbacks = callbacks, gate = gate)
    fun stop() { voice.stop(); stopped = true }
    fun listening() = eventually("listening") { voice.state.value == LiveState.Listening }
    fun released() = check(voice.awaitReleased(10_000)) {
        "resources were not released; " + Thread.getAllStackTraces().filterKeys { it.name.startsWith("live-") }
            .map { (t, at) -> "${t.name} ${t.state}: ${at.take(9).joinToString(" < ") { "${it.fileName}:${it.lineNumber}" }}" }.joinToString("\n")
    }
}

/** A phone and speech models shared by every session of a test. */
private class World : LivePlatform {
    val main = MainThread()
    val misuse = CopyOnWriteArrayList<String>()
    val natives = CopyOnWriteArrayList<Native>()
    private val alive = AtomicInteger()
    /** Model sets loaded so far. */
    val sets = AtomicInteger()

    @Volatile var holdLoads = false
    @Volatile var holdSpeech = false
    @Volatile var holdPlayback = false
    @Volatile var grantAudio = true
    @Volatile var emptyReads = false
    @Volatile var loadFailure: Exception? = null
    @Volatile var openFailure: Exception? = null
    @Volatile var startFailure: Exception? = null
    @Volatile var haltFailure: Exception? = null
    @Volatile var releaseFailure: Exception? = null
    @Volatile var decodeFailure: Exception? = null
    @Volatile var speakerFailure: Exception? = null
    @Volatile var onRecording = {}
    /** Holds the first frame in the VAD until the session gives the audio back. */
    @Volatile var hearUntilRetired: CountDownLatch? = null
    val heard = AtomicInteger()
    val loads = Semaphore(0)
    val speech = Semaphore(0)
    val loading = AtomicInteger()
    val speaking = AtomicInteger()
    val writing = AtomicInteger()
    val said = AtomicInteger()
    val played = AtomicInteger()
    val opened = AtomicInteger()
    val recorders = AtomicInteger()
    val recording = AtomicInteger()
    /** What the microphone gives next: samples, an error code or an exception. */
    val frames = LinkedBlockingQueue<Any>()
    private val owners = CopyOnWriteArrayList<(String) -> Unit>()
    private val silenced = CopyOnWriteArrayList<() -> Unit>()

    /** Also tells recorders that are gone: Android's news can come late. */
    fun silenceMicrophone() = silenced.forEach { it() }

    fun openLoads() { holdLoads = false; loads.release(1_000) }
    fun openSpeech() { holdSpeech = false; speech.release(1_000) }
    fun openAll() { openLoads(); openSpeech(); holdPlayback = false }
    fun hear(vararg loudness: Int) = loudness.forEach { l -> frames.put(ShortArray(LiveVoice.WINDOW) { if (l > 0) 30_000 else 0 }) }
    fun failMicrophone() = frames.put(-6)
    fun loseAudio(reason: String = LiveVoice.AUDIO_TAKEN) = owners.forEach { it(reason) } // iterates a snapshot

    fun check() {
        assertEquals("misuse", emptyList<String>(), misuse.toList())
        assertEquals("not released exactly once", emptyList<String>(), natives.filter { it.releases.get() != 1 }.map { "${it.name} x${it.releases}" })
        assertEquals("recorders left", 0, recorders.get())
        assertEquals("still recording", 0, recording.get())
        assertEquals("audio focus not given back", 0, owners.size)
    }

    inner class Native(val name: String) {
        private val calls = AtomicInteger()
        val releases = AtomicInteger()
        init { natives += this }
        fun <T> use(act: () -> T): T {
            if (releases.get() > 0) misuse += "$name used after release"
            calls.incrementAndGet()
            try { return act() } finally {
                if (releases.get() > 0) misuse += "$name released during a call"
                calls.decrementAndGet()
            }
        }
        fun release() {
            if (calls.get() > 0) misuse += "$name released during a call"
            if (releases.incrementAndGet() > 1) misuse += "$name released twice"
            if (name == "voice") alive.decrementAndGet()
        }
    }

    override val tooHot = false

    override fun load(wanted: () -> Boolean): LiveModels {
        loading.incrementAndGet()
        if (alive.incrementAndGet() > 1) misuse += "two sessions' models at once"
        if (holdLoads) loads.acquire()
        loadFailure?.let { alive.decrementAndGet(); throw it }
        sets.incrementAndGet()
        return LiveModels(Detector("vad"), Detector("onset vad"), Streaming(), null, null, Voice())
    }

    private inner class Detector(name: String) : SpeechDetector {
        private val native = Native(name)
        @Volatile private var loud = false
        override fun accept(frame: FloatArray) = native.use { heard.incrementAndGet(); hearUntilRetired?.await(); loud = frame.any { it > .5f } }
        override val speaking get() = native.use { loud }
        override fun segment(): FloatArray? = native.use { null }
        override fun reset() = native.use { loud = false }
        override fun release() = native.release()
    }

    private inner class Streaming : StreamingRecognizer {
        private val native = Native("recognizer")
        override fun open(): RecognizerStream = native.use { Stream() }
        override fun release() = native.release()
        private inner class Stream : RecognizerStream {
            private val own = Native("stream")
            private var words = 0
            override fun accept(samples: FloatArray) = own.use { if (samples.any { it > .5f }) words++ }
            override fun finish() = own.use { }
            override fun decode() = own.use { native.use { decodeFailure?.let { throw it }; true } }
            override val text get() = own.use { native.use { List(words) { "word" }.joinToString(" ") } }
            override fun release() = own.release()
        }
    }

    private inner class Voice : LiveTts {
        private val native = Native("voice")
        override val rate get() = native.use { 16_000 }
        override fun say(text: String, sink: (FloatArray) -> Boolean): FloatArray = native.use {
            speaking.incrementAndGet()
            if (holdSpeech) speech.acquire()
            val audio = FloatArray(1_600)
            sink(audio)
            speaking.decrementAndGet()
            said.incrementAndGet()
            audio
        }
        override fun release() = native.release()
    }

    override fun takeAudio(onLost: (String) -> Unit): Boolean { if (grantAudio) owners += onLost; mine.set(onLost); return grantAudio }
    /** The session taking and giving the audio back does both on its own worker. */
    private val mine = ThreadLocal<(String) -> Unit>()
    override fun giveAudioBack() { hearUntilRetired?.countDown(); mine.get()?.let { owners -= it } }

    override fun microphone(): LiveMicrophone {
        openFailure?.let { throw it }
        opened.incrementAndGet(); recorders.incrementAndGet()
        return object : LiveMicrophone {
            private val native = Native("recorder")
            private val on = java.util.concurrent.atomic.AtomicBoolean()
            private var rest = ShortArray(0)
            override fun start(onSilenced: () -> Unit) = native.use { silenced += onSilenced; startFailure?.let { throw it }; if (on.compareAndSet(false, true)) recording.incrementAndGet(); onRecording() }
            override fun read(buffer: ShortArray, from: Int, count: Int): Int = native.use {
                if (rest.isEmpty()) while (true) {
                    if (!on.get() || emptyReads) return@use 0
                    when (val next = frames.poll(1, TimeUnit.MILLISECONDS)) {
                        null -> continue
                        is Int -> return@use next
                        is Exception -> throw next
                        is ShortArray -> { rest = next; break }
                    }
                }
                val n = minOf(count, rest.size)
                rest.copyInto(buffer, from, 0, n)
                rest = rest.copyOfRange(n, rest.size)
                n
            }
            override fun halt() { if (on.compareAndSet(true, false)) recording.decrementAndGet(); haltFailure?.let { throw it } }
            override fun release() { if (on.compareAndSet(true, false)) recording.decrementAndGet(); recorders.decrementAndGet(); native.release(); releaseFailure?.let { throw it } }
        }
    }

    override fun speaker(rate: Int): LiveSpeaker {
        speakerFailure?.let { throw it }
        return object : LiveSpeaker {
            private val native = Native("speaker")
            @Volatile private var on = false
            override fun play() { native.use { on = true } }
            override fun write(samples: FloatArray, from: Int, count: Int): Int = native.use {
                writing.incrementAndGet()
                while (holdPlayback && on) Thread.sleep(1) // a full buffer: only silence() or room ends the wait
                writing.decrementAndGet()
                played.incrementAndGet()
                count
            }
            override fun silence() { on = false }
            override val underruns get() = 0
            override fun release() = native.release()
        }
    }
}
