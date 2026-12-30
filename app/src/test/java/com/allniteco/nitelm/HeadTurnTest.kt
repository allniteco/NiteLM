package com.allniteco.nitelm

import androidx.compose.ui.geometry.Offset
import com.allniteco.nitelm.ui.gazeAt
import com.allniteco.nitelm.ui.headTurn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A face with a pose of its own must still be able to look anywhere. */
class HeadTurnTest {
    private fun look(x: Float, y: Float) = headTurn(20f, 14f, Offset(x, y))

    @Test fun restsInItsPose() = assertEquals(Offset(20f, 14f), look(0f, 0f))

    @Test fun looksEquallyFarToEverySide() {
        assertEquals(look(1f, 0f).x, -look(-1f, 0f).x, .01f)
        assertEquals(look(0f, 1f).y, -look(0f, -1f).y, .01f)
    }

    @Test fun evenTheShortestGlanceLeavesTheRestingSide() {
        assertTrue(look(-.5f, 0f).x < 0f)
        assertTrue(look(0f, .5f).y < 0f)
    }

    @Test fun noExpressionWinks() = com.allniteco.nitelm.ui.Faces.forEach {
        val (thin, thick) = listOf(it.left.h, it.right.h).sorted()
        assertTrue("an eye is shut or nearly: $thin against $thick", thin >= 8f && thick <= thin * 2.2f)
    }

    @Test fun eyesMoveWithEveryLetterTyped() {
        val turns = (60..1000 step 20).map { headTurn(0f, 8f, gazeAt(Offset(it.toFloat(), 1400f), Offset(540f, 800f), 180f)) }
        assertTrue(turns.first().x < -20f && turns.last().x > 20f)
        turns.zipWithNext { a, b -> assertTrue("$a $b", b.x > a.x + .5f) }
        assertTrue(turns.all { it.y < 0f })
    }
}
