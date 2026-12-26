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

    /** Answers come a sentence at a time, once each has been reviewed. */
    @Test fun aSentenceIsWrittenWordByWord() {
        val w = Writing()
        w.grow("The sky is blue because air scatters light", 0)
        assertEquals(List(8) { it * 45L }, w.young(0).map { it.born })
    }

    @Test fun wordsNeverWaitLongHoweverManyCome() {
        val w = Writing()
        w.grow("word ".repeat(400), 0)
        w.grow("word ".repeat(800), 100)
        val born = w.young(100).map { it.born }
        assertEquals(born.sorted(), born)
        assertTrue(born.last() <= 1000)
    }
}
