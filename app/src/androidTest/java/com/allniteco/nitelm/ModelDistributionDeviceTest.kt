package com.allniteco.nitelm

import android.net.ConnectivityManager
import android.os.Debug
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.allniteco.nitelm.core.*
import com.allniteco.nitelm.distribution.DownloadRejected
import com.allniteco.nitelm.distribution.ModelCatalog
import com.allniteco.nitelm.distribution.ModelDownloads
import java.io.RandomAccessFile
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ModelDistributionDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val target = InstrumentationRegistry.getInstrumentation().targetContext
    private val artifact = ModelCatalog.reference

    @Test fun startsRealDownloadWithConsent() {
        requireMode("download")
        compose.waitUntil(10_000) {
            compose.onAllNodesWithContentDescription("Open navigation").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Open navigation").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Model Store").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Model Store").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("model-store-list").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("model-store-list").performScrollToNode(hasText("Download", substring = false))
        compose.onNodeWithText("Download", substring = false).performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Download model", substring = false).fetchSemanticsNodes().isNotEmpty() }
        assertFalse(ModelDownloads.part(target, artifact).exists())
        compose.onNodeWithText("Download model", substring = false).performClick()
        compose.waitUntil(60_000) { ModelDownloads.part(target, artifact).length() > 0 }
    }

    @Test fun managesBackgroundWork() {
        val mode = InstrumentationRegistry.getArguments().getString("phase03")
        assumeTrue(mode in listOf("resume", "pause", "cancel"))
        checkIsolatedPackage()
        val downloads = ModelDownloads(target)
        val part = ModelDownloads.part(target, artifact)
        val previous = part.length()
        when (mode) {
            "resume" -> {
                downloads.start(artifact)
                compose.waitUntil(60_000) {
                    part.length() > previous || ModelRepository(target).installed().any { it.sha256 == artifact.sha256 }
                }
            }
            "pause" -> {
                downloads.pause(artifact)
                assertTrue(previous > 0)
                compose.waitUntil(25_000) { part.length() >= previous }
            }
            "cancel" -> {
                downloads.discard(artifact)
                compose.waitUntil(30_000) { !part.exists() }
            }
        }
    }

    @Test fun verifiesActivationAndInferenceWithoutNetwork() = runBlocking {
        requireMode("offline")
        assertNull(target.getSystemService(ConnectivityManager::class.java).activeNetwork)
        val repository = ModelRepository(target)
        val model = repository.installed().single { it.sha256 == artifact.sha256 }
        val path = repository.file(model)
        RandomAccessFile(path, "rw").use { file ->
            val offset = file.length() - 1
            file.seek(offset)
            val original = file.readUnsignedByte()
            try {
                file.seek(offset)
                file.writeByte(original xor 1)
                val result = runCatching { repository.verifiedFile(model) }
                assertTrue(result.exceptionOrNull() is DownloadRejected)
            } finally {
                file.seek(offset)
                file.writeByte(original)
                file.fd.sync()
            }
        }
        val engine = NativeEngine(target)
        try {
            val start = SystemClock.elapsedRealtime()
            assertTrue(engine.load(repository.verifiedFile(model), true, 2048))
            val loadMs = SystemClock.elapsedRealtime() - start
            val pss = Debug.getPss()
            val prompt = "Name three primary colors in one short sentence."
            val turns = listOf(Message(user = true, text = prompt))
            var metrics: InferenceMetrics? = null
            var completed = false
            val text = StringBuilder()
            engine.generate(GenerationRequest(prompt, Mode.Adaptive, turns,
                Preferences(context = 2048, outputTokens = 32, temperature = 0f, threads = 2))).collect { event ->
                when (event) {
                    is GenerationEvent.Delta -> text.append(event.text)
                    is GenerationEvent.Metrics -> metrics = event.value
                    GenerationEvent.Completed -> completed = true
                    else -> Unit
                }
            }
            assertTrue(completed && text.isNotBlank())
            val m = requireNotNull(metrics)
            Log.i("NiteLMPhase03", "verifiedLoadMs=$loadMs loadedPssKiB=$pss firstTokenMs=${m.firstTokenMs} totalMs=${m.totalMs} generatedTokens=${m.generatedTokens}")
        } finally {
            engine.shutdown()
        }
        Unit
    }

    private fun requireMode(mode: String) {
        assumeTrue(InstrumentationRegistry.getArguments().getString("phase03") == mode)
        checkIsolatedPackage()
    }

    private fun checkIsolatedPackage() {
        check(target.packageName in setOf("com.allniteco.nitelm.phase03", "com.allniteco.nitelm.phase04download")) {
            "Use a disposable distribution test sandbox"
        }
    }
}
