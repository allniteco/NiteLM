package com.allniteco.nitelm.core

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val asksDate = Regex("""(?i)\b(today|tonight|tomorrow|yesterday|now|current(ly)?|(what|which) (day|date|time|year|month)|this (week|month|year)|how (many days|long) (until|till|since))\b""")
private val asksSum = Regex("""(?i)\b(what('?s| is| are)|calculate|compute|how much|solve|evaluate|work out)\b|=\s*\??$""")
private val sum = Regex("""[-+(]*\d[\d\s+\-*/×÷^().%]*""")
private val percentOf = Regex("""(?i)(\d+(?:\.\d+)?)\s*(?:%|percent)\s+of\s+(\d+(?:\.\d+)?)""")
private val dateLike = Regex("""\d+/\d+/\d+|\d{4}-\d""")

/**
 * What the phone itself knows for certain about [prompt]: the date and time, and the result of a sum. Small models guess
 * both, so NiteLM works them out and gives them to the model.
 */
internal fun toolNotes(prompt: String, now: LocalDateTime = LocalDateTime.now()): List<String> = buildList {
    if (asksDate.containsMatchIn(prompt)) add("It is now " + now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy, HH:mm", Locale.ENGLISH)) + ".")
    calculate(prompt)?.let { add("Calculator: $it") }
}

private fun calculate(prompt: String): String? {
    if (prompt.length > 500) return null
    val text = prompt.replace(Regex("""(?<=\d),(?=\d{3}\b)"""), "")
    if (!asksSum.containsMatchIn(text) && text.any { it.isLetter() }) return null
    percentOf.find(text)?.let { m ->
        val part = BigDecimal(m.groupValues[1]) * BigDecimal(m.groupValues[2]) / BigDecimal(100)
        return "${m.groupValues[1]}% of ${m.groupValues[2]} = ${show(part)}"
    }
    if (dateLike.containsMatchIn(text)) return null
    val found = sum.findAll(text).maxByOrNull { it.value.length } ?: return null
    val expression = found.value.trim()
    // "COVID-19" and "24/7 support" are words, not sums.
    val before = text.getOrNull(found.range.first - 1)
    if (before != null && (before.isLetter() || before == '-')) return null
    if (!Regex("""\d[\s)%]*[-+*/×÷^]""").containsMatchIn(expression) || Regex("""^\d+/\d+$""").matches(expression) &&
        text.substring(found.range.last + 1).any { it.isLetter() }) return null
    val value = try { Sum(expression).value() } catch (_: ArithmeticException) { null } catch (_: NumberFormatException) { null } ?: return null
    return "$expression = ${show(value)}"
}

private fun show(value: BigDecimal): String =
    value.setScale(10, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

/** + - * / ^ % and brackets, with the usual precedence. Anything else is no sum: null. */
private class Sum(text: String) {
    private val s = text.replace(" ", "").replace('×', '*').replace('÷', '/')
    private var at = 0
    private var depth = 0

    fun value(): BigDecimal? = terms()?.takeIf { at == s.length }

    private fun terms(): BigDecimal? {
        if (++depth > 40) return null
        var left = factors() ?: return null
        while (at < s.length && s[at] in "+-") {
            val plus = s[at++] == '+'
            val right = factors() ?: return null
            left = if (plus) left + right else left - right
        }
        depth--
        return left
    }

    private fun factors(): BigDecimal? {
        var left = power() ?: return null
        while (at < s.length && s[at] in "*/") {
            val times = s[at++] == '*'
            val right = power() ?: return null
            left = if (times) left.multiply(right, MathContext.DECIMAL64) else left.divide(right, MathContext.DECIMAL64)
        }
        return left
    }

    private fun power(): BigDecimal? {
        val negative = s.getOrNull(at) == '-'
        if (negative || s.getOrNull(at) == '+') at++
        val base = number() ?: return null
        val value = if (s.getOrNull(at) == '^') {
            at++
            if (++depth > 40) return null
            val exponent = power()?.takeIf { it.abs() <= BigDecimal(1000) } ?: return null
            depth--
            Math.pow(base.toDouble(), exponent.toDouble()).takeIf { it.isFinite() }?.let { BigDecimal(it).round(MathContext.DECIMAL64) } ?: return null
        } else base
        return if (negative) value.negate() else value
    }

    private fun number(): BigDecimal? {
        val value = if (s.getOrNull(at) == '(') {
            at++
            val inner = terms()
            if (inner == null || s.getOrNull(at) != ')') return null
            at++
            inner
        } else {
            val start = at
            while (at < s.length && (s[at].isDigit() || s[at] == '.')) at++
            if (start == at) return null
            BigDecimal(s.substring(start, at))
        }
        if (s.getOrNull(at) != '%') return value
        at++
        return value.divide(BigDecimal(100))
    }
}

private val remember = Regex("""(?is)^\s*(?:please\s+)?remember\s+(?:that\s+|this:?\s+)?(?!when\b|how\b|what\b|the time\b)(.{3,300}?)[.\s]*$""")

/** "Remember that I'm vegetarian" gives "I'm vegetarian"; anything else null. */
internal fun memoryIn(prompt: String): String? = remember.matchEntire(prompt)?.groupValues?.get(1)?.trim()?.takeUnless { it.endsWith("?") }
