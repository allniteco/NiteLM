package com.allniteco.nitelm.core

import android.os.SystemClock
import android.util.Log
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.min
import kotlin.math.sqrt

/**
 * NiteLM's own English voice (Pocket TTS, on the device) for Talk: sentences are made on one thread and played on
 * another, so the next one is made while this one is heard. Best with tools/sherpa-onnx/pocket-stream.patch, which hands
 * over sound while a sentence is still being made; with the stock library a sentence starts once it is whole.
 */
internal class NaturalVoice(folder: File, private val newSpeaker: (Int) -> LiveSpeaker) {
    private val maker = Executors.newSingleThreadExecutor { Thread(it, "talk-voice") }
    private val player = Executors.newSingleThreadExecutor { Thread(it, "talk-play") }
    /** On [maker]. */
    private var tts: LiveTts? = null
    /** Made, played and released on [player]; silenced from anywhere, under [lock]. */
    private var speaker: LiveSpeaker? = null
    private val lock = Any()
    /** Bumped by [hush]: whatever was queued before is dropped. */
    private val epoch = AtomicInteger()
    private val queued = AtomicInteger()
    @Volatile var level = 0f; private set
    @Volatile var pitch = 0f; private set

    init {
        maker.execute {
            val began = SystemClock.elapsedRealtime()
            try {
                tts = englishVoice(folder, 2, mapOf("first_chunk_size" to "2", "chunk_size" to "5"))
                // The first sentence is about twice as slow as later ones.
                tts?.say("Hello.") { epoch.get() == 0 }
                Log.i(TAG, "own voice ready in ${SystemClock.elapsedRealtime() - began} ms")
            } catch (e: Exception) { Log.e(TAG, "own voice did not load", e) }
        }
    }

    /** [said] follows once [text] has been heard, unless it was hushed; [failed] when this voice cannot say it. */
    fun say(text: String, said: () -> Unit, failed: () -> Unit) {
        val mine = epoch.get()
        queued.incrementAndGet()
        maker.execute {
            if (mine != epoch.get()) { queued.decrementAndGet(); return@execute }
            val voice = tts
            val asked = SystemClock.elapsedRealtime()
            val held = ArrayList<FloatArray>()
            var made = 0
            fun pass() { held.forEach { player.execute { play(it, mine, voice!!.rate) } }; held.clear() }
            val works = try {
                voice?.say(text) { sound ->
                    if (made == 0) Log.i(TAG, "first sound after ${SystemClock.elapsedRealtime() - asked} ms")
                    held += sound; made += sound.size
                    // A small lead, so that a slow moment is not heard as a gap.
                    if (made >= voice.rate * LEAD_S) pass()
                    mine == epoch.get()
                }
                pass()
                made > 0
            } catch (e: Exception) { Log.e(TAG, "own voice could not speak", e); false }
            player.execute {
                val last = queued.decrementAndGet() == 0
                if (mine != epoch.get()) return@execute
                if (!works) return@execute failed()
                level = 0f; pitch = 0f
                // What the speaker still holds is heard before the microphone may open.
                if (last) { Thread.sleep(TAIL_MS); Log.i(TAG, "gaps so far ${synchronized(lock) { speaker?.underruns }}") }
                if (mine == epoch.get()) said()
            }
        }
    }

    private fun play(sound: FloatArray, mine: Int, rate: Int) {
        if (mine != epoch.get()) return
        try {
            val out = speaker ?: newSpeaker(rate).also { synchronized(lock) { speaker = it } }
            val slice = rate / 50
            var at = 0
            while (at < sound.size) {
                val end = min(sound.size, at + slice)
                var energy = 0.0
                for (i in at until end) { sound[i] = sound[i].coerceIn(-1f, 1f); energy += sound[i] * sound[i] }
                energy /= end - at
                synchronized(lock) { if (mine != epoch.get()) return; out.play() }
                level = min(1f, sqrt(energy).toFloat() * 6f)
                pitch = if (energy > 1e-5) Pitch.estimate(sound, at, min(sound.size - at, (rate / Pitch.MIN_HZ * 2).toInt()), rate) else 0f
                check(out.write(sound, at, end - at) >= 0) { "track write failed" }
                at = end
            }
        } catch (e: Exception) { Log.e(TAG, "own voice could not be played", e) }
    }

    fun hush() {
        synchronized(lock) { epoch.incrementAndGet(); speaker?.let { attempt("silencing the voice") { it.silence() } } }
        level = 0f; pitch = 0f
    }

    /** Each thread releases what only it uses, as its last task: a model freed while it speaks crashes the app. */
    fun close() {
        hush()
        maker.execute {
            tts?.release(); tts = null
            player.execute { synchronized(lock) { speaker?.release(); speaker = null } }
            player.shutdown()
        }
        maker.shutdown()
    }

    internal companion object {
        private const val TAG = "NiteTalk"
        private const val LEAD_S = .4f
        private const val TAIL_MS = 220L
        fun complete(folder: File) = listOf("lm_main", "lm_flow", "encoder", "decoder", "text_conditioner", "vocab.json", "token_scores.json", "voice.wav")
            .all { runCatching { pickModel(folder, it) }.isSuccess }
    }
}
