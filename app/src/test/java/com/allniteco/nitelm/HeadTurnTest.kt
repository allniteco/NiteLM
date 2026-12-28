package com.allniteco.nitelm

import androidx.compose.ui.geometry.Offset
import com.allniteco.nitelm.ui.gazeAt
import com.allniteco.nitelm.ui.headTurn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The avatar rests looking up to the right; its glances must not be stuck there. */
class HeadTurnTest {
    private fun look(x: Float, y: Float) = headTurn(20f, 14f, Offset(x, y))

    @Test fun restsWhereItAlwaysDid() = assertEquals(Offset(20f, 14f), look(0f, 0f))

    @Test fun looksEquallyFarToEverySide() {
        assertEquals(look(1f, 0f).x, -look(-1f, 0f).x, .01f)
        assertEquals(look(0f, 1f).y, -look(0f, -1f).y, .01f)
    }

    @Test fun evenTheShortestGlanceLeavesTheRestingSide() {
        assertTrue(look(-.5f, 0f).x < 0f)
        assertTrue(look(0f, .5f).y < 0f)
    }

    @Test fun eyesMoveWithEveryLetterTyped() {
        val turns = (60..1000 step 20).map { headTurn(0f, 8f, gazeAt(Offset(it.toFloat(), 1400f), Offset(540f, 800f), 180f)) }
        assertTrue(turns.first().x < -20f && turns.last().x > 20f)
        turns.zipWithNext { a, b -> assertTrue("$a $b", b.x > a.x + .5f) }
        assertTrue(turns.all { it.y < 0f })
    }
}
