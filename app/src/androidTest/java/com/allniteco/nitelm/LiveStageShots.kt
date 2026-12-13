package com.allniteco.nitelm

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.test.core.app.ActivityScenario
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.allniteco.nitelm.core.Preferences
import com.allniteco.nitelm.core.ThemeChoice
import com.allniteco.nitelm.ui.CompanionGroup
import com.allniteco.nitelm.ui.CompanionView
import com.allniteco.nitelm.ui.LiveCompanion
import com.allniteco.nitelm.ui.LiveMood
import com.allniteco.nitelm.ui.LiveMotion
import com.allniteco.nitelm.ui.LiveSmoke
import com.allniteco.nitelm.ui.stageColor
import com.allniteco.nitelm.ui.NiteTheme
import com.allniteco.nitelm.ui.VoiceCompanion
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

    @Test fun everyStateInBothThemes() {
        val theme = mutableStateOf(ThemeChoice.Dark)
        val mood = mutableStateOf(LiveMood.Listening)
        val label = mutableStateOf("")
        val motion = LiveMotion()
        show {
            NiteTheme(Preferences(theme = theme.value)) {
                val dark = theme.value == ThemeChoice.Dark
                Box(Modifier.fillMaxSize().background(stageColor(VoiceCompanion.Echo, dark, MaterialTheme.colorScheme.background))) {
                    LiveSmoke(Modifier.fillMaxSize(), VoiceCompanion.Echo, motion, dark, simple = false)
                    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                        LiveCompanion(Modifier.size(160.dp), VoiceCompanion.Echo, motion)
                        Text(label.value, Modifier.padding(top = 20.dp),
                            style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
                    }
                }
            }
        }
        // Injected level and pitch (Hz, 0 = unvoiced) per state: the emulator has no live speech.
        val levels = mapOf(LiveMood.Listening to (.05f to 0f), LiveMood.Hearing to (.6f to 180f), LiveMood.Thinking to (0f to 0f),
            LiveMood.Speaking to (.7f to 150f), LiveMood.Held to (0f to 0f))
        fun shoot(t: ThemeChoice, m: LiveMood, level: Float, hz: Float, name: String) {
            instrumentation.runOnMainSync { theme.value = t; mood.value = m; label.value = "${m.name} (injected" + (if (hz > 0f) ", ${hz.toInt()} Hz)" else ")") }
            instrumentation.runOnMainSync { repeat(90) { motion.step(1 / 60f, level, m, hz) } }
            settle()
            save(name)
        }
        for (t in listOf(ThemeChoice.Dark, ThemeChoice.Light)) for ((m, v) in levels) shoot(t, m, v.first, v.second, "live-${t.name.lowercase()}-${m.name.lowercase()}")
        // The same speech level at a low and a high pitch: the smoke should differ only by pitch.
        shoot(ThemeChoice.Dark, LiveMood.Speaking, .6f, 90f, "pitch-low")
        shoot(ThemeChoice.Dark, LiveMood.Speaking, .6f, 340f, "pitch-high")
    }

    @Test fun allThirtyCompanions() {
        val theme = mutableStateOf(ThemeChoice.Dark)
        show {
                NiteTheme(Preferences(theme = theme.value)) {
                    Column(Modifier.background(MaterialTheme.colorScheme.background).statusBarsPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        CompanionGroup.entries.forEach { group ->
                            Text(group.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
                            VoiceCompanion.entries.filter { it.group == group }.chunked(5).forEach { row ->
                                Row {
                                    row.forEach {
                                        Column(Modifier.width(76.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                            CompanionView(it, Modifier.size(70.dp))
                                            Text(it.name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onBackground)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        for (t in listOf(ThemeChoice.Dark, ThemeChoice.Light)) {
            instrumentation.runOnMainSync { theme.value = t }
            settle()
            save("companions-${t.name.lowercase()}")
        }
    }

    private fun save(name: String) {
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
        File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
