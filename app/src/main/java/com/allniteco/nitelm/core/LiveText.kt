package com.allniteco.nitelm.core

/** Spoken style for NiteLM Live, added to the person's own response preferences for voice turns. */
internal fun liveStyle(bangla: Boolean) = "You are speaking aloud in a live voice conversation. Answer in one to three short, " +
    "natural spoken sentences. Use no Markdown, lists, tables, code or emoji." +
    if (bangla) " Reply in Bangla (Bengali script)." else ""

private val sentenceEnd = setOf('.', '!', '?', '।', '…', '\n')
private val clauseEnd = setOf(',', ';', ':', '—')
private val link = Regex("""\[([^\]]*)]\([^)]*\)""")
private val codeBlock = Regex("```[\\s\\S]*?(```|$)")
private val lineMarks = Regex("""(?m)^\s*(#{1,6}\s+|[-*+]\s+|>\s*|\d+[.)]\s+)""")

/** Text a voice can read: Markdown marks, links and code are removed. */
internal fun speakable(text: String): String = text
    .replace(codeBlock, " ")
    .replace(link, "$1")
    .replace(lineMarks, "")
    .replace(Regex("[*_`#|~]"), "")
    .replace(Regex("\\s+"), " ")
    .trim()

/** [answer] as a voice reads it, in parts of at most [limit] characters that end where a sentence does when they can. */
internal fun spokenParts(answer: String, limit: Int): List<String> {
    val parts = mutableListOf<String>()
    var rest = speakable(answer)
    while (rest.isNotEmpty()) {
        if (rest.length <= limit) { parts += rest; break }
        val room = rest.substring(0, limit)
        val end = room.indices.lastOrNull { room[it] in sentenceEnd && rest[it + 1] == ' ' } ?: room.lastIndexOf(' ').takeIf { it > 0 } ?: (limit - 1)
        parts += rest.substring(0, end + 1).trim()
        rest = rest.substring(end + 1).trim()
    }
    return parts
}

/**
 * The next piece of a streaming answer to speak, from [from]: the first whole sentence (or, past [LONG_CLAUSE]
 * characters, clause; for the very first piece past [FIRST_CLAUSE], so the voice starts sooner) and the offset
 * after it. When the answer is [final], whatever remains. Null when nothing speakable is complete yet.
 */
internal fun nextUtterance(text: String, from: Int, final: Boolean): Pair<String, Int>? {
    if (from >= text.length) return null
    if (final) return speakable(text.substring(from)).takeIf { it.isNotEmpty() }?.let { it to text.length }
    for (i in from until text.length - 1) {
        val c = text[i]
        val boundary = c in sentenceEnd || (c in clauseEnd && i - from >= if (from == 0) FIRST_CLAUSE else LONG_CLAUSE)
        // A full stop must be followed by space, so "3.14" and "e.g." in mid-word are not cut.
        if (boundary && (c == '\n' || text[i + 1].isWhitespace())) {
            val piece = speakable(text.substring(from, i + 1))
            if (piece.any { it.isLetterOrDigit() }) return piece to i + 1
        }
    }
    return null
}

private const val LONG_CLAUSE = 60
private const val FIRST_CLAUSE = 20
