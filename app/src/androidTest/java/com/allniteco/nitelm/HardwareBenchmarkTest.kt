package com.allniteco.nitelm

import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.Window
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.allniteco.nitelm.core.*
import com.allniteco.nitelm.distribution.HuggingFaceTransfer
import com.allniteco.nitelm.distribution.ModelCatalog
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HardwareBenchmarkTest {
    @Test fun backgroundCancellationAndMemoryRecovery() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("hardwareLifecycle") == "true")
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        check(target.packageName in setOf("com.allniteco.nitelm.phase04", "com.allniteco.nitelm.phase07"))
        val artifact = ModelCatalog.reference
        val fixture = File(target.filesDir, "phase04-fixture.gguf")
        val model = File(target.filesDir, "models/${artifact.sha256}.gguf")
        model.parentFile!!.mkdirs()
        check(!model.exists())
        Files.move(fixture.toPath(), model.toPath(), StandardCopyOption.ATOMIC_MOVE)
        val sampleThread = HandlerThread("phase04-frames").apply { start() }
        val frameTimes = ConcurrentLinkedQueue<Long>()
        val listener = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
            metrics.getMetric(FrameMetrics.TOTAL_DURATION).takeIf { it >= 0 }?.let { frameTimes.add(it) }
        }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var vm: NiteViewModel
                scenario.onActivity { activity ->
                    vm = ViewModelProvider(activity)[NiteViewModel::class.java]
                    activity.window.addOnFrameMetricsAvailableListener(listener, Handler(sampleThread.looper))
                }
                try {
                    val installed = withTimeout(15_000) { vm.state.first { it.ready && it.models.isNotEmpty() } }.models.single()
                    scenario.onActivity { vm.activate(installed) }
                    withTimeout(20_000) { vm.state.first { it.model != null && !it.modelBusy } }
                    frameTimes.clear()
                    scenario.onActivity {
                        assertTrue(vm.send("Write thirty detailed sentences about building a small garden. Number every sentence."))
                    }
                    withTimeout(20_000) { vm.streamingPreview.first { it.length >= 60 } }
                    assertTrue(vm.state.value.generating)
                    val start = SystemClock.elapsedRealtime()
                    scenario.moveToState(Lifecycle.State.CREATED)
                    val stopped = withTimeout(5_000) { vm.state.first { !it.generating } }
                    val cancelMs = SystemClock.elapsedRealtime() - start
                    assertEquals(RuntimeState.Cancelled, stopped.runtime)
                    assertTrue(stopped.active?.messages?.lastOrNull()?.user == false)
                    val streamingFrames = frameTimes.toList()
                    scenario.moveToState(Lifecycle.State.RESUMED)
                    scenario.onActivity { it.application.onLowMemory() }
                    withTimeout(5_000) {
                        vm.state.first { it.model == null && !it.modelBusy && it.runtime == RuntimeState.ResourceLimited }
                    }
                    scenario.onActivity { vm.activate(installed) }
                    withTimeout(20_000) { vm.state.first { it.model != null && !it.modelBusy } }
                    File(target.filesDir, "phase04-lifecycle.json").writeText(JSONObject()
                        .put("backgroundCancelMs", cancelMs).put("streamingFrameNanos", JSONArray(streamingFrames))
                        .put("lowMemoryRecovery", true).toString(2))
                } finally {
                    scenario.onActivity { it.window.removeOnFrameMetricsAvailableListener(listener) }
                }
            }
        } finally {
            sampleThread.quitSafely()
            Files.move(model.toPath(), fixture.toPath(), StandardCopyOption.ATOMIC_MOVE)
        }
        Unit
    }

    @Test fun matchedInference() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        val tier = args.getString("hardwareModel")
        assumeTrue(tier != null)
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        check(target.packageName in setOf("com.allniteco.nitelm.phase04", "com.allniteco.nitelm.phase04emu",
            "com.allniteco.nitelm.phase04download", "com.allniteco.nitelm.phase05",
            "com.allniteco.nitelm.phase07", "com.allniteco.nitelm.phase07emu",
            "com.allniteco.nitelm.phase08", "com.allniteco.nitelm.phase081")) { "Use an isolated benchmark package" }
        if (args.getString("hardwareOffline") == "true")
            assertNull(target.getSystemService(ConnectivityManager::class.java).activeNetwork)
        val artifact = ModelCatalog.artifacts.single { it.enabled && it.parameters == tier }
        val installed = File(target.filesDir, "models/${artifact.sha256}.gguf")
        val source = installed.takeIf { it.isFile } ?: File(target.filesDir, "phase04-fixture.gguf")
        val hashStart = SystemClock.elapsedRealtime()
        HuggingFaceTransfer.verify(source, artifact.bytes, artifact.sha256)
        val hashMs = SystemClock.elapsedRealtime() - hashStart
        val threadCount = args.getString("hardwareThreads")?.toInt() ?: 4
        val repetitions = args.getString("hardwareRepeats")?.toInt() ?: 3
        val engine = NativeEngine(target)
        val power = target.getSystemService(PowerManager::class.java)
        val battery = target.getSystemService(BatteryManager::class.java)
        fun batteryInfo(): JSONObject {
            val broadcast = target.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            return JSONObject().put("level", battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY))
                .put("batteryTemperatureTenthsC", broadcast?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1))
                .put("chargeMicroAh", battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER))
                .put("plugged", broadcast?.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1))
                .put("thermalStatus", if (Build.VERSION.SDK_INT >= 29) power.currentThermalStatus else -1)
        }
        val rows = JSONArray()
        val result = JSONObject().put("rows", rows).put("model", tier).put("threadsRequested", threadCount)
            .put("device", Build.MODEL).put("sdk", Build.VERSION.SDK_INT)
            .put("pageSize", android.system.Os.sysconf(android.system.OsConstants._SC_PAGESIZE))
            .put("sha256Ms", hashMs).put("start", batteryInfo())
        val started = SystemClock.elapsedRealtime()
        var peakSampledPss = Debug.getPss()
        try {
            assertTrue(engine.load(source, true, 2048))
            result.put("loadMs", SystemClock.elapsedRealtime() - started)
            val contextText = List(36) { "Record ${it + 1} reports a stable reading and one completed inspection." }.joinToString(" ")
            val fixtures = listOf(
                listOf(Message(user = true, text = "List exactly ten practical ways to reduce wasted energy at home.")),
                listOf(Message(user = true, text = contextText),
                    Message(user = false, text = "I have read the inspection records."),
                    Message(user = true, text = "Summarize the records in three sentences.")),
                listOf(Message(user = true, text = "Describe how a bicycle gear works in five concise sentences.")),
            )
            repeat(repetitions) {
                for (turns in fixtures) {
                    engine.arm()
                    val cpu = Process.getElapsedCpuTime()
                    val output = StringBuilder()
                    var metrics: InferenceMetrics? = null
                    var completed = false
                    val prefs = Preferences(context = 2048, outputTokens = 48, threads = threadCount, temperature = 0f)
                    engine.generate(GenerationRequest(turns.last().text, Mode.Adaptive, turns, prefs)).collect { event ->
                        when (event) {
                            is GenerationEvent.Delta -> output.append(event.text)
                            is GenerationEvent.Metrics -> metrics = event.value
                            GenerationEvent.Completed -> completed = true
                            else -> Unit
                        }
                    }
                    val cpuMs = Process.getElapsedCpuTime() - cpu
                    assertTrue(completed && output.isNotBlank())
                    val m = requireNotNull(metrics)
                    val digest = MessageDigest.getInstance("SHA-256").digest(output.toString().encodeToByteArray())
                        .joinToString("") { "%02x".format(it) }
                    val pss = Debug.getPss()
                    peakSampledPss = maxOf(peakSampledPss, pss)
                    rows.put(JSONObject().put("promptTokens", m.promptTokens).put("outputTokens", m.generatedTokens)
                        .put("promptMs", m.evaluationMs).put("firstMs", m.firstTokenMs).put("totalMs", m.totalMs)
                        .put("cpuMs", cpuMs).put("pssKiB", pss).put("outputSha256", digest)
                        .put("thermalStatus", if (Build.VERSION.SDK_INT >= 29) power.currentThermalStatus else -1))
                }
            }
        } finally {
            result.put("finish", batteryInfo()).put("peakSampledPssKiB", peakSampledPss)
                .put("rssHighWater", File("/proc/self/status").useLines { lines -> lines.firstOrNull { it.startsWith("VmHWM:") } })
            engine.shutdown()
            File(target.filesDir, "phase04-benchmark.json").writeText(result.toString(2))
        }
        Unit
    }
}
