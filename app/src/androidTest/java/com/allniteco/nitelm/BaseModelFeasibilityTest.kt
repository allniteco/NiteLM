package com.allniteco.nitelm

import android.net.ConnectivityManager
import android.os.Debug
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import com.allniteco.nitelm.core.*
import com.allniteco.nitelm.distribution.HuggingFaceTransfer
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class BaseModelFeasibilityTest {
    @Test fun runOfflineMatchedFixtures() = runBlocking {
        val tier = InstrumentationRegistry.getArguments().getString("tier")
        assumeTrue(tier in setOf("0.8B", "2B", "Gemma"))
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        check(target.packageName == "com.allniteco.nitelm.phase085")
        assertNull(target.getSystemService(ConnectivityManager::class.java).activeNetwork)
        val (bytes, digest) = when (tier) {
            "0.8B" -> 532_517_120L to "bd258782e35f7f458f8aced1adc053e6e92e89bc735ba3be89d38a06121dc517"
            "2B" -> 1_280_835_840L to "aaf42c8b7c3cab2bf3d69c355048d4a0ee9973d48f16c731c0520ee914699223"
            "Gemma" -> 721_918_784L to "6364f1139062ff56ee03faf69c8feba6633f740305f8f8b0fe922b25de9438e3"
            else -> error("Unknown Phase 08.5 fixture model")
        }
        val source = File(target.filesDir, "phase085-$tier.gguf")
        HuggingFaceTransfer.verify(source, bytes, digest)
        val fixtures = JSONArray(File(target.filesDir, "phase085-input.json").readText())
        val rows = JSONArray()
        val engine = NativeEngine(target)
        try {
            val start = SystemClock.elapsedRealtime()
            assertTrue(engine.load(source, true, 2048))
            val loadMs = SystemClock.elapsedRealtime() - start
            for (i in 0 until fixtures.length()) {
                val item = fixtures.getJSONObject(i)
                val turns = item.getJSONArray("turns")
                val history = (0 until turns.length()).map { Message(user = it % 2 == 0, text = turns.getString(it)) }
                val output = StringBuilder()
                engine.arm()
                var metrics: InferenceMetrics? = null
                engine.generate(GenerationRequest(history.last().text, Mode.Adaptive, history,
                    Preferences(context = 2048, outputTokens = 96, threads = 4, temperature = 0f))).collect { event ->
                    when (event) {
                        is GenerationEvent.Delta -> output.append(event.text)
                        is GenerationEvent.Metrics -> metrics = event.value
                        else -> Unit
                    }
                }
                val measured = requireNotNull(metrics)
                rows.put(JSONObject().put("id", item.getString("id")).put("text", output.toString())
                    .put("firstMs", measured.firstTokenMs).put("totalMs", measured.totalMs)
                    .put("tokens", measured.generatedTokens).put("pssKiB", Debug.getPss()))
            }
            File(target.filesDir, "phase085-$tier.json").writeText(JSONObject()
                .put("loadMs", loadMs).put("rows", rows).toString())
        } finally {
            engine.shutdown()
        }
    }
}
