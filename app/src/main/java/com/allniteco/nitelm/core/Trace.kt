package com.allniteco.nitelm.core

import android.os.SystemClock
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** What the engine is doing for an answer, in the order it happens. */
enum class Stage { Searching, Preparing, Reading, Thinking, Writing }

/** One measured stage. Times come from the app's clock as the engine reports each phase. */
class TraceStep(val stage: Stage, val round: Int, val start: Long) {
    var end by mutableStateOf<Long?>(null)
}

/**
 * What NiteLM actually did for one answer, with real durations and the model's own reasoning: no invented steps.
 * Kept by the view model, so it outlives the screen (leaving the app, rotating) while the answer is produced.
 */
@Stable
class Trace(val messageId: String) {
    val steps = mutableStateListOf<TraceStep>()
    val rounds = mutableStateListOf<InferenceMetrics>()
    val start = SystemClock.elapsedRealtime()
    var end by mutableStateOf<Long?>(null)
    var outcome by mutableStateOf<RuntimeState?>(null)
    /** Web pages found for the answer; null when none were looked for. */
    var pages by mutableStateOf<Int?>(null)
    /** Of those, how many a deep search opened in full. */
    var opened by mutableIntStateOf(0)
    /** Files are read for the answer. */
    var file by mutableStateOf(false)
    /** The answer is the contents of a file of this kind. */
    var made by mutableStateOf<String?>(null)
    /** The model's reasoning, shown once each clause has passed review. */
    var thought by mutableStateOf("")
    /** Characters of the answer shown so far. */
    var written by mutableIntStateOf(0)
    internal var round = 0

    fun stage(stage: Stage) {
        val last = steps.lastOrNull()
        if (last != null && last.stage == stage && last.end == null) return
        val now = SystemClock.elapsedRealtime()
        if (last != null && last.end == null) last.end = now
        steps += TraceStep(stage, round, now)
        end = null
        outcome = null
    }

    fun finish(result: RuntimeState) {
        val now = SystemClock.elapsedRealtime()
        steps.lastOrNull()?.let { if (it.end == null) it.end = now }
        end = now
        outcome = result
    }

    /** Time spent reasoning, or null when the model did not reason. */
    fun thinkingMs(now: Long = SystemClock.elapsedRealtime()): Long? = steps.filter { it.stage == Stage.Thinking }
        .takeIf { it.isNotEmpty() }?.sumOf { (it.end ?: now) - it.start }
}

/**
 * Splits a reasoning model's stream into its thought and its answer. The chat template may open the thought
 * block itself, so everything counts as thought until the closing tag; tags split across chunks are held back.
 */
internal class ThoughtSplitter(thinking: Boolean) {
    var inThought = thinking
        private set
    var closed = false
        private set
    var opened = false
        private set
    val thought = StringBuilder()
    private val carry = StringBuilder()
    private var answerStarted = false

    /** Returns the part of [delta] that belongs to the answer. */
    fun feed(delta: String): String {
        if (!inThought) return trimLead(delta)
        carry.append(delta)
        if (!opened && thought.isEmpty()) {
            val text = carry.trimStart()
            if (text.startsWith(OPEN)) {
                opened = true
                carry.clear().append(text.substring(OPEN.length))
            } else if (OPEN.startsWith(text) && text.isNotEmpty()) return ""
        }
        val close = carry.indexOf(CLOSE)
        if (close >= 0) {
            thought.append(carry, 0, close)
            val rest = carry.substring(close + CLOSE.length)
            carry.clear()
            inThought = false
            closed = true
            return trimLead(rest)
        }
        // Keep back anything that could be the start of the closing tag.
        val keep = (1..minOf(CLOSE.length - 1, carry.length)).lastOrNull { CLOSE.startsWith(carry.substring(carry.length - it)) } ?: 0
        thought.append(carry, 0, carry.length - keep)
        carry.delete(0, carry.length - keep)
        return ""
    }

    /** Flushes what is held back at the end of the stream. */
    fun finish(): String {
        val rest = carry.toString()
        carry.clear()
        return if (inThought) { thought.append(rest); "" } else trimLead(rest)
    }

    private fun trimLead(text: String): String {
        if (answerStarted) return text
        val trimmed = text.trimStart()
        if (trimmed.isNotEmpty()) answerStarted = true
        return trimmed
    }

    private companion object {
        const val OPEN = "<think>"
        const val CLOSE = "</think>"
    }
}
