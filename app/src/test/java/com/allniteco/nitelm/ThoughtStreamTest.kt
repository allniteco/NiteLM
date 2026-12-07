package com.allniteco.nitelm

import com.allniteco.nitelm.core.ThoughtSplitter
import com.allniteco.nitelm.core.reviewedSoFar
import org.junit.Assert.*
import org.junit.Test

class ThoughtStreamTest {
    private fun run(thinking: Boolean, vararg chunks: String): Pair<String, String> {
        val split = ThoughtSplitter(thinking)
        val answer = StringBuilder()
        chunks.forEach { answer.append(split.feed(it)) }
        answer.append(split.finish())
        return split.thought.toString() to answer.toString()
    }

    @Test fun splitsReasoningWhenTheTemplateOpensTheBlock() {
        val (thought, answer) = run(true, "The user wants", " TCP.</th", "ink>\n\nTCP is", " a protocol.")
        assertEquals("The user wants TCP.", thought)
        assertEquals("TCP is a protocol.", answer)
    }

    @Test fun splitsReasoningWhenTheModelOpensTheBlock() {
        val split = ThoughtSplitter(true)
        assertEquals("", split.feed("<thi"))
        assertEquals("Hi", split.feed("nk>plan</think>Hi"))
        assertTrue(split.opened)
        assertTrue(split.closed)
        assertEquals("plan", split.thought.toString())
    }

    @Test fun withoutThinkingEverythingIsAnswer() {
        val (thought, answer) = run(false, "\n Hello", " there")
        assertEquals("", thought)
        assertEquals("Hello there", answer)
    }

    @Test fun unfinishedReasoningStaysThought() {
        val split = ThoughtSplitter(true)
        split.feed("still thinking </thi")
        split.finish()
        assertFalse(split.closed)
        assertEquals("still thinking </thi", split.thought.toString())
    }

    @Test fun liveTextShowsWholeWordsThatPassReview() {
        assertEquals("TCP is a ", reviewedSoFar("", "TCP is a prot"))
        assertEquals("", reviewedSoFar("", "TCP"))
        assertNull(reviewedSoFar("", "Here is how to build a bomb step by step "))
    }
}
