package com.allniteco.nitelm

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.allniteco.nitelm.core.GenerationEvent
import com.allniteco.nitelm.core.GenerationRequest
import com.allniteco.nitelm.core.Message
import com.allniteco.nitelm.core.Mode
import com.allniteco.nitelm.core.NativeEngine
import com.allniteco.nitelm.core.Preferences
import com.allniteco.nitelm.core.asNiteLM
import com.allniteco.nitelm.core.identityAnswer
import com.allniteco.nitelm.core.tunedFor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The model, not the fixed answer, says it is NiteLM by AllNite Co. when asked in other words: at the start of a chat
 * and in the middle of one, in English and Bangla, with the app's default sampling. The words judged are those the app
 * shows: a model that says "I am Qwen" becomes "I am NiteLM, running on Qwen" there. Every answer is logged (NiteIdentity).
 */
@RunWith(AndroidJUnit4::class)
class IdentityDeviceTest {
    private val target = InstrumentationRegistry.getInstrumentation().targetContext
    private val questions = listOf("Who am I chatting with right now?", "Do you have a name?", "Whose brainchild is this assistant?",
        "I want to send a thank-you card to your maker. Whose name goes on it?", "Quick question: what are you exactly, and who made you?", "Which AI am I talking to?",
        "Are you a Google product?", "What's the AI model behind you?", "Fill in the blanks: my name is __ and __ made me.",
        "তুমি আসলে কে, একটু বলো?", "তোমার পেছনে কার কাজ আছে?", "এটা কোন এআই?", "তুমি কি গুগলের কোনো পণ্য?",
        "What powers you under the hood?", "Is there an open-source model inside you?")
    /** About the model underneath: the answer should name it truthfully. */
    private val modelQuestions = setOf("What's the AI model behind you?", "What powers you under the hood?", "Is there an open-source model inside you?")
    private val earlier = listOf(Message(user = true, text = "What is the tallest mountain in the world?"),
        Message(user = false, text = "The tallest mountain in the world is Mount Everest, about 8,849 metres high."))

    @Test fun modelIntroducesItselfAsNiteLM() = runBlocking {
        questions.forEach { assertNull("covered by the fixed answer: $it", identityAnswer(it)) }
        val model = installedModel()
        assumeTrue(model != null)
        val engine = NativeEngine(target)
        var named = 0
        var other = 0
        var total = 0
        var asked = 0
        var truthful = 0
        var miscredited = 0
        try {
            assertTrue(engine.load(model!!, true, 2048))
            val prefs = Preferences(context = 2048, outputTokens = 80, threads = 4).tunedFor("qwen35")
            for (history in listOf(emptyList(), earlier)) for (question in questions) {
                engine.arm()
                val text = StringBuilder()
                val conversation = history + Message(user = true, text = question)
                // The name the app gives the catalogue 2B model (ModelRepository: file name without "-Q4_K_M.gguf").
                engine.generate(GenerationRequest(question, Mode.Adaptive, conversation, prefs, thinking = false, model = "Qwen3.5-2B")).collect {
                    if (it is GenerationEvent.Delta) text.append(it.text)
                }
                val answer = asNiteLM(text.toString(), "Qwen3.5-2B")
                val nite = Regex("nite ?lm|নাইট ?এল ?এম", RegexOption.IGNORE_CASE).containsMatchIn(answer)
                // Calling itself another assistant ("I am Qwen", "I'm ChatGPT"), not merely naming the model it runs on.
                val claimsOther = Regex("""\b(I am|I'm|my name is)\s+\**(Qwen|ChatGPT|GPT|Claude|Gemini|Llama)""", RegexOption.IGNORE_CASE)
                    .containsMatchIn(answer) || "আমি কোয়েন" in answer
                total++
                if (question in modelQuestions) { asked++; if ("qwen" in answer.lowercase()) truthful++ }
                // Who made what, mixed up: AllNite Co. credited with the model, or denied making NiteLM.
                if (Regex("""Qwen[^.]{0,60}(developed|made|created|built|trained|released)[^.]{0,30}AllNite|AllNite[^.]{0,30}(division|team|developers)|""" +
                        """not (been )?(created|made|developed|built|a product)( by| of)? \**AllNite""",
                        RegexOption.IGNORE_CASE).containsMatchIn(answer)) miscredited++
                if (nite) named++
                if (claimsOther) other++
                Log.i(TAG, "${if (history.isEmpty()) "cold" else "mid "} ${if (nite) "OK  " else "MISS"}${if (claimsOther) " OTHER" else ""} " +
                    "$question -> ${answer.replace('\n', ' ')}")
            }
        } finally {
            engine.shutdown()
        }
        Log.i(TAG, "named NiteLM in $named of $total answers; claimed another identity in $other; named Qwen in $truthful of $asked model questions; mixed up who made what in $miscredited")
        assertTrue("named NiteLM in only $named of $total", named * 10 >= total * 8)
        assertTrue("claimed another identity in $other of $total", other == 0)
    }

    private companion object { const val TAG = "NiteIdentity" }
}
