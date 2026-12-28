package com.allniteco.nitelm

import com.allniteco.nitelm.core.Hearing
import com.allniteco.nitelm.core.Talk
import com.allniteco.nitelm.core.TalkPhone
import com.allniteco.nitelm.core.TalkState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TalkTest {
    private class Phone : TalkPhone {
        var ear: Hearing? = null
        var open = false
        val said = mutableListOf<String>()
        val over = ArrayDeque<() -> Unit>()
        var hushed = 0
        override fun listen(hearing: Hearing) { ear = hearing; open = true }
        override fun finishListening() { open = false; ear!!.done("") }
        override fun cancelListening() { open = false }
        override fun say(text: String, said: () -> Unit) { this.said += text; over += said }
        override fun hush() { hushed++ }
        fun hear(text: String) { open = false; ear!!.done(text) }
    }
    private val phone = Phone()
    private val asked = mutableListOf<String>()
    private var stopped = 0
    private val talk = Talk(phone, { asked += it }, { stopped++ })
    private val state get() = talk.state.value

    private fun hearing(text: String) { phone.ear!!.words(text); phone.hear(text) }

    @Test fun itListensAgainAfterEveryAnswer() {
        talk.switchMic()
        assertEquals(TalkState.Listening, state)
        phone.ear!!.words("what is"); assertEquals("what is", talk.heard.value); assertEquals(TalkState.Hearing, state)
        phone.hear("What is the Moon?")
        assertEquals(listOf("What is the Moon?"), asked); assertEquals(TalkState.Thinking, state)
        talk.answer("It is a rock", false); assertEquals(emptyList<String>(), phone.said)
        talk.answer("It is a rocky ball. It circles", false)
        assertEquals(listOf("It is a rocky ball."), phone.said); assertEquals(TalkState.Speaking, state)
        // The voice is ahead of the model: it waits, it does not end.
        phone.over.removeFirst()(); assertEquals(TalkState.Thinking, state); assertEquals(false, phone.open)
        talk.answer("It is a rocky ball. It circles the Earth.", true)
        talk.answer("It is a rocky ball. It circles the Earth.", true)
        assertEquals(listOf("It is a rocky ball.", "It circles the Earth."), phone.said)
        phone.over.removeFirst()()
        assertEquals(TalkState.Listening, state); assertEquals(true, phone.open)
        assertEquals("the last question stays until new words", "What is the Moon?", talk.heard.value)
        hearing("And the Sun?"); assertEquals(2, asked.size); assertEquals(0, stopped)
    }

    @Test fun aTapInterruptsAndListens() {
        talk.switchMic(); hearing("Tell me a story")
        talk.answer("Once upon a time. There", false)
        talk.tap()
        assertEquals(TalkState.Listening, state); assertEquals(1, stopped)
        talk.answer("Once upon a time. There was a fox. And", false)
        assertEquals(1, phone.said.size)
        // The next question starts clean, even when the old sentence reports late.
        hearing("Hello")
        talk.answer("Hi there. How", false)
        phone.over.removeFirst()()
        assertEquals(TalkState.Speaking, state)
        assertEquals("Hi there.", phone.said.last())
    }

    @Test fun theMicrophoneStaysOffOnceSwitchedOff() {
        talk.switchMic(); talk.switchMic()
        assertEquals(TalkState.Ready, state); assertEquals(false, phone.open); assertEquals(0, stopped)
        talk.tap(); assertEquals(TalkState.Listening, state); assertEquals(true, talk.mic.value)
        // Switched off during an answer, the answer goes on and nothing is heard after it.
        hearing("Hi"); talk.answer("Hello. ", true); talk.switchMic()
        assertEquals(TalkState.Speaking, state)
        phone.over.removeFirst()(); assertEquals(TalkState.Ready, state); assertEquals(false, phone.open)
        talk.tap(); hearing("More"); talk.switchMic(); talk.tap()
        assertEquals("interrupting does not switch it on", TalkState.Ready, state)
    }

    @Test fun theMicrophoneIsNeverOpenWhileAnswering() {
        talk.switchMic(); assertEquals(true, phone.open)
        hearing("Hi"); assertEquals(false, phone.open)
        talk.answer("Hello. ", true); assertEquals(false, phone.open)
        talk.switchMic(); talk.switchMic(); assertEquals(false, phone.open)
    }

    @Test fun tappingWhileSpeakingSendsTheWordsSoFar() {
        talk.switchMic(); phone.ear!!.words("Name a planet"); talk.tap()
        assertEquals(listOf("Name a planet"), asked)
    }

    @Test fun aMinuteOfSilenceSwitchesTheMicrophoneOff() {
        talk.switchMic()
        repeat(Talk.SILENCES - 1) { phone.hear("  "); assertEquals(TalkState.Listening, state) }
        phone.hear("")
        assertEquals(TalkState.Ready, state); assertEquals(false, talk.mic.value); assertNotNull(talk.problem.value)
        assertEquals(emptyList<String>(), asked)
        talk.tap(); assertNull(talk.problem.value)
    }

    @Test fun silenceAfterAnAnswerDoesNotAskItAgain() {
        talk.switchMic(); hearing("Hi"); talk.answer("Hello.", true); phone.over.removeFirst()()
        phone.hear(""); talk.tap()
        assertEquals(listOf("Hi"), asked)
    }

    @Test fun aBrokenServiceKeepsWhatItUnderstood() {
        talk.switchMic(); phone.ear!!.words("Is it late"); phone.ear!!.failed("broken")
        assertEquals(listOf("Is it late"), asked)
        talk.stop(); assertEquals(false, talk.mic.value)
        talk.tap(); phone.ear!!.failed("broken")
        assertEquals("broken", talk.problem.value); assertEquals(false, talk.mic.value)
    }

    @Test fun anEmptyAnswerEndsTheTurn() {
        talk.switchMic(); hearing("Hi"); talk.answer("", true)
        assertEquals(TalkState.Listening, state)
    }

    @Test fun oldEarsAreNotHeardAfterStop() {
        talk.switchMic(); val old = phone.ear!!; talk.stop(); old.done("late"); talk.tap(); old.done("later")
        assertEquals(emptyList<String>(), asked); assertEquals(TalkState.Listening, state)
    }
}
