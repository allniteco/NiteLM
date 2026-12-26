package com.allniteco.nitelm

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.allniteco.nitelm.core.GenerationEvent
import com.allniteco.nitelm.core.GenerationRequest
import com.allniteco.nitelm.core.LiveState
import com.allniteco.nitelm.core.LiveVoice
import com.allniteco.nitelm.core.Message
import com.allniteco.nitelm.core.Mode
import com.allniteco.nitelm.core.NativeEngine
import com.allniteco.nitelm.core.Preferences
import com.allniteco.nitelm.core.liveStyle
import com.allniteco.nitelm.core.nextUtterance
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The model a device test asks: `-e model <start of its file name>`, or the smallest installed. */
internal fun installedModel(): File? = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "models").listFiles().orEmpty()
    .filter { it.extension == "gguf" && it.name.startsWith(InstrumentationRegistry.getArguments().getString("model").orEmpty()) }
    .minByOrNull { it.length() }

/**
 * NiteLM Live's lifecycle on the phone: the real recorder, echo canceller, speech models, chat model and speaker. The
 * microphone really records, but each frame is replaced by a fixture (the voice's own recording of a question) or by
 * silence before it is used, so the runs need nobody, repeat exactly and never look at the room. Timings are therefore
 * software timings of injected speech, not microphone-to-speaker ones. Writes `files/live-session-<test>.json`.
 */
@RunWith(AndroidJUnit4::class)
class LiveSessionDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext
    private val args = InstrumentationRegistry.getArguments()
    private val audio = target.getSystemService(AudioManager::class.java)
    private val power = target.getSystemService(PowerManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var volumeBefore = 0
    private val began = SystemClock.elapsedRealtime()

    @Before fun ready() {
        assumeTrue("English voice models", LiveVoice.missing(target, false) == null)
        assertEquals("grant the microphone to ${target.packageName}", PackageManager.PERMISSION_GRANTED,
            target.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO))
        // `-e online true|false`: the network this app itself has, so that an offline run is proven to be one.
        args.getString("online")?.let { expected ->
            val reached = runCatching { java.net.Socket().use { it.connect(java.net.InetSocketAddress("1.1.1.1", 443), 4_000) } }
            Log.i(TAG, "NETWORK reached=${reached.isSuccess} ${reached.exceptionOrNull() ?: ""}")
            assertEquals("network from inside the app", expected.toBoolean(), reached.isSuccess)
        }
        volumeBefore = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, args.getString("volume")?.toInt() ?: 1, 0)
    }

    @After fun restore() = audio.setStreamVolume(AudioManager.STREAM_MUSIC, volumeBefore, 0)

    // What the process holds

    private fun threadNames() = File("/proc/self/task").listFiles().orEmpty().mapNotNull { runCatching { File(it, "comm").readText().trim() }.getOrNull() }
    private fun liveThreads() = threadNames().filter { it.startsWith("live-") }

    /** Recorders active on the whole phone, as Android reports them. */
    private fun recorders() = audio.activeRecordingConfigurations.size

    /** Android lists a recorder a few milliseconds after it starts. */
    private fun recording(what: String) = assertTrue("$what: no recorder", waitFor(1_000) { recorders() == 1 })

    private fun resources(label: String) = JSONObject().apply {
        val memory = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
        val battery = target.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))!!
        put("label", label).put("at", SystemClock.elapsedRealtime() - began)
        put("pssKiB", memory.totalPss).put("javaHeapKiB", memory.getMemoryStat("summary.java-heap").toInt())
        put("nativeHeapKiB", memory.getMemoryStat("summary.native-heap").toInt())
        // In use according to the allocator: what stays in nativeHeapKiB beyond this is cached, not leaked.
        put("nativeInUseKiB", Debug.getNativeHeapAllocatedSize() / 1024)
        put("privateOtherKiB", memory.getMemoryStat("summary.private-other").toInt()).put("codeKiB", memory.getMemoryStat("summary.code").toInt())
        put("swapKiB", memory.getMemoryStat("summary.total-swap").toInt())
        put("threads", File("/proc/self/task").list().orEmpty().size)
            .put("threadNames", threadNames().groupingBy { it.replace(Regex("[0-9A-F:_]+$"), "") }.eachCount().toSortedMap().toString()).put("fds", File("/proc/self/fd").list().orEmpty().size)
        put("recorders", recorders()).put("thermal", power.currentThermalStatus)
        put("batteryTenthsC", battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1)).put("batteryLevel", battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1))
        put("cpuMs", Process.getElapsedCpuTime())
    }.also { Log.i(TAG, "RES $it") }

    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
        .use { it.readBytes().decodeToString() }

    private fun waitFor(ms: Long, met: () -> Boolean): Boolean {
        val until = SystemClock.elapsedRealtime() + ms
        while (!met()) { if (SystemClock.elapsedRealtime() > until) return false; SystemClock.sleep(5) }
        return true
    }

    private fun write(name: String, result: JSONObject) = File(target.filesDir, "live-session-$name.json").writeText(result
        .put("device", Build.MODEL).put("sdk", Build.VERSION.SDK_INT).put("package", target.packageName).toString(1))

    // One session, wired as the Live screen wires it: callbacks and stop on the main thread

    private inner class Talk(val onTurn: (Talk, String) -> Unit = { _, _ -> }) {
        val heard = CopyOnWriteArrayList<String>()
        val errors = CopyOnWriteArrayList<String>()
        val endings = CopyOnWriteArrayList<String>()
        @Volatile var interruptions = 0
        @Volatile var late = 0
        @Volatile private var stopped = false
        private val next = ConcurrentLinkedQueue<ShortArray>()
        private fun told(act: () -> Unit) { if (stopped) late++; act() }
        val voice = LiveVoice(target, false, { text -> told { heard += text; onTurn(this, text) } }, { told { interruptions++ } },
            { told { errors += it } }, onEnded = { told { endings += it } }, callbacks = { main.post(it) })
        init { voice.tap = { pcm -> (next.poll() ?: SILENCE).copyInto(pcm) } }
        /** Queued frames are heard at the microphone's own pace. */
        fun say(speech: ShortArray) { for (from in 0..speech.size - FRAME step FRAME) next += speech.copyOfRange(from, from + FRAME) }
        fun start() = apply { voice.start() }
        fun listening() = apply { assertTrue("never listened: ${voice.state.value} $errors $endings", waitFor(60_000) { voice.state.value == LiveState.Listening }) }
        /** Milliseconds [LiveVoice.stop] held the main thread. */
        fun stop(): Double { var took = 0L; instrumentation.runOnMainSync { val t = System.nanoTime(); voice.stop(); stopped = true; took = System.nanoTime() - t }; return took / 1e6 }
    }

    /** The question as the voice itself says it, at the microphone's rate. */
    private fun fixtures(vararg texts: String): List<ShortArray> {
        val talk = Talk()
        talk.voice.load()
        val made = texts.map { text ->
            val (samples, rate) = talk.voice.synthesize(text)!!
            ShortArray((samples.size.toLong() * LiveVoice.RATE / rate).toInt()) { (samples[(it.toLong() * rate / LiveVoice.RATE).toInt()].coerceIn(-1f, 1f) * 32767).toInt().toShort() }
        }
        talk.stop()
        assertTrue(talk.voice.awaitReleased(60_000))
        return made
    }

    /** Writes the answer to [text] and hands it to the voice piece by piece, as the Live screen does. */
    private fun answer(engine: NativeEngine, talk: Talk, text: String, history: List<Message> = emptyList(), onDelta: () -> Unit = {}): Pair<Thread, StringBuilder> {
        val written = StringBuilder()
        engine.arm()
        return thread(name = "test-answer") {
            var spokenTo = 0
            runBlocking {
                engine.generate(GenerationRequest(text, Mode.Adaptive, history + Message(user = true, text = text),
                    Preferences(context = 2048, outputTokens = 120, threads = 4, temperature = 0f), thinking = false, style = liveStyle(false))).collect { event ->
                    if (event !is GenerationEvent.Delta) return@collect
                    written.append(event.text)
                    onDelta()
                    while (true) { val (piece, end) = nextUtterance(written.toString(), spokenTo, final = false) ?: break; talk.voice.speak(piece); spokenTo = end }
                }
            }
            nextUtterance(written.toString(), spokenTo, final = true)?.let { talk.voice.speak(it.first) }
            talk.voice.finishAnswer()
        } to written
    }

    /** D1. `-e cycles N` (default 120), spread evenly over ways to leave a session. */
    @Test fun lifecycleStress() {
        val cycles = args.getString("cycles")?.toInt() ?: 120
        val model = installedModel()
        assumeTrue("a chat model in files/models", model != null)
        val random = Random(1)
        val rows = JSONArray(); val samples = JSONArray(); val failures = CopyOnWriteArrayList<String>()
        ActivityScenario.launch(MainActivity::class.java).use {
            samples.put(resources("before live"))
            val speech = fixtures("What is the tallest mountain in the world?").single()
            val engine = NativeEngine(target)
            try {
                assertTrue(runBlocking { engine.load(model!!, true, 2048) })
                samples.put(resources("chat model loaded, live closed"))
                repeat(cycles) { cycle ->
                    val phase = PHASES[cycle % PHASES.size]
                    val row = JSONObject().put("cycle", cycle).put("phase", phase)
                    var answering: Thread? = null
                    var deltas = 0
                    val talk = Talk { talk, text -> if (phase != "during recognition") answering = answer(engine, talk, text) { deltas++ }.first }
                    val sessions = mutableListOf(talk)
                    try {
                        talk.start()
                        when (phase) {
                            "open and close" -> { talk.listening(); SystemClock.sleep(200) }
                            "closed at once" -> Unit
                            "while loading" -> { SystemClock.sleep(random.nextLong(50, 1_200)); row.put("state", talk.voice.state.value) }
                            "during recognition" -> { talk.listening(); talk.say(speech); check(waitFor(5_000) { talk.voice.partialText.isNotBlank() }) { "nothing recognized" }; SystemClock.sleep(random.nextLong(0, 600)) }
                            "during generation" -> { talk.listening(); talk.say(speech); check(waitFor(20_000) { deltas > 0 }) { "no answer" } }
                            "during synthesis" -> { talk.listening(); talk.voice.beginAnswer(); talk.voice.speak(LONG); SystemClock.sleep(random.nextLong(20, 700)); row.put("state", talk.voice.state.value) }
                            "during playback" -> { talk.listening(); talk.voice.beginAnswer(); talk.voice.speak(LONG); check(waitFor(20_000) { talk.voice.state.value == LiveState.Speaking }) { "never spoke" }; SystemClock.sleep(random.nextLong(0, 500)) }
                            "reopened at once" -> {
                                if (cycle / PHASES.size % 2 == 0) { talk.listening(); talk.voice.beginAnswer(); talk.voice.speak(LONG) } else SystemClock.sleep(300)
                                talk.stop()
                                // Opened and closed again while the first one may still be letting go of its models.
                                sessions += Talk().start().also { if (random.nextBoolean()) SystemClock.sleep(random.nextLong(0, 1_500)); it.stop() }
                                sessions += Talk().start()
                                sessions.last().listening()
                                // The next session's models load only once the last ones are gone.
                                check(sessions.dropLast(1).all { it.voice.awaitReleased(0) }) { "listening before the previous session was released" }
                            }
                            "interrupted" -> {
                                talk.listening()
                                repeat(3) {
                                    talk.voice.beginAnswer(); talk.voice.speak(LONG)
                                    SystemClock.sleep(random.nextLong(100, 900))
                                    instrumentation.runOnMainSync { talk.voice.interrupt() }
                                }
                            }
                            "talked over" -> { talk.listening(); talk.voice.beginAnswer(); talk.voice.speak(LONG); check(waitFor(20_000) { talk.voice.state.value == LiveState.Speaking }) { "never spoke" }
                                talk.say(speech); check(waitFor(5_000) { talk.interruptions > 0 }) { "speech did not interrupt" } }
                        }
                        var held = 0.0
                        val stoppedAt = SystemClock.elapsedRealtime()
                        sessions.forEach { held = maxOf(held, it.stop()) }
                        engine.cancel()
                        check(waitFor(1_000) { recorders() == 0 }) { "a recorder is still active 1 s after stop" }
                        row.put("recorderOffMs", SystemClock.elapsedRealtime() - stoppedAt).put("stopHeldMainMs", held)
                        check(sessions.all { it.voice.awaitReleased(90_000) }) { "not released in 90 s; threads ${liveThreads()}" }
                        row.put("releasedMs", SystemClock.elapsedRealtime() - stoppedAt)
                        answering?.join(30_000)
                        SystemClock.sleep(20) // a callback posted before the stop would run now
                        check(sessions.sumOf { it.late } == 0) { "callbacks after stop" }
                        check(sessions.all { it.errors.isEmpty() && it.endings.isEmpty() }) { "errors ${sessions.map { it.errors + it.endings }}" }
                        check(waitFor(1_000) { liveThreads().isEmpty() }) { "threads left: ${liveThreads()}" }
                        row.put("ok", true)
                    } catch (e: Throwable) {
                        Log.e(TAG, "cycle $cycle ($phase) failed", e)
                        failures += "$cycle $phase: ${e.message}"
                        row.put("ok", false).put("error", e.message)
                        sessions.forEach { it.stop() }; engine.cancel()
                        sessions.forEach { it.voice.awaitReleased(90_000) }
                    }
                    rows.put(row)
                    Log.i(TAG, "CYCLE $row")
                    if (cycle % PHASES.size == PHASES.size - 1) samples.put(resources("after ${cycle + 1} cycles"))
                }
                samples.put(resources("live closed"))
                SystemClock.sleep(10_000)
                samples.put(resources("10 s later"))
            } finally {
                runBlocking { engine.shutdown() }
                write("lifecycle", JSONObject().put("cycles", rows).put("resources", samples).put("failures", JSONArray(failures)))
            }
        }
        assertEquals(emptyList<String>(), failures.toList())
    }

    /** D2: Android keeps a silenced recorder running, as during another app's call. Turns the phone's microphone off for a moment. */
    @Test fun silencedMicrophoneEndsTheSession() {
        ActivityScenario.launch(MainActivity::class.java).use {
            val talk = Talk().start().listening()
            recording("before")
            fun silenced() = audio.activeRecordingConfigurations.any { it.isClientSilenced }
            try {
                val lostAt = SystemClock.elapsedRealtime()
                shell("cmd sensor_privacy enable 0 microphone")
                // A phone that refuses this to the shell never silences the recorder: then nothing is proven.
                assumeTrue("the phone does not let the shell turn the microphone off", waitFor(2_000) { silenced() || talk.endings.isNotEmpty() })
                endsAndStaysOff("microphone silenced", talk, lostAt, LiveVoice.MIC_SILENCED) { shell("cmd sensor_privacy disable 0 microphone") }
            } finally {
                shell("cmd sensor_privacy disable 0 microphone")
                talk.stop(); talk.voice.awaitReleased(60_000)
            }
        }
    }

    /** D2: the app-op is what "ask every time" and Android's own restrictions change; the permission itself stays granted. */
    @Test fun withdrawnAccessStopsTheMicrophone() {
        ActivityScenario.launch(MainActivity::class.java).use {
            val talk = Talk().start().listening()
            try {
                val lostAt = SystemClock.elapsedRealtime()
                shell("cmd appops set ${target.packageName} RECORD_AUDIO ignore")
                // Some phones (OnePlus) refuse this to the shell: then nothing was withdrawn and nothing is proven.
                assumeTrue("the phone does not let the shell change app-ops", "ignore" in shell("cmd appops get ${target.packageName} RECORD_AUDIO"))
                endsAndStaysOff("microphone access withdrawn", talk, lostAt, LiveVoice.NO_MICROPHONE) { }
                val refused = Talk().start()
                assertTrue(waitFor(60_000) { refused.endings.isNotEmpty() })
                assertEquals(listOf(LiveVoice.NO_MICROPHONE), refused.endings.toList())
                assertEquals(0, recorders())
                refused.stop(); assertTrue(refused.voice.awaitReleased(60_000))
            } finally {
                shell("cmd appops set ${target.packageName} RECORD_AUDIO allow")
                talk.stop(); talk.voice.awaitReleased(60_000)
            }
        }
    }

    /**
     * D2: whatever takes the audio away ends the session, and only a new session listens again. A refusal from the start
     * needs a phone call in progress (Android grants a process under test the audio even in the background): host tests cover it.
     */
    @Test fun losingAudioStopsTheMicrophone() {
        val rows = JSONArray()
        ActivityScenario.launch(MainActivity::class.java).use {
            for (gain in listOf(AudioManager.AUDIOFOCUS_GAIN, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE))
                for (state in listOf("listening", "speaking")) {
                    val talk = Talk().start().listening()
                    if (state == "speaking") { talk.voice.beginAnswer(); talk.voice.speak(LONG); assertTrue(waitFor(20_000) { talk.voice.state.value == LiveState.Speaking }) }
                    recording("before, $state")
                    val other = AudioFocusRequest.Builder(gain).setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
                        .setOnAudioFocusChangeListener { }.build()
                    val lostAt = SystemClock.elapsedRealtime()
                    assertEquals(AudioManager.AUDIOFOCUS_REQUEST_GRANTED, audio.requestAudioFocus(other))
                    rows.put(endsAndStaysOff("focus gain $gain while $state", talk, lostAt, LiveVoice.AUDIO_TAKEN) { audio.abandonAudioFocusRequest(other) })
                }
            // And a new session works again.
            Talk().start().listening().run { recording("new session"); stop(); assertTrue(voice.awaitReleased(60_000)) }
        }
        write("privacy", JSONObject().put("cases", rows))
    }

    private fun endsAndStaysOff(case: String, talk: Talk, lostAt: Long, reason: String, giveBack: () -> Unit): JSONObject {
        assertTrue("$case: still recording", waitFor(1_000) { recorders() == 0 })
        val offMs = SystemClock.elapsedRealtime() - lostAt
        assertTrue("$case: not told", waitFor(1_000) { talk.endings.isNotEmpty() })
        assertEquals(case, listOf(reason), talk.endings.toList())
        assertEquals(case, LiveState.Ended, talk.voice.state.value)
        assertTrue("$case: not released", talk.voice.awaitReleased(60_000))
        val releasedMs = SystemClock.elapsedRealtime() - lostAt
        giveBack() // the audio is free again: Live must not take that as leave to listen
        var most = 0
        waitFor(3_000) { most = maxOf(most, recorders()); false }
        assertEquals("$case: the microphone came back by itself", 0, most)
        assertEquals("$case: live threads", emptyList<String>(), liveThreads())
        talk.stop()
        return JSONObject().put("case", case).put("recorderOffMs", offMs).put("releasedMs", releasedMs).put("recordersInNext3s", most).also { Log.i(TAG, "PRIVACY $it") }
    }

    /**
     * D5. One session for `-e minutes N` (default 30): questions, answers from the chat model spoken aloud, every third
     * answer talked over, every fifth turn followed by ten idle seconds.
     */
    @Test fun sustainedConversation() {
        val minutes = args.getString("minutes")?.toDouble() ?: 30.0
        val model = installedModel()
        assumeTrue("a chat model in files/models", model != null)
        val texts = listOf("What is the tallest mountain in the world?", "How long does it take to climb it?", "Who were the first people to reach the top?",
            "What is the weather usually like up there?", "Can you recommend an easier mountain for a beginner?", "What should I pack for a day of walking?")
        val turns = JSONArray(); val samples = JSONArray()
        val problems = CopyOnWriteArrayList<String>()
        ActivityScenario.launch(MainActivity::class.java).use {
            samples.put(resources("before live"))
            val questions = fixtures(*texts.toTypedArray())
            val engine = NativeEngine(target)
            val talk = Talk()
            var endedEarly = true
            try {
                assertTrue(runBlocking { engine.load(model!!, true, 2048) })
                talk.start().listening()
                samples.put(resources("listening"))
                val until = SystemClock.elapsedRealtime() + (minutes * 60_000).toLong()
                val history = ArrayDeque<Message>()
                var turn = 0
                var sampledAt = SystemClock.elapsedRealtime()
                while (SystemClock.elapsedRealtime() < until && talk.endings.isEmpty()) {
                    val index = turn % texts.size
                    val row = JSONObject().put("turn", turn).put("at", SystemClock.elapsedRealtime() - began)
                    val turnsBefore = talk.heard.size; val errorsBefore = talk.errors.size
                    talk.say(questions[index])
                    if (!waitFor(20_000) { talk.heard.size > turnsBefore }) { problems += "turn $turn: not heard"; row.put("error", "not heard"); turns.put(row); turn++; continue }
                    val text = talk.heard.last()
                    val heardAt = SystemClock.elapsedRealtime()
                    var firstAt = 0L
                    val (writing, written) = answer(engine, talk, text, history.toList()) { if (firstAt == 0L) firstAt = SystemClock.elapsedRealtime() }
                    val spoke = waitFor(30_000) { talk.voice.state.value == LiveState.Speaking }
                    if (!spoke) problems += "turn $turn: no speech"
                    row.put("firstTokenMs", firstAt - heardAt).put("asrMs", talk.voice.metrics.value.asrMs).put("firstAudioMs", talk.voice.metrics.value.firstAudioMs)
                    if (turn % 3 == 2 && spoke) {
                        SystemClock.sleep(700)
                        val before = talk.interruptions; val heardBefore = talk.heard.size
                        talk.say(questions[(index + 1) % texts.size])
                        if (waitFor(5_000) { talk.interruptions > before }) { engine.cancel(); row.put("talkedOver", true).put("bargeInMs", talk.voice.metrics.value.bargeInMs) }
                        else problems += "turn $turn: speech did not interrupt"
                        waitFor(20_000) { talk.heard.size > heardBefore }
                        writing.join(20_000)
                        talk.voice.interrupt() // that question is not answered: the next turn starts afresh
                    }
                    writing.join(60_000)
                    if (!waitFor(90_000) { talk.voice.state.value == LiveState.Listening || talk.voice.state.value == LiveState.Hearing }) problems += "turn $turn: stuck ${talk.voice.state.value}"
                    history += Message(user = true, text = text); history += Message(user = false, text = written.toString())
                    while (history.size > 6) history.removeFirst()
                    if (talk.errors.size > errorsBefore) { problems += "turn $turn: ${talk.errors.drop(errorsBefore)}"; row.put("errors", JSONArray(talk.errors.drop(errorsBefore))) }
                    row.put("heard", text).put("answerChars", written.length).put("underruns", talk.voice.underruns()).put("recorders", recorders())
                    turns.put(row)
                    Log.i(TAG, "TURN $row")
                    if (SystemClock.elapsedRealtime() - sampledAt > 30_000) { samples.put(resources("turn $turn")); sampledAt = SystemClock.elapsedRealtime() }
                    if (turn % 5 == 4) SystemClock.sleep(10_000)
                    turn++
                }
                endedEarly = talk.endings.isNotEmpty()
                samples.put(resources("end, listening"))
            } finally {
                talk.stop(); engine.cancel()
                val released = talk.voice.awaitReleased(90_000)
                samples.put(resources("live closed"))
                SystemClock.sleep(10_000)
                samples.put(resources("10 s later"))
                runBlocking { engine.shutdown() }
                SystemClock.sleep(2_000)
                samples.put(resources("chat model unloaded"))
                write("sustained", JSONObject().put("minutes", minutes).put("model", model!!.name).put("turns", turns).put("resources", samples).put("released", released)
                    .put("endedEarly", endedEarly).put("endings", JSONArray(talk.endings)).put("late", talk.late).put("threadsLeft", JSONArray(liveThreads())).put("problems", JSONArray(problems)))
            }
            assertEquals("ended early: ${talk.endings}", false, endedEarly)
            assertEquals(0, talk.late)
            assertEquals(0, recorders())
            assertEquals(emptyList<String>(), liveThreads())
            assertEquals(emptyList<String>(), problems.toList())
        }
    }

    // The Live screen itself, operated through accessibility as a person would

    /** Read afresh: while Live animates, the test's own copy of the screen can stay behind for good. */
    private fun window(): AccessibilityNodeInfo? {
        if (Build.VERSION.SDK_INT >= 34) instrumentation.uiAutomation.clearCache()
        return instrumentation.uiAutomation.rootInActiveWindow
    }

    private fun node(label: String): AccessibilityNodeInfo? {
        fun find(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if (node == null) return null
            if (node.contentDescription?.toString() == label || node.text?.toString() == label) return node
            for (i in 0 until node.childCount) find(node.getChild(i))?.let { return it }
            return null
        }
        return find(window()?.takeIf { it.packageName == target.packageName })
    }

    private fun tap(label: String) {
        assertTrue("\"$label\" is not on screen", waitFor(20_000) { node(label) != null })
        var at = node(label)
        while (at != null && !at.isClickable) at = at.parent
        assertTrue("\"$label\" cannot be tapped", at?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true)
    }

    /** What this app shows; of another app only the name. */
    private fun onScreen(): String {
        val root = window() ?: return "no window"
        if (root.packageName != target.packageName) return "${root.packageName} in front"
        fun texts(node: AccessibilityNodeInfo?): List<String> = if (node == null) emptyList()
            else listOfNotNull(node.contentDescription?.toString() ?: node.text?.toString()) + (0 until node.childCount).flatMap { texts(node.getChild(it)) }
        return texts(root).toString()
    }

    private fun shows(label: String, ms: Long = 60_000) { if (!waitFor(ms) { node(label) != null }) throw AssertionError("never showed \"$label\"; on screen: ${onScreen()}") }
    private fun front() { shell("am start -n ${target.packageName}/com.allniteco.nitelm.MainActivity") }

    private fun off(what: String): Long {
        val from = SystemClock.elapsedRealtime()
        val off = waitFor(5_000) { recorders() == 0 }
        if (!off) Log.e(TAG, "SCREEN $what: STILL RECORDING; ${liveThreads()}")
        assertTrue("$what: the microphone is still open 5 s later", off)
        return SystemClock.elapsedRealtime() - from
    }

    /** `-e cycles N` (default 30) over the ways out of the Live screen, or only `-e way <index>` of them. */
    @Test fun screenLifecycle() {
        val cycles = args.getString("cycles")?.toInt() ?: 30
        val rows = JSONArray(); val samples = JSONArray()
        shell("logcat -c")
        front()
        shows("Start NiteLM Live")
        samples.put(resources("before live"))
        try {
            repeat(cycles) { cycle ->
                val way = WAYS[args.getString("way")?.toInt() ?: (cycle % WAYS.size)]
                val row = JSONObject().put("cycle", cycle).put("way", way)
                tap("Start NiteLM Live")
                if (way != "ended while loading") { shows("Listening"); recording(way); assertEquals("the chat behind Live can be reached", null, node("New conversation")) }
                when (way) {
                    "ended" -> { tap("End"); row.put("recorderOffMs", off(way)) }
                    "ended while loading" -> { SystemClock.sleep(300L * (cycle / WAYS.size)); tap("End"); row.put("recorderOffMs", off(way)) }
                    "back" -> { instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK); row.put("recorderOffMs", off(way)) }
                    "home" -> {
                        instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                        row.put("recorderOffMs", off(way))
                        assertTrue("released in the background", waitFor(60_000) { liveThreads().isEmpty() })
                        front()
                        shows("Start NiteLM Live") // Live is closed, not resumed
                        assertTrue("the microphone came back by itself", !waitFor(3_000) { recorders() > 0 })
                    }
                    "other app takes the audio" -> {
                        val other = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setOnAudioFocusChangeListener { }.build()
                        audio.requestAudioFocus(other)
                        row.put("recorderOffMs", off(way))
                        shows(LiveVoice.AUDIO_TAKEN, 5_000)
                        audio.abandonAudioFocusRequest(other)
                        assertTrue("the microphone came back by itself", !waitFor(3_000) { recorders() > 0 })
                        tap("Resume")
                        shows("Listening"); recording("resumed")
                        tap("End"); off(way)
                    }
                    "paused and resumed" -> { tap("Pause"); shows("Paused"); tap("Resume"); shows("Listening"); tap("End"); row.put("recorderOffMs", off(way)) }
                }
                assertTrue("$way: threads left ${liveThreads()}", waitFor(60_000) { liveThreads().isEmpty() })
                shows("Start NiteLM Live")
                rows.put(row.put("ok", true)); Log.i(TAG, "SCREEN $row")
                if (cycle % WAYS.size == WAYS.size - 1) samples.put(resources("after ${cycle + 1} cycles"))
            }
            SystemClock.sleep(5_000)
            samples.put(resources("5 s later"))
        } finally { write("screen", JSONObject().put("cycles", rows).put("resources", samples)) }
    }

    private companion object {
        const val TAG = "NiteLiveSession"
        const val FRAME = 512
        val SILENCE = ShortArray(FRAME)
        const val LONG = "Mount Everest, on the border of Nepal and China, is the tallest mountain on Earth, rising high above the clouds."
        val PHASES = listOf("open and close", "closed at once", "while loading", "during recognition", "during generation", "during synthesis",
            "during playback", "reopened at once", "interrupted", "talked over")
        val WAYS = listOf("ended", "ended while loading", "back", "home", "other app takes the audio", "paused and resumed")
    }
}
