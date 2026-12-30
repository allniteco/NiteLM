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

/** What NiteLM can do besides writing answers. Each is on until the person turns it off. Web search has its own switch, off at first. */
enum class Tool(val label: String, val about: String) {
    Calculator("Calculator and units", "Works out sums and changes units exactly, so the model does not guess"),
    Clock("Date and time", "Tells the model what day and time it is when you ask"),
    Alarms("Timers and alarms", "“Set a timer for 10 minutes”. You tap to start it."),
    Calendar("Calendar", "“Schedule lunch on Friday at noon”. You tap to add it."),
    Drafts("Email and text messages", "Opens an answer as a draft in your own app. You send it."),
}

/**
 * What the phone itself knows for certain about [prompt]: the date and time, the result of a sum, and a measure in another unit. Small models guess
 * both, so NiteLM works them out and gives them to the model. Nothing from the tools in [off].
 */
internal fun toolNotes(prompt: String, now: LocalDateTime = LocalDateTime.now(), off: Set<Tool> = emptySet()): List<String> = buildList {
    if (Tool.Clock !in off && asksDate.containsMatchIn(prompt)) add("It is now " + now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy, HH:mm", Locale.ENGLISH)) + ".")
    if (Tool.Calculator !in off) (convert(prompt) ?: calculate(prompt))?.let { add("Calculator: $it") }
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

/** A unit: what it measures, its names, and how many of the base unit it is. */
private class Measure(val kind: String, val name: String, val size: Double, vararg val also: String)

private val measures = listOf(
    Measure("length", "mm", .001, "millimet(?:er|re)s?"), Measure("length", "cm", .01, "centimet(?:er|re)s?"), Measure("length", "m", 1.0, "met(?:er|re)s?"),
    Measure("length", "km", 1000.0, "kms", "kilomet(?:er|re)s?"), Measure("length", "inches", .0254, "in", "inch"), Measure("length", "feet", .3048, "ft", "foot"),
    Measure("length", "yards", .9144, "yards?", "yds?"), Measure("length", "miles", 1609.344, "mile", "mi"), Measure("length", "nautical miles", 1852.0, "nautical mile"),
    Measure("mass", "mg", 1e-6, "milligrams?"), Measure("mass", "g", .001, "grams?", "gm"), Measure("mass", "kg", 1.0, "kgs", "kilos?", "kilograms?"),
    Measure("mass", "tonnes", 1000.0, "tonne", "metric tons?"), Measure("mass", "ounces", .028349523125, "ounce", "oz"), Measure("mass", "pounds", .45359237, "pound", "lbs?"),
    Measure("mass", "stone", 6.35029318, "stones"),
    Measure("volume", "ml", .001, "millilit(?:er|re)s?"), Measure("volume", "litres", 1.0, "lit(?:er|re)s?", "l"), Measure("volume", "US gallons", 3.785411784, "(?:us )?gallons?", "gal"),
    Measure("volume", "UK gallons", 4.54609, "(?:uk|imperial) gallons?"), Measure("volume", "US cups", .2365882365, "(?:us )?cups?"),
    Measure("volume", "US fluid ounces", .0295735295625, "(?:us )?fluid ounces?", "fl\\.? ?oz"), Measure("volume", "US tablespoons", .01478676478125, "tablespoons?", "tbsp"),
    Measure("volume", "US teaspoons", .00492892159375, "teaspoons?", "tsp"),
    Measure("area", "square metres", 1.0, "(?:square|sq\\.?) ?(?:met(?:er|re)s?|m)", "m2", "m²"), Measure("area", "square feet", .09290304, "(?:square|sq\\.?) ?(?:feet|foot|ft)", "sqft", "ft2", "ft²"),
    Measure("area", "square km", 1e6, "(?:square|sq\\.?) ?(?:kilomet(?:er|re)s?|km)", "km2", "km²"), Measure("area", "square miles", 2589988.110336, "(?:square|sq\\.?) ?(?:miles?|mi)"),
    Measure("area", "acres", 4046.8564224, "acre"), Measure("area", "hectares", 10000.0, "hectare", "ha"),
    Measure("speed", "km/h", 1 / 3.6, "kmh", "kph", "kmph", "(?:kilomet(?:er|re)s?|km) (?:per|an) hour"), Measure("speed", "mph", .44704, "miles? (?:per|an) hour"),
    Measure("speed", "m/s", 1.0, "met(?:er|re)s? per second"), Measure("speed", "knots", 1852 / 3600.0, "knot"),
    Measure("time", "seconds", 1.0, "secs?", "second"), Measure("time", "minutes", 60.0, "mins?", "minute"), Measure("time", "hours", 3600.0, "hours?", "hrs?"),
    Measure("time", "days", 86400.0, "day"), Measure("time", "weeks", 604800.0, "week"),
    Measure("temperature", "°C", 1.0, "degrees? c(?:elsius)?", "celsius", "centigrade", "c"), Measure("temperature", "°F", 1.0, "degrees? f(?:ahrenheit)?", "fahrenheit", "f"),
    Measure("temperature", "K", 1.0, "kelvins?"),
)
private fun names(m: Measure) = (m.also.toList() + Regex.escape(m.name)).joinToString("|")
private val anyUnit = "(" + measures.sortedByDescending { m -> maxOf(m.name.length, m.also.maxOf { it.length }) }.joinToString("|", transform = ::names) + ")(?![\\w²/])"
private const val AMOUNT = """([-−]?\d[\d,]*(?:\.\d+)?|[-−]?\.\d+|\ban?\b|\bone\b)"""
private val into = Regex("(?i)$AMOUNT ?$anyUnit (?:in|to|into|as|equals?|=) (?:how many |an? )?$anyUnit")
private val howMany = Regex("(?i)how (?:many|much) $anyUnit (?:(?:are |is )?(?:there )?(?:in|=|make(?:s)?|equals?)|are|is) $AMOUNT ?$anyUnit")
/** A height as people say it: 5'11", 5 ft 11 in, 5 feet and 11 inches. */
private val feetInches = Regex("""(?i)(\d+) ?(?:'|’|′|ft|feet|foot) ?(?:and )?(\d+(?:\.\d+)?) ?(?:"|”|″|''|inches|inch|in\b)?(?= (?:in|to|into|as|=) )""")
/** The amount is only a part of what is asked: "5 km + 3 km in miles". */
private val partOfMore = Regex("""(?i)(?:[-+*/×÷^=\d.,]|\b(?:and|plus|minus|times|by|per|or))$""")

/** "10 kg in pounds" gives "10 kg = 22.04623 pounds"; null when nothing is to be converted, or not between those units. */
private fun convert(prompt: String): String? {
    if (prompt.length > 200) return null
    val text = prompt.replace(Regex("\\s+"), " ").replace("°", "").let { t -> feetInches.replace(t) { m -> "${show(BigDecimal(m.groupValues[1]) * BigDecimal(12) + BigDecimal(m.groupValues[2]))} inches" } }
    val (amount, from, to) = into.find(text)?.takeUnless { partOfMore.containsMatchIn(text.take(it.range.first).trimEnd()) }?.destructured?.let { (n, a, b) -> Triple(n, a, b) }
        ?: howMany.find(text)?.destructured?.let { (b, n, a) -> Triple(n, a, b) } ?: return null
    fun unit(said: String) = measures.first { Regex("(?i)" + names(it)).matches(said) }
    val a = unit(from); val b = unit(to)
    if (a.kind != b.kind || a === b) return null
    val number = amount.replace(",", "").replace('−', '-').toDoubleOrNull() ?: 1.0
    if (number < 0 && a.kind != "temperature") return null
    val result = if (a.kind != "temperature") number * a.size / b.size else {
        val celsius = when (a.name) { "°C" -> number; "°F" -> (number - 32) / 1.8; else -> number - 273.15 }
        if (celsius < -273.15) return null
        when (b.name) { "°C" -> celsius; "°F" -> celsius * 1.8 + 32; else -> celsius + 273.15 }
    }
    // Seven figures: more would only show how the number is stored.
    return "${show(BigDecimal(number))} ${a.name} = ${BigDecimal(result).round(MathContext(7)).stripTrailingZeros().toPlainString()} ${b.name}"
}

private val remember = Regex("""(?is)^\s*(?:please\s+)?remember\s+(?:that\s+|this:?\s+)?(?!when\b|how\b|what\b|the time\b)(.{3,300}?)[.\s]*$""")

/** "Remember that I'm vegetarian" gives "I'm vegetarian"; anything else null. */
internal fun memoryIn(prompt: String): String? = remember.matchEntire(prompt)?.groupValues?.get(1)?.trim()?.takeUnless { it.endsWith("?") }
