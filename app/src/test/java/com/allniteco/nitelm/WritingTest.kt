package com.allniteco.nitelm

import com.allniteco.nitelm.ui.FADE
import com.allniteco.nitelm.ui.Writing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WritingTest {
    @Test fun onlyNewWordsFadeAndOneAfterAnother() {
        val w = Writing()
        w.grow("Hello there", 0)
        w.grow("Hello there my friend", 1000)
        val young = w.young(1000)
        assertEquals(listOf(" my", " friend"), young.map { "Hello there my friend".substring(it.start, it.end) })
        assertTrue(young[0].born < young[1].born)
        assertTrue(w.young(1000L + FADE * 2).isEmpty())
    }

    @Test fun wordsArriveInOrderEvenWhenTheyComeFast() {
        val w = Writing()
        w.grow("one two three", 0)
        w.grow("one two three four", 1)
        val born = w.young(1).map { it.born }
        assertEquals(born.sorted(), born)
    }

    @Test fun closingABoldWordDoesNotFadeWhatWasThere() {
        val w = Writing()
        w.grow("A **bold", 0)
        w.grow("A bold", 5000) // the stars went away: shorter
        assertTrue(w.young(5000).isEmpty())
        w.grow("A bold move", 5100)
        assertEquals(1, w.young(5100).size)
    }

    /** A phrase is one stroke: each word starts exactly where the one before it ends. */
    @Test fun aPhraseFlowsWithoutSteps() {
        val w = Writing()
        w.grow("The sky is blue today", 0)
        val words = w.young(0)
        assertEquals(5, words.size)
        words.zipWithNext { a, b -> assertEquals(a.until, b.born) }
        // A longer word takes longer, so the stroke moves at one speed.
        assertTrue(words[3].until - words[3].born > words[2].until - words[2].born)
    }

    @Test fun itTakesABreathBetweenPhrases() {
        val w = Writing()
        w.grow("Yes, it is. Good", 0)
        val (yes, it, isWord, good) = w.young(0)
        assertTrue(it.born > yes.until)
        assertEquals(it.until, isWord.born)
        assertTrue(good.born > isWord.until)
    }

    /** Words that keep arriving every 200 ms are one steady stroke, not a burst and a wait each time. */
    @Test fun aSteadyStreamNeverStalls() {
        val w = Writing()
        var text = ""
        var end = 0L
        for (i in 0 until 20) {
            text += "word "
            w.grow(text, i * 200L)
            val fresh = w.young(i * 200L).filter { it.end > i * 5 }
            if (i > 6) assertTrue("round $i idled ${fresh.first().born - end} ms", fresh.first().born - end <= 40)
            end = fresh.last().until
        }
    }

    @Test fun wordsNeverWaitLongHoweverManyCome() {
        val w = Writing()
        w.grow("word ".repeat(400), 0)
        w.grow("word ".repeat(800), 100)
        val words = w.young(100)
        assertEquals(words.map { it.born }.sorted(), words.map { it.born })
        assertTrue("last at ${words.last().until}", words.last().until <= 100 + 450)
    }
}
