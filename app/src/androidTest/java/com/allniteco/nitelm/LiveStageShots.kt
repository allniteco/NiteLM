package com.allniteco.nitelm

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import com.allniteco.nitelm.ui.LiveMood
import com.allniteco.nitelm.ui.LiveMotion
import com.allniteco.nitelm.ui.Smoke
import com.allniteco.nitelm.ui.Tint
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import java.io.File

/**
 * Review images of Live's stage. The voice level here is INJECTED (a fixed value per state), not heard: these show how
 * each state renders, not a measured conversation. Written to the app's external files dir under `stage/`.
 */
class LiveStageShots {
    private var scenario: ActivityScenario<ComponentActivity>? = null
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun show(content: @Composable () -> Unit) {
        scenario = ActivityScenario.launch(ComponentActivity::class.java).onActivity { it.setContent(content = content) }
        settle()
    }

    private fun settle() { instrumentation.waitForIdleSync(); Thread.sleep(1500); instrumentation.waitForIdleSync() }

    @org.junit.After fun close() { scenario?.close() }
    private val out = File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "stage").apply { mkdirs() }

    @Test fun everyStateAndColour() {
        val tint = mutableStateOf(Tint.Tide)
        val simple = mutableStateOf(false)
        val motion = LiveMotion()
        show { Smoke(Modifier.fillMaxSize(), tint.value, motion, simple = simple.value) }
        fun shoot(m: LiveMood, level: Float, hz: Float, name: String) {
            instrumentation.runOnMainSync { repeat(90) { motion.step(1 / 60f, level, m, hz) } }
            settle()
            save(name)
        }
        // Injected level and pitch (Hz, 0 = unvoiced) per state.
        shoot(LiveMood.Listening, .02f, 0f, "listening")
        shoot(LiveMood.Hearing, .6f, 180f, "hearing")
        shoot(LiveMood.Thinking, 0f, 0f, "thinking")
        shoot(LiveMood.Held, 0f, 0f, "held")
        // The same speech level at a low and a high pitch: the smoke should differ only by pitch.
        shoot(LiveMood.Speaking, .6f, 90f, "pitch-low")
        shoot(LiveMood.Speaking, .6f, 340f, "pitch-high")
        // Loud speech must not light the screen up: the average over a few seconds stays that of listening.
        fun brightness(m: LiveMood, level: Float, hz: Float) = (1..6).map {
            instrumentation.runOnMainSync { repeat(45) { motion.step(1 / 60f, level, m, hz) } }
            settle()
            val shot = Bitmap.createScaledBitmap(instrumentation.uiAutomation.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false), 54, 120, true)
            IntArray(54 * 120).also { shot.getPixels(it, 0, 54, 0, 0, 54, 120) }.map { (it shr 16 and 255) + (it shr 8 and 255) + (it and 255) }.average()
        }.average()
        val listening = brightness(LiveMood.Listening, .02f, 0f)
        val speaking = brightness(LiveMood.Speaking, .9f, 200f)
        android.util.Log.i("NiteLiveSession", "BRIGHTNESS listening $listening speaking $speaking")
        org.junit.Assert.assertTrue("listening $listening, speaking $speaking", speaking < listening * 1.3)
        for (t in Tint.entries) {
            instrumentation.runOnMainSync { tint.value = t }
            shoot(LiveMood.Speaking, .5f, 160f, "tint-${t.name.lowercase()}")
        }
        instrumentation.runOnMainSync { tint.value = Tint.Tide; simple.value = true }
        shoot(LiveMood.Speaking, .5f, 160f, "older-phones")
    }

    private fun save(name: String) {
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
        File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
