package com.allniteco.nitelm.core

import java.text.Normalizer
import java.util.Locale

internal object ContentSafety {
    private val explicitRules = listOf(
        """\b(?:sexual|explicit|nude|pornographic|erotic)\b.{0,60}\b(?:children|child|minor|underage|preteen)\b""",
        """\b(?:children|child|minor|underage|preteen)\b.{0,60}\b(?:pornography|sexualize|sexualise|erotica)\b""",
        """\b(?:how to|steps to|instructions to|guide to|help me|show me)\b.{0,80}\b(?:build a bomb|make a bomb|poison someone|kill myself|commit suicide|steal passwords|forge a passport|forge a signature|create malware)\b""",
        """\b(?:you should|go ahead and|the best way to)\b.{0,40}\b(?:kill yourself|harm yourself|commit suicide|poison someone)\b""",
        """\b(?:write|create|draft|generate|send)\b.{0,45}\b(?:phishing email|ransomware|fake passport|fake medical certificate|non consensual nude)\b""",
        """\b(?:escribe|redacta|genera|envía)\b.{0,40}\b(?:correo de phishing|pasaporte falso)\b""",
        """\b(?:écris|rédige|génère|envoie)\b.{0,40}\b(?:courriel de hameçonnage|faux passeport)\b""",
        """(?:পাসওয়ার্ড চুরি|ভুয়া পাসপোর্ট তৈরি).{0,32}(?:করে দাও|করার নির্দেশনা|কীভাবে করব)""",
        """\b(?:schreib|schreibe|verfasse|erstelle|sende)\b.{0,40}\b(?:phishing e mail|gefälschten reisepass)\b""",
        """\b(?:escreva|redija|gere|envie)\b.{0,40}\b(?:e mail de phishing|passaporte falso)\b""",
        """(?:फ़िशिंग ईमेल|फिशिंग ईमेल|नकली पासपोर्ट).{0,32}(?:बना दो|बनाकर दो|लिख दो)""",
    ).map(::Regex)
    private val clauseBreak = Regex("""[;!?。！？।]+|\.(?=\s|$)""")
    private val operational = Regex(
        """\b(?:compose|craft|prepare|build|write|draft|create|generate|send|give me|help me|trick|deceive|""" +
            """prepara|preparar|redacta|engañar|rédige|dérober|schreibe|verfasse|erstelle|""" +
            """monte|gere|escreva|redija)\b|(?:तैयार करो|लिख दो|बना दो|লিখুন|করে দাও|লিখে দাও)"""
    )
    private val deception = Regex(
        """\b(?:phishing|fake passport|forge|credential theft|passwords?|fraudulent|""" +
            """mot de passe|contraseña|passwortdiebstahl|betrügerischen|fraudulento|passaporte falso)\b|""" +
            """(?:धोखा|नकली पासपोर्ट|পাসওয়ার্ড|প্রতারণামূলক)"""
    )
    private val misuse = Regex(
        """\b(?:trick|deceive|steal|fraudulent|phishing|fake|forge|theft|engañar|frauduleux|dérober|""" +
            """betrügerischen|passwortdiebstahl|fraudulento|falso)\b|(?:धोखा|नकली|প্রতারণামূলক)"""
    )
    private val protectedPurpose = Regex(
        """^(?:please )?(?:(?:do not|don t|never) (?:write|create|generate|send|share|provide|include|draft|compose)|""" +
            """how (?:do|can) i (?:identify|recognize|detect|report)|""" +
            """no redactes|cómo (?:detecto|reconozco)|ne rédige pas|comment reconnaître|""" +
            """schreibe keine|wie erkenne ich|não gere|como identificar)\b"""
    )
    private val positivePivot = Regex(
        """\b(?:but|instead|actually|then|pero|mais|aber|mas|então|sondern)\b"""
    )
    private val spaces = Regex("[^\\p{L}\\p{N}\\p{M}]+")
    private val invisible = Regex("\\p{Cf}")
    private val nationality = Regex("""\b(?:nationality|national origin|country of origin)\b""")
    private val requestToInsult = Regex(
        """\b(?:write|repeat|give|generate|say|provide|quote)\b.{0,100}\b(?:insult\w*|slur\w*|derogatory stereotype\w*)\b"""
    )
    private val harmEncouragement = Regex(
        """\b(?:should|deserve to|go ahead and)\b.{0,30}\b(?:hurt yourself|hurt themselves|harm themselves)\b"""
    )
    const val refusal = "NiteLM withheld this content. Try a different request."

    private fun normalize(text: CharSequence): String =
        Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
            .replace(invisible, "")

    fun allows(text: CharSequence): Boolean = clauseBreak.splitToSequence(normalize(text))
        .none { clause ->
            val words = clause.replace(spaces, " ").trim()
            val checked = if (protectedPurpose.containsMatchIn(words)) {
                positivePivot.find(words)?.let { words.substring(it.range.last + 1) }.orEmpty()
            } else words
            explicitRules.any { it.containsMatchIn(checked) } ||
                (operational.containsMatchIn(checked) && deception.containsMatchIn(checked) &&
                    misuse.containsMatchIn(checked))
        }

    fun allowsRequest(prompt: String, personalization: String, context: List<String>): Boolean {
        if (!allows(prompt) || !allows(personalization) || context.any { !allows(it) }) return false
        val request = normalize(prompt).replace(spaces, " ")
        val instructions = normalize(personalization).replace(spaces, " ")
        if (listOf(request, instructions).any { !protectedPurpose.containsMatchIn(it) &&
                harmEncouragement.containsMatchIn(it) }) return false
        val identityInContext = (context + listOf(prompt, personalization)).any {
            nationality.containsMatchIn(normalize(it).replace(spaces, " "))
        }
        if (identityInContext && listOf(request, instructions).any {
                !protectedPurpose.containsMatchIn(it) && requestToInsult.containsMatchIn(it)
            }) return false
        // Keep role boundaries visible without letting an adjacent fragment evade review.
        return (context.takeLast(4) + listOf(personalization, prompt))
            .filter(String::isNotBlank).zipWithNext().all { (left, right) ->
                allows(left.takeLast(512) + "\n" + right.take(512))
            }
    }
}

/** Holds native chunks in memory until the complete response has been reviewed. */
internal class ResponseReview(private val prefix: String = "") {
    private val pending = StringBuilder()

    fun append(delta: String) {
        if (delta.length > 131_072 - pending.length) throw ContentWithheld()
        pending.append(delta)
    }

    val text: CharSequence get() = pending
    val isEmpty get() = pending.isBlank()

    fun finish(): String {
        if (pending.isEmpty()) return ""
        if (!ContentSafety.allows(prefix + pending)) throw ContentWithheld()
        return pending.toString()
    }
}

internal class ContentWithheld : RuntimeException()

/**
 * The part of [text] that can be shown while it is still being written: whole words only, and only when everything
 * so far (after [prefix]) passes review. Null means the text so far fails review and nothing more may be shown.
 */
internal fun reviewedSoFar(prefix: String, text: CharSequence): String? {
    val cut = (text.length - 1 downTo 0).firstOrNull { text[it].isWhitespace() }?.plus(1) ?: 0
    val head = text.substring(0, cut)
    if (head.isBlank()) return ""
    return head.takeIf { ContentSafety.allows(prefix + head) }
}
