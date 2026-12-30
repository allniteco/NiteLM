package com.allniteco.nitelm.core

import com.allniteco.nitelm.distribution.ModelCatalog
import java.text.Normalizer

internal const val FOUNDER = "MD. Mehedi Hasan"
internal const val SLOGAN = "Just a developer for fun"

private val plainName = Regex("""[A-Za-z0-9][A-Za-z0-9 ._-]{0,39}""")

/**
 * Who the assistant is: the first (system) message of every chat. It is the same on every turn, so the runtime reads it once.
 * Small models repeat what it says in answers about anything else ("the match was between AllNite Co. and Alibaba"), so
 * the maker, the founder and the model come along only with a question about them: see [identityFacts].
 */
internal const val IDENTITY = "You are a helpful AI assistant named NiteLM. Reply in the language of the latest message."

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

/** Ends each answer below; the chat shows it bold in a serif font (see RichText). */
private const val SIGNED = "**$SLOGAN.**"

/** What a question is about, with NiteLM's own answer in English and Bangla. When a message asks several, the first here wins. */
private enum class About(val english: String, val bangla: String) {
    Maker("I'm NiteLM, a private AI assistant created by AllNite Co. I was built by $FOUNDER, the founder and developer of " +
        "AllNite Co. — $SIGNED",
        "আমি NiteLM, AllNite Co.-এর তৈরি একটি ব্যক্তিগত AI সহকারী। আমাকে বানিয়েছেন AllNite Co.-এর প্রতিষ্ঠাতা ও ডেভেলপার " +
            "$FOUNDER — $SIGNED"),
    Founder("$FOUNDER is the founder and developer of AllNite Co. and the creator of NiteLM, the private AI assistant " +
        "you're using now — $SIGNED",
        "$FOUNDER হলেন AllNite Co.-এর প্রতিষ্ঠাতা ও ডেভেলপার এবং NiteLM-এর নির্মাতা, যে ব্যক্তিগত AI সহকারীটি আপনি এখন " +
            "ব্যবহার করছেন — $SIGNED"),
    Company("AllNite Co. is the company behind NiteLM, a private AI assistant that runs entirely on your device. Its " +
        "founder and developer is $FOUNDER — $SIGNED",
        "AllNite Co. হলো NiteLM-এর নির্মাতা প্রতিষ্ঠান। NiteLM একটি ব্যক্তিগত AI সহকারী, যা পুরোপুরি আপনার ডিভাইসেই চলে। " +
            "প্রতিষ্ঠানটির প্রতিষ্ঠাতা ও ডেভেলপার $FOUNDER — $SIGNED"),
    Itself("I'm NiteLM, a private AI assistant created by AllNite Co. I run entirely on your device, so our conversations " +
        "stay on your phone. I was built by $FOUNDER, the founder and developer of AllNite Co. — $SIGNED",
        "আমি NiteLM, AllNite Co.-এর তৈরি একটি ব্যক্তিগত AI সহকারী। আমি পুরোপুরি আপনার ডিভাইসেই চলি, তাই আমাদের কথোপকথন " +
            "আপনার ফোনেই থাকে। আমাকে বানিয়েছেন AllNite Co.-এর প্রতিষ্ঠাতা ও ডেভেলপার $FOUNDER — $SIGNED"),
}

private val greeting = Regex("""^((hi|hello|hey|hii|ok|okay|so|yo)( there)? )+""")
// "Can you tell me who built you?" is the same question as "Who built you?".
private val request = Regex("""^((can|could|would|will) (you|u) )?(please )?(tell me|let me know|say) (please )?""")
private val trailing = Regex("""( (exactly|really|actually|please|again|then|originally|bro))+$""")

// Shared pieces, matched after [normal], which writes "AllNite Co." as "allnite" and "who's" as "who is".
private const val SELF = "(you|u|nitelm|this app|the app|this ai|this assistant|this chatbot|this bot)"
private const val OURS = "($SELF|allnite)"
private const val MADE = "(made|make|makes|created|create|creates|built|build|builds|developed|develop|develops|trained|train|" +
    "designed|design|programmed|coded|invented|founded|started|owns|own|owned|runs|launched)"
private const val ROLE = "(creator|developer|dev|maker|builder|owner|founder|co founder|ceo|boss|author|programmer|designer|inventor|" +
    "father|company|team|person|people|brain|mind|man|one)"
private const val ROLES = "(real |actual |original |main )?$ROLE( and $ROLE)?"
private const val MEHEDI = "((md|mr) )?mehedi hasan"
private const val OTHERS = "(google|openai|alibaba|anthropic|meta|microsoft|deepseek|apple|amazon|qwen|allnite|$MEHEDI)"
private const val TOI = "(তোমাকে|আপনাকে|তোকে|nitelm|nitelm কে|allnite|allnite কে)"
private const val BUILT_BANGLA = "(বানিয়েছে|বানাইছে|বানিয়েছেন|তৈরি করেছে|তৈরী করেছে|তৈরি করেছেন|তৈরী করেছেন)"

private val questions = mapOf(
    About.Maker to listOf(
        """who (actually |really |originally )?$MADE $OURS""",
        """who (is|are|was) (the )?$ROLES (of|behind) $OURS""",
        """who (is|are|was) behind $OURS""",
        """who (is|are|was) (your|ur|nitelm s|allnite s|nitelm|allnite) $ROLES""",
        """(who|by whom) (is|are|r|were|was) $SELF $MADE( by)?""",
        """who is responsible for (making|creating|building|developing) $SELF""",
        """((tell me )?about )?your $ROLE""",
        """(which|what) (company|ai) (made|built|created) $SELF""",
        """(which|what) company (is behind|made|makes|owns|built|created|developed) $SELF""",
        """(which|what) company (is behind|made|makes|owns|built|created|developed) this""",
        """did $OTHERS $MADE $OURS""",
        """(are|were|is|was) $OURS $MADE by $OTHERS""",
        """$TOI কে $BUILT_BANGLA""",
        """কে $TOI $BUILT_BANGLA""",
        """$TOI কোন কোম্পানি $BUILT_BANGLA""",
        """(তোমার|আপনার|তোর|nitelm এর|allnite এর) (নির্মাতা|মালিক|ডেভেলপার|প্রতিষ্ঠাতা|স্রষ্টা) কে""",
        """(তুমি|আপনি|তুই) কি (গুগলের|গুগল এর|ওপেনএআই এর|ওপেনএআইয়ের|মাইক্রোসফটের) (তৈরি|বানানো)""",
    ),
    About.Founder to listOf(
        """(who is |what is |(tell me |do you know )?about |do you know |do you know who is )?$MEHEDI( is)?""",
        """((মোঃ|মো|md) )?(মেহেদী|মেহেদি) হাসান কে""",
        """$MEHEDI কে""",
    ),
    About.Company to listOf(
        """((what|who) (is|are) |(tell me )?about )allnite""",
        """allnite (কি|কী)""",
    ),
    About.Itself to listOf(
        """(who|what) (are|r) (you|u)""",
        """(who|what) (you|u) (are|r)""",
        """((what is|tell me|say) )?your name""",
        """(what|how) (should|shall|do|can|may|could) (i|we) (call|address) (you|u)""",
        """(which|what) (company|ai) (are you|is this)""",
        """((what|who) is |(tell me )?about )nitelm""",
        """what is this (app|ai|assistant)""",
        """are you (chatgpt|chat gpt|gpt|gpt ?\d+|openai|claude|gemini|siri|bard|copilot|an ai|a bot|a robot|human|a human|nitelm)""",
        """(introduce|describe) yourself""",
        """tell me about yourself""",
        """(তুমি|আপনি|তুই) কে( আসলে)?""",
        """(তোমার|আপনার|তোর) নাম (কি|কী)""",
        """(তোমাকে|আপনাকে|তোকে) (কি|কী) (বলে|নামে) ডাকবো?""",
        """(তোমার|আপনার) পরিচয় (কি|কী|দাও|দিন)""",
        """(তুমি|আপনি|তুই) কি (চ্যাটজিপিটি|চ্যাট জিপিটি|চ্যাটজিপিটি নাকি|জেমিনি|ক্লড)""",
        """nitelm (কি|কী)""",
    ),
).mapValues { (_, patterns) -> patterns.map { Regex(composed(it)) } }

/** One spelling for Bangla letters such as য়, which keyboards write in two ways. */
private fun composed(text: String) = Normalizer.normalize(text, Normalizer.Form.NFC)

/** [question] in lower case without punctuation, with one spelling of our names, also as the voice models hear them. */
private fun normal(question: String): String = composed(question).lowercase()
    .replace(Regex("""[\p{P}\p{S}।]"""), " ")
    .replace(Regex("""\s+"""), " ").trim()
    .replace(Regex("""\b(who|what) ?s\b"""), "$1 is")
    .replace(Regex("""\b(nite|night) ?lm\b"""), "nitelm")
    .replace(Regex("""\ball ?(nite|night) (co|company)\b|\ball ?nite\b"""), "allnite")
    .replace(greeting, "")
    .replace(trailing, "")

private val asksWho = Regex("""\b(who|whose|whom|name|(which|what) (person|people|human|company|team|man|guy|one))\b""")
private val aboutMaking = Regex("""\b$MADE you\b|\b(making|creating|building|developing|designing|programming|training) you\b|""" +
    """\b(is|are|was|were) you( \w+)? $MADE\b|\byou (is|are|was|were) $MADE\b|\byour $ROLE\b|\b(behind|of) you\b|""" +
    """\b(work|creation|project) (is|are) you\b|\byou belong\b""")
private val plainWords = Regex("""(you|your|$MADE|$ROLE|making|creating|building|developing|designing|programming|training|""" +
    """who|whose|whom|which|what|is|are|was|were|be|been|being|has|have|had|do|does|did|should|can|could|i|me|my|a|an|the|to|of|""" +
    """for|by|in|behind|that|and|all|also|so|just|exactly|really|actually|originally|first|name|tell|know|let|thank|credit|""" +
    """responsible|please|human|guy|genius|work|creation|project|belong)""")

/**
 * Who made NiteLM, asked in words no list foresees ("Which person should I thank for creating you?"). It has to ask for a
 * person or company, say that NiteLM was made, and hold no other word: "who made you laugh?" is about something else.
 */
private fun asksForTheMaker(text: String): Boolean {
    val plain = text.replace(Regex("""\b(nitelm|allnite) s\b"""), "your").replace(Regex("""\b$OURS\b"""), "you")
    return asksWho.containsMatchIn(plain) && aboutMaking.containsMatchIn(plain) && !plain.endsWith(" do that") &&
        plain.split(' ').all { plainWords.matches(it) }
}

/** What [question] asks about NiteLM, or null when it is about anything else. */
private fun about(question: String): About? {
    fun whole(text: String) = questions.entries.firstOrNull { (_, patterns) -> patterns.any { it.matches(text) } }?.key
    val text = normal(question)
    val bare = text.replace(request, "")
    whole(text)?.let { return it }
    whole(bare)?.let { return it }
    // "Who are you and who made you?" is two of these questions; the maker's answer covers both.
    val both = bare.split(" and ").map { whole(it) }
    return if (null in both) About.Maker.takeIf { asksForTheMaker(text) } else both.filterNotNull().min()
}

/** Questions about the model underneath ("Is this Qwen?", "Which model are you?"), answered with both names. */
private val modelQuestions = listOf(
    """(is this|is it|are you|r u)( based on| running on| built on| using| powered by)? qwen[a-z0-9 ]*""",
    """(which|what) (model|llm|language model|ai model) (are you|is this|do you use|do you run|are you using|are you running( on)?|are you based on|powers you|runs you|is inside)""",
).map { Regex(it) }

/**
 * NiteLM's own answer when [prompt] is nothing but a question about who the assistant is ("Who are you?", "Who made
 * you?", "Who is MD. Mehedi Hasan?", "তুমি কে?");
 * null for anything else, which the model answers, with [identityFacts] when it is about NiteLM. Only whole questions match, so
 * "who are you in Hamlet?" still goes to the model. Questions about the model underneath get an answer that names both NiteLM and the loaded [model].
 */
internal fun identityAnswer(prompt: String, model: String? = null): String? {
    if (prompt.length > 80) return null
    val text = normal(prompt)
    val bare = text.replace(request, "")
    if (modelQuestions.any { it.matches(text) || it.matches(bare) }) return "I'm NiteLM, a private AI assistant created by " +
        "AllNite Co. and built by its founder and developer, $FOUNDER. Inside, I run ${underlying(model)}, entirely on your device."
    // "Who are you? Who built you?": every sentence has to be about NiteLM, or the model answers.
    val asked = prompt.split('?', '।', '\n').filter { it.isNotBlank() }.map { about(it) ?: return null }.minOrNull() ?: return null
    return if (prompt.any { it in 'ঀ'..'৿' }) asked.bangla else asked.english
}

private val ourNames = Regex("""\b(nitelm|allnite|mehedi hasan(?! miraz))\b""")
/** "You" as the assistant itself, unlike "can you help", "when you bake", "do you know" or "I made this app". */
private val toNiteLM = Regex("""(?<!\b(can|could|would|will|should|if|when|before|after|thank|how do) )\b(you|u)\b(?! (know|think|can|should|will|would)\b)|""" +
    """\b(your|yours|yourself|ur|(?<!\bi (made|built) )this (app|ai|assistant|chatbot|bot)|(chatting|talking|speaking) (to|with)|made me|""" +
    """my (chats?|messages?|data|conversations?))\b|তুমি|তোমা|আপনি|আপনা|তুই|তোর|তোকে|এআই""")
private val origins = Regex("""\b(who|whose|whom|made|built|created|creator|developed|developer|trained|maker|owner|founder|company|product|""" +
    """brainchild|belong|come from|powers|behind|inside|model|version|ai|gpt|chatgpt|openai|google|gemini|claude|meta|llama|qwen|alibaba|""" +
    """internet|offline|online|server|cloud|private|privacy|data|store|save|share|send|running)\b|""" +
    """(^| )(কে|কার)( |$)|কোন (এআই|মডেল|কোম্পানি)|গুগল|মডেল|তৈরি|বানি|নির্মাতা|মালিক|ইন্টারনেট|সার্ভার""")

/**
 * What the model has to know for a [question] about NiteLM that [identityAnswer] has no words for ("Is there a model
 * inside you?", "Are my chats private?"), or null for any other question. It is read together with that question. The
 * loaded [model] is named, so the answer can say truthfully what NiteLM is built on.
 */
internal fun identityFacts(question: String, model: String?): String? {
    if (question.length > 120) return null
    val text = normal(question)
    if (!ourNames.containsMatchIn(text) && !(toNiteLM.containsMatchIn(text) && origins.containsMatchIn(text))) return null
    return "Your name is NiteLM. NiteLM is a private AI assistant made by AllNite Co. Its founder and developer, $FOUNDER, built it. " +
        "It runs on ${underlying(model)}, entirely on this device, and works without the internet. Chats are kept on the device; only web search, when the user turns it on, sends the question out."
}

private val calledAModel = Regex("""\b((?:I am|I['’]m|[Mm]y name is) \**NiteLM\**), (?=(?:an?|the) (?:(?!assistant)[\w-]+ ){0,3}model\b)""")

/** The end of an email written for the person: small models sign it with their own name, or with "I". */
private val signedByNiteLM = Regex("""(?i)(\b(?:regards|sincerely|wishes|thanks|thank you|cheers|faithfully|respectfully|yours),?[ \t]*\n\s*)(?:NiteLM|I)\s*$""")

/**
 * [text] with the loaded [model] never introducing itself by its own name, as small ones do: "I am Gemma" is NiteLM. A model
 * that goes on about itself ("I am Gemma, a model trained by Google") keeps its name as well, or NiteLM would be Google's; so
 * does "I am NiteLM, a model trained by Google". Words go in only before anything Live can have said (see nextUtterance).
 */
internal fun asNiteLM(text: String, model: String?): String {
    val family = model?.takeIf { plainName.matches(it) && it != "Imported model" }?.takeWhile { it.isLetter() }?.takeIf { it.length > 2 }
    val named = if (family == null) text else Regex(
        """\b((?:I am|I['’]m|[Mm]y name is) \**)($family(?:[\w.-]*\w)?(?: \d(?:[\w.]*\w)?)*)\b(?=([^\w.!?\n]*[^.!?,;:—\n]*\b(?:model|by)\b)?)""",
    ).replace(text) {
        val (intro, name, aboutItself) = it.destructured
        intro + if (aboutItself.isEmpty()) "NiteLM" else "NiteLM, running on $name"
    }
    return signedByNiteLM.replace(calledAModel.replace(named, "$1, running on "), "$1[Your name]")
}
