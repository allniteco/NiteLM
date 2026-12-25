package com.allniteco.nitelm

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.allniteco.nitelm.ui.LiveMood
import com.allniteco.nitelm.ui.LiveMotion
import com.allniteco.nitelm.ui.Tint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TintTest {
    private fun contrast(a: Color, b: Color): Float {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + .05f) / (lo + .05f)
    }

    /** WCAG AA: accent text on every page surface, and the label on an accent button. */
    @Test fun everyTintIsReadable() {
        for (tint in Tint.entries) {
            for (surface in listOf(Color.White, Color(0xFFF4F4F4))) assertTrue("$tint light", contrast(tint.light, surface) >= 4.5f)
            for (surface in listOf(Color.Black, Color(0xFF303030))) assertTrue("$tint dark", contrast(tint.dark, surface) >= 4.5f)
            assertTrue("$tint light button", contrast(Color.White, tint.light) >= 4.5f)
            assertTrue("$tint dark button", contrast(Color(0xFF0D0D0D), tint.dark) >= 4.5f)
        }
    }

    @Test fun anUnknownNameIsTheDefault() {
        assertEquals(Tint.Tide, Tint.named(null))
        assertEquals(Tint.Tide, Tint.named("Echo"))
        assertEquals(Tint.Dusk, Tint.named("Dusk"))
    }

    private fun after(mood: LiveMood, level: Float, hz: Float) = LiveMotion().apply { repeat(60) { step(1 / 60f, level, mood, hz) } }

    @Test fun thePitchOfTheVoiceMovesTheSmoke() {
        val low = after(LiveMood.Speaking, .6f, 90f)
        val high = after(LiveMood.Speaking, .6f, 340f)
        assertTrue(high.pitch > low.pitch + .5f)
        assertTrue("a higher voice flows faster", high.flow > low.flow)
        assertTrue("a voice swells them", low.swell > after(LiveMood.Speaking, 0f, 0f).swell + .2f)
    }

    @Test fun onHoldNothingHeardMovesThem() {
        val held = after(LiveMood.Held, 1f, 340f)
        assertEquals(0f, held.voiced, 0f)
        assertEquals(after(LiveMood.Held, 0f, 0f).swell, held.swell, 1e-4f)
        assertTrue(held.dim < .5f)
    }
}
