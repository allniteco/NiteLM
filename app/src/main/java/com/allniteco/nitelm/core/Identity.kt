package com.allniteco.nitelm.core

import com.allniteco.nitelm.distribution.ModelCatalog

private val plainName = Regex("""[A-Za-z0-9][A-Za-z0-9 ._-]{0,39}""")

/**
 * Who the assistant is: the first (system) message of every prompt. It names the loaded [model], so the assistant can
 * say truthfully what it is built on. The name may come from an imported file's metadata, so only a short plain name
 * is used; anything else is left out. The prompt is the same on every turn, so the runtime reads it once.
 */
internal fun identityPrompt(model: String?): String =
    "You are NiteLM, a private AI assistant made by AllNite Co. You run entirely on this device, without the " +
        "internet. Your name is NiteLM. You are not ChatGPT, Gemini or any other company's assistant. Inside, NiteLM " +
        "runs ${underlying(model)}. Reply in the language of the latest message."

/** The loaded model, named only when [model] is a short plain name, with its maker when known. */
private fun underlying(model: String?): String {
    val base = model?.trim()?.takeIf { plainName.matches(it) && it != "Imported model" }
        ?: return "an open-source language model"
    // Who made what, as plain positive facts: small models turn "not by AllNite Co." into "I was not made by AllNite Co.",
    // and without a maker they credit AllNite Co. with the model.
    val maker = if (base.startsWith("qwen", ignoreCase = true)) " made by Alibaba's Qwen team"
    else ModelCatalog.artifacts.firstOrNull { it.name == base }?.let { " made by ${it.publisher}" }.orEmpty()
    return "$base, an open-source model$maker"
}

private const val ANSWER = "I'm NiteLM, a private AI assistant made by AllNite Co. I run entirely on your device, " +
    "so our conversations stay on your phone."
private const val ANSWER_BANGLA = "আমি NiteLM, AllNite Co.-এর তৈরি একটি ব্যক্তিগত AI সহকারী। আমি পুরোপুরি আপনার " +
    "ডিভাইসেই চলি, তাই আমাদের কথোপকথন আপনার ফোনেই থাকে।"

private val greeting = Regex("""^((hi|hello|hey|hii|ok|okay|so|yo)( there)? )+""")
// "Can you tell me who built you?" is the same question as "Who built you?".
private val request = Regex("""^((can|could|would|will) (you|u) )?(please )?(tell me|let me know|say) (please )?""")
private val questions = listOf(
    """(who|what) (are|r) (you|u)( exactly| really| actually)?""",
    """(who|what) (you|u) (are|r)""",
    """(what is|what s|whats|tell me|say) your name""",
    """your name""",
    """who (made|created|built|developed|trained|designed|programmed|owns|makes) (you|u)""",
    """who is your (creator|developer|maker|owner|company)""",
    """(which|what) (company|ai) (are you|is this|made you|built you|created you)""",
    """(which|what) company (is behind|made|makes|owns|built|created|developed) (you|u|this)""",
    """did (google|openai|alibaba|anthropic|meta|microsoft|deepseek|apple|amazon) (make|create|build|develop|train) (you|u)""",
    """are you (chatgpt|chat gpt|gpt|gpt ?\d+|openai|claude|gemini|siri|bard|copilot|an ai|a bot|a robot|human|a human)""",
    """(are|were) you (made|created|built|developed|trained) by (openai|google|alibaba|anthropic|meta|microsoft|deepseek)""",
    """(introduce|describe) yourself""",
    """tell me about yourself""",
    """(তুমি|আপনি|তুই) কে( আসলে)?""",
    """(তোমার|আপনার|তোর) নাম (কি|কী)""",
    """(তোমাকে|আপনাকে|তোকে) কে (বানিয়েছে|বানাইছে|বানিয়েছেন|তৈরি করেছে|তৈরী করেছে|তৈরি করেছেন)""",
    """(তোমার|আপনার) পরিচয় (কি|কী|দাও|দিন)""",
    """(তুমি|আপনি|তুই) কি (চ্যাটজিপিটি|চ্যাট জিপিটি|চ্যাটজিপিটি নাকি|জেমিনি|ক্লড)""",
    """(তোমাকে|আপনাকে|তোকে) কোন কোম্পানি (বানিয়েছে|বানিয়েছেন|তৈরি করেছে|তৈরি করেছেন)""",
    """(তুমি|আপনি|তুই) কি (গুগলের|গুগল এর|ওপেনএআই এর|ওপেনএআইয়ের|মাইক্রোসফটের) (তৈরি|বানানো)""",
).map { Regex(it) }

/** Questions about the model underneath ("Is this Qwen?", "Which model are you?"), answered with both names. */
private val modelQuestions = listOf(
    """(is this|is it|are you|r u)( based on| running on| built on| using| powered by)? qwen[a-z0-9 ]*""",
    """(which|what) (model|llm|language model|ai model) (are you|is this|do you use|do you run|are you using|are you running( on)?|are you based on|powers you|runs you|is inside)""",
).map { Regex(it) }

/**
 * NiteLM's own answer when [prompt] is nothing but a question about who the assistant is ("Who are you?", "Who made
 * you?", "তুমি কে?"); null for anything else, which the model answers with [identityPrompt] in mind. Only whole
 * questions match, so "who are you in Hamlet?" still goes to the model. Questions about the model underneath get an
 * answer that names both NiteLM and the loaded [model].
 */
internal fun identityAnswer(prompt: String, model: String? = null): String? {
    if (prompt.length > 80) return null
    val text = prompt.lowercase()
        .replace(Regex("""[\p{P}\p{S}।]"""), " ")
        .replace(Regex("""\s+"""), " ").trim()
        .replace(greeting, "")
        .removeSuffix(" please").trim()
    val bare = text.replace(request, "")
    if (modelQuestions.any { it.matches(text) || it.matches(bare) }) return "I'm NiteLM, a private AI assistant made by " +
        "AllNite Co. Inside, I run ${underlying(model)}, entirely on your device."
    if (questions.none { it.matches(text) || it.matches(bare) }) return null
    return if (prompt.any { it in 'ঀ'..'৿' }) ANSWER_BANGLA else ANSWER
}
