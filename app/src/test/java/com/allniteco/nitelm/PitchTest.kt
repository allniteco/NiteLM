package com.allniteco.nitelm

import com.allniteco.nitelm.core.Pitch
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

class PitchTest {
    private fun tone(hz: Float, rate: Int, n: Int, harmonics: Boolean = false) = FloatArray(n) { i ->
        val ph = 2 * PI * hz * i / rate
        // A voice-like tone: a fundamental with falling harmonics, which is where naive autocorrelation picks octaves.
        (if (harmonics) .5 * sin(ph) + .3 * sin(2 * ph) + .2 * sin(3 * ph) else .5 * sin(ph)).toFloat()
    }

    @Test fun microphoneFramesFindTheFundamental() {
        for (hz in listOf(85f, 120f, 180f, 220f, 300f, 420f)) {
            assertEquals("pure $hz Hz", hz, Pitch.estimate(tone(hz, 16_000, 512), 0, 512, 16_000), hz * .01f)
            assertEquals("voiced $hz Hz", hz, Pitch.estimate(tone(hz, 16_000, 512, true), 0, 512, 16_000), hz * .01f)
        }
    }

    @Test fun playbackRatesAndOffsetsWork() {
        val x = tone(150f, 24_000, 4000, true)
        val length = (24_000 / Pitch.MIN_HZ * 2).toInt()
        assertEquals(150f, Pitch.estimate(x, 1234, length, 24_000), 1.5f)
        assertEquals(150f, Pitch.estimate(tone(150f, 22_050, 2000), 300, (22_050 / Pitch.MIN_HZ * 2).toInt(), 22_050), 1.5f)
    }

    @Test fun silenceAndNoiseAreUnvoiced() {
        assertEquals(0f, Pitch.estimate(FloatArray(512), 0, 512, 16_000), 0f)
        val random = Random(7)
        assertEquals(0f, Pitch.estimate(FloatArray(512) { random.nextFloat() * 2f - 1f }, 0, 512, 16_000), 0f)
    }

    @Test fun framesTooShortForTheLowestPitchAreUnvoiced() {
        assertEquals(0f, Pitch.estimate(tone(200f, 16_000, 256), 0, 256, 16_000), 0f)
    }
}
