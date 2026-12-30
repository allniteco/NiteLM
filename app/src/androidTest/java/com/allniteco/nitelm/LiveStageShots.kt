package com.allniteco.nitelm

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.allniteco.nitelm.core.Preferences
import com.allniteco.nitelm.core.ThemeChoice
import com.allniteco.nitelm.ui.BotActivity
import com.allniteco.nitelm.ui.LiveMood
import com.allniteco.nitelm.ui.PeekBot
import com.allniteco.nitelm.ui.LiveMotion
import com.allniteco.nitelm.ui.LiveStage
import com.allniteco.nitelm.ui.NiteTheme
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
        val arrival = mutableStateOf(1f)
        val motion = LiveMotion()
        show { LiveStage(Modifier.fillMaxSize(), tint.value, motion, { arrival.value }, Modifier.fillMaxWidth().aspectRatio(1f), simple.value) }
        fun shoot(m: LiveMood, level: Float, hz: Float, name: String) {
            instrumentation.runOnMainSync { repeat(90) { motion.step(1 / 60f, level, m, hz) } }
            settle()
            save(name)
        }
        // The light running round the edge as Live opens.
        for (at in listOf(.2f, .45f, .7f, 1f)) {
            instrumentation.runOnMainSync { arrival.value = at }
            shoot(LiveMood.Waiting, 0f, 0f, "arrival-${(at * 100).toInt()}")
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

    /** Every face the home bot makes, each brought about the way a person would. */
    @Test fun facesInLight() = faces(ThemeChoice.Light)
    @Test fun facesInDark() = faces(ThemeChoice.Dark)

    private fun faces(theme: ThemeChoice) {
        val doing = mutableStateOf(BotActivity.Idle)
        val name = theme.name.lowercase()
        show { NiteTheme(Preferences(theme = theme)) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), Alignment.Center) { PeekBot(Modifier.size(320.dp), doing.value, reducedMotion = false) }
        } }
        // Only the eyes may move: whatever it does, the body keeps its place and its size.
        val outlines = linkedMapOf<String, android.graphics.Rect>()
        fun save(name: String) { outlines[name] = outline(this.save(name)) }
        fun during(activity: BotActivity, wait: Long, face: String) {
            instrumentation.runOnMainSync { doing.value = activity }
            Thread.sleep(wait)
            save("face-$name-$face")
        }
        Thread.sleep(1500)
        during(BotActivity.Idle, 100, "rest")
        during(BotActivity.Typing, 900, "typing")
        during(BotActivity.Processing, 900, "thinking")
        during(BotActivity.Generating, 900, "talking")
        during(BotActivity.LoadingModel, 900, "loading")
        during(BotActivity.Idle, 900, "loaded")
        Thread.sleep(2500)
        press(1); Thread.sleep(700); save("face-$name-tap")
        Thread.sleep(2200)
        press(1); Thread.sleep(700); save("face-$name-next-tap")
        repeat(9) { Thread.sleep(2200); press(1); Thread.sleep(700); save("face-$name-meme-$it") }
        Thread.sleep(2200)
        press(2); Thread.sleep(700); save("face-$name-two-taps")
        Thread.sleep(2600)
        press(4); Thread.sleep(450); save("face-$name-many-taps")
        Thread.sleep(2200)
        val down = SystemClock.uptimeMillis()
        touch(down, MotionEvent.ACTION_DOWN); Thread.sleep(1500); save("face-$name-held"); touch(down, MotionEvent.ACTION_UP)
        Thread.sleep(29_500)
        save("face-$name-left-alone")
        android.util.Log.i("NiteLiveSession", "OUTLINES $outlines")
        org.junit.Assert.assertEquals("the body moved or changed size: $outlines", 1, outlines.values.toSet().size)
    }

    /** The box around everything unlike the background in the middle of the screen, away from the system bars. */
    private fun outline(shot: Bitmap): android.graphics.Rect {
        val w = shot.width; val h = shot.height
        val px = IntArray(w * h).also { shot.copy(Bitmap.Config.ARGB_8888, false).getPixels(it, 0, w, 0, 0, w, h) }
        val back = px[h / 4 * w + 4] and 255
        val box = android.graphics.Rect(w, h, 0, 0)
        for (y in h / 5 until h * 4 / 5) for (x in 0 until w) if (kotlin.math.abs((px[y * w + x] and 255) - back) > 127) {
            box.left = minOf(box.left, x); box.top = minOf(box.top, y); box.right = maxOf(box.right, x); box.bottom = maxOf(box.bottom, y)
        }
        return box
    }

    private fun touch(down: Long, action: Int) = instrumentation.targetContext.resources.displayMetrics.let {
        instrumentation.sendPointerSync(MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, it.widthPixels / 2f, it.heightPixels / 2f, 0))
    }
    private fun press(times: Int) = repeat(times) { SystemClock.uptimeMillis().let { at -> touch(at, MotionEvent.ACTION_DOWN); touch(at, MotionEvent.ACTION_UP) }; Thread.sleep(60) }

    private fun save(name: String): Bitmap {
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
        File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bitmap
    }
}
