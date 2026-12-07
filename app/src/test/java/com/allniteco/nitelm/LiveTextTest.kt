package com.allniteco.nitelm

import com.allniteco.nitelm.core.nextUtterance
import com.allniteco.nitelm.core.speakable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveTextTest {
    @Test fun speaksWholeSentencesAsTheyArrive() {
        val text = "Hello there. Pi is 3.14 and"
        val (first, end) = nextUtterance(text, 0, final = false)!!
        assertEquals("Hello there.", first)
        assertNull(nextUtterance(text, end, final = false))
        assertEquals("Pi is 3.14 and" to text.length, nextUtterance(text, end, final = true))
    }

    @Test fun banglaDandaEndsASentence() {
        assertEquals("আমি ভালো আছি।", nextUtterance("আমি ভালো আছি। তুমি", 0, false)!!.first)
    }

    @Test fun longClausesAreCutAtCommasShortOnesAreNot() {
        assertNull(nextUtterance("Well, then", 0, false))
        val long = "Sure. This is a fairly long clause that keeps going on and on and on and on, and then"
        assertEquals(long.substring(6).substringBefore(", and") + ",", nextUtterance(long, 6, false)!!.first)
    }

    @Test fun theFirstPieceIsCutEarlyForAFastStart() {
        val text = "The tallest mountain is Mount Everest, which stands"
        assertEquals("The tallest mountain is Mount Everest,", nextUtterance(text, 0, false)!!.first)
    }

    @Test fun markdownIsNotReadAloud() {
        assertEquals("Bold and a link here", speakable("**Bold** and a [link](https://x.y) here"))
        assertEquals("One Two", speakable("- One\n- Two"))
        assertEquals("See", speakable("See ```kotlin\nval x = 1\n```"))
    }
}
