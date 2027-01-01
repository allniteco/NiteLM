package com.allniteco.nitelm.core

/** The two things a question compares, and [about] what: "Compare Rajshahi and Sylhet climate" is Rajshahi and Sylhet, about climate. */
internal data class Sides(val a: String, val b: String, val about: String = "") {
    val both get() = listOf(a, b)
}

private const val VERSUS = """(?:vs\.?|versus|against|and|or|with|to)"""
private val compared = listOf(
    Regex("""(?i)\bcompar(?:e|ing|ison (?:of|between))\s+(.+?)\s+$VERSUS\s+(.+)"""),
    Regex("""(?i)\bdifferences?\s+between\s+(.+?)\s+and\s+(.+)"""),
    Regex("""(?i)^(.+?)\s+(?:vs\.?|versus)\s+(.+)"""),
)
/** "Which is hotter, Rajshahi or Sylhet", "Which city gets more rain: ..." */
private val which = Regex("""(?i)^(?:which|who|what)\b(.+?)[,:]\s*(.+?)\s+or\s+(.+)""")
private val than = Regex("""(?i)^(?:is|are|was|were|does|do|has|have)\s+(.+?)\s+((?:have |get |got |cost )?(?:more|less|fewer|better|worse|\w{2,}er)\b.*?)\s+than\s+(.+)""")
private val topicAfter = Regex("""(?i)\s+(?:in terms of|in|for|on|by|at|during|regarding|when)\s+.+$""")
private val topicBefore = Regex("""^(?:the\s+)?([a-z][a-z ]*?)\s+(?:of|in|between)\s+(.+)$""")
private val filler = Regex("""(?i)\b(?:is|are|was|were|has|have|gets?|does|do|one|the|a|an|city|country)\b""")

/** What [question] compares; null when it compares nothing, or more than two things. */
internal fun sidesIn(question: String): Sides? {
    val text = question.trim().trimEnd('?', '.', '!', ' ')
    // Two sentences: a follow-up with the question before it, or more than a comparison.
    if (Regex("(?i)(?<!\\bvs)[.?!]\\s").containsMatchIn(text)) return null
    var about = ""
    val (left, right) = which.find(text)?.destructured?.let { (what, a, b) -> about = what; a to b }
        ?: than.find(text)?.destructured?.let { (a, what, b) -> about = what; a to b }
        ?: compared.firstNotNullOfOrNull { it.find(text) }?.destructured?.let { (a, b) -> a to b } ?: return null
    var a = left
    topicBefore.find(a)?.destructured?.let { (topic, name) -> about = "$about $topic"; a = name }
    var b = right.removePrefix("the ")
    topicAfter.find(b)?.let { about = "$about ${it.value}"; b = b.removeRange(it.range) }
    // "Sylhet climate" beside "Rajshahi": the plain words past the length of the other name say what is compared.
    val words = b.split(' ')
    val name = words.indices.firstOrNull { it >= a.removePrefix("the ").split(' ').size && words.drop(it).all { w -> w == w.lowercase() } } ?: words.size
    about = (about + " " + words.drop(name).joinToString(" ")).replace(filler, " ").replace(Regex("\\s+"), " ").trim()
    a = a.removePrefix("the ").trim(' ', ',', '"'); b = words.take(name).joinToString(" ").trim(' ', ',', '"')
    if (listOf(a, b).any { it.split(' ').size > 5 || ',' in it || " and " in it || terms(it).isEmpty() } || terms(a).toSet() == terms(b).toSet()) return null
    return Sides(a, b, about)
}

/** Whether [text] speaks of [side], by the words the [other] side does not share. */
internal fun speaksOf(text: String, side: String, other: String): Boolean {
    val own = terms(side).toSet() - terms(other).toSet()
    return terms(text).toSet().containsAll(own.ifEmpty { terms(side).toSet() })
}

// ---------------------------------------------------------------- Answering

/** One side is read and noted at a time: from passages about both, a small model gave one side's figures to the other. */
internal fun askForFacts(side: String, about: String) = "List what these pages say about $side" +
    (if (about.isEmpty()) "" else " ($about)") + ", in at most six short bullets. Only facts the pages give, with numbers, units and dates copied exactly. No introduction and no conclusion."

internal fun askForConclusion(question: String, sides: Sides, factsA: String, factsB: String) = "${sides.a}:\n$factsA\n\n${sides.b}:\n$factsB\n\nQuestion: $question\n" +
    "Answer it in one or two short sentences, using only these facts. Name ${sides.a} and ${sides.b} and give one figure for each, in the same unit. If the facts do not allow a comparison, say so. No list."

/** Another thing whose name starts with [side]'s: "Galaxy S26 Ultra" and "Galaxy S26+" beside "Galaxy S26". */
private fun variant(side: String) = Regex("(?i:" + Regex.escape(side) + ")(?:\\+|\\s\\p{Lu})")

/** The [facts] about [side] itself, one a line: the conclusion is about what was asked, not about its bigger brother. */
internal fun ownFacts(facts: String, side: String) = facts.lines().filterNot { variant(side).containsMatchIn(it) }.joinToString("\n")

private val figure = Regex("""([$€£৳]\s?)?(\d[\d,]*(?:\.\d+)?)(?:\s?(million|billion|trillion|°\s?[CF]|%|\p{L}+))?""")
private val units = setOf("mm", "cm", "m", "km", "metre", "meter", "foot", "feet", "ft", "inch", "mile", "mah", "wh", "kwh", "mwh", "g", "kg", "gb", "tb", "mb", "hour", "minute", "second", "day", "year", "cent", "people", "°c", "°f", "%")

private class Figure(val at: Int, val text: String, val value: Double, val unit: String)
private fun figuresIn(text: String) = figure.findAll(text).mapNotNull { m ->
    val digits = m.groupValues[2].replace(",", "").trimEnd('.')
    val scale = when (m.groupValues[3].lowercase()) { "million" -> 1e6; "billion" -> 1e9; "trillion" -> 1e12; else -> 1.0 }
    val word = m.groupValues[3].lowercase().replace(" ", "")
    val unit = if (m.groupValues[1].isNotEmpty()) m.groupValues[1].trim() else (if (word in units) word else word.removeSuffix("s")).takeIf { it in units }.orEmpty()
    digits.toDoubleOrNull()?.let { Figure(m.range.first, digits, it * scale, unit) }
}.toList()

/**
 * The fact in one [line] the model wrote about a side, or null when it is not one of these pages: it has a number they do
 * not, or measures this side against something else. Against the [other] is for the conclusion, where it is checked; against
 * a third thing, a small model gave one true figure to five towers in turn.
 */
internal fun factIn(line: String, read: String, other: String): String? {
    val fact = line.trim().replace(Regex("""^(?:[-*•]|\d+[.)])\s+"""), "")
    if (terms(fact).size < 2 || fact.endsWith(":")) return null
    if (listOf(more, less, unclear).any { it.containsMatchIn(fact) } &&
        (fact.contains(other, ignoreCase = true) || Regex("(?i)\\bthan\\b").containsMatchIn(fact.replace(amount, "")))) return null
    val there = figuresIn(read).map { it.text }.toSet()
    return fact.takeIf { figuresIn(it).all { f -> f.text in there } }
}

private val more = Regex("""(?i)\b(?:more|higher|larger|bigger|greater|taller|longer|heavier|warmer|hotter|wetter|wider|pricier)\b""")
private val less = Regex("""(?i)\b(?:less|fewer|lower|smaller|shorter|lighter|cooler|colder|cheaper|drier|narrower)\b""")
/** Which way the figures should point depends on what is measured, so these cannot be checked. */
private val unclear = Regex("""(?i)\b(?:faster|slower|better|worse|older|newer|earlier|later|respectively|(?:more|less) (?:affordable|economical|efficient))\b""")
/** "more than 200 metres" is an amount, not a comparison of the two. */
private val amount = Regex("""(?i)\b(?:more|less|fewer|higher|lower|longer|greater) than (?=[$€£৳\d])""")

/**
 * [text] when it agrees with the facts, else null: every figure is one of the side it is given to, and whatever is said to
 * be more or less is so by the figures beside it. What cannot be checked is left out as well; the facts themselves are on screen.
 */
internal fun checkedConclusion(text: String, sides: Sides, factsA: String, factsB: String): String? {
    val said = text.trim().replace(amount, "")
    if (unclear.containsMatchIn(said) || sides.both.any { variant(it).containsMatchIn(said) }) return null
    // The digits of a name ("iPhone 17") are not figures.
    val names = sides.both.mapIndexed { i, name -> i to Regex("(?i)(?<![\\p{L}\\d])" + Regex.escape(name) + "(?![\\p{L}\\d])") }.sortedByDescending { it.second.pattern.length }
    fun unnamed(s: String) = names.fold(s) { rest, (_, name) -> name.replace(rest) { " ".repeat(it.value.length) } }
    val mentions = names.flatMap { (i, name) -> name.findAll(said).map { it.range.first to i } }.sortedBy { it.first }
    if (mentions.map { it.second }.toSet().size < 2) return null
    fun sideAt(at: Int) = mentions.lastOrNull { it.first < at }?.second
    val facts = listOf(factsA, factsB).map { side -> figuresIn(unnamed(side)).map { it.text }.toSet() }
    val figures = figuresIn(unnamed(said)).map { it to sideAt(it.at) }
    if (figures.any { (f, side) -> side == null || f.text !in facts[side] }) return null
    val pair = figures.filterNot { (f, _) -> f.unit.isEmpty() && f.text.length == 4 && f.value in 1900.0..2100.0 }.groupBy { it.first.unit }.values
        .firstNotNullOfOrNull { same -> (0..1).map { side -> same.firstOrNull { it.second == side }?.first?.value }.takeIf { null !in it } }
    for ((words, up) in listOf(more to true, less to false)) for (claim in words.findAll(said)) {
        val subject = sideAt(claim.range.first) ?: return null
        val (own, other) = pair?.let { it[subject]!! to it[1 - subject]!! } ?: return null
        val clause = said.substring(0, claim.range.first).takeLast(25).substringAfterLast('.')
        val denied = Regex("""(?i)\bnot\b|n't\b""").containsMatchIn(clause)
        if (if (denied) (if (up) own > other else own < other) else (if (up) own <= other else own >= other)) return null
    }
    return text.trim()
}
