package com.allniteco.nitelm.core

import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.Month
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** Something the phone's own Clock or Calendar app can do. NiteLM only prepares it; the person taps to set it. */
internal sealed interface PhoneAction {
    val title: String
    val tool get() = if (this is Event) Tool.Calendar else Tool.Alarms
    data class Timer(val seconds: Int, override val title: String) : PhoneAction
    data class Alarm(val at: LocalDateTime, override val title: String) : PhoneAction
    data class Event(val at: LocalDateTime, override val title: String) : PhoneAction
}

private const val SPAN = """(?:half an|an?|\d{1,3})\s*(?:hours?|hrs?|h|minutes?|mins?|seconds?|secs?)"""
private const val LENGTH = """$SPAN(?:(?:\s+and)?\s*$SPAN)?"""
private const val PART = """(?:(?:in the\s+)?(?:morning|afternoon|evening|night)|at night)"""
private const val MONTHS = "january|february|march|april|may|june|july|august|september|october|november|december|jan|feb|mar|apr|jun|jul|aug|sept?|oct|nov|dec"
private const val DAY = """(?:(?:on|for|this|next)\s+)*(?:today|tonight|tomorrow|mondays?|tuesday|wednesday|thursday|friday|saturday|sunday|""" +
    """(?:the\s+)?\d{1,2}(?:st|nd|rd|th)?\s+(?:of\s+)?(?:$MONTHS)|(?:$MONTHS)\s+\d{1,2}(?:st|nd|rd|th)?)"""
private const val CLOCK = """(?:(?:at|for|by)\s+)*(?:\d{1,2}(?:[:.]\d{2})?\s*(?:[ap]\.?m\b\.?|o['’]?clock)?|noon|midday|midnight)"""
private const val WHEN = """(?:$DAY(?:\s+$PART)?(?:,?\s+$CLOCK)?(?:\s+$PART)?|$CLOCK(?:\s+$PART)?(?:\s+$DAY(?:\s+$PART)?)?)"""

private fun whole(pattern: String) = Regex("(?i)$pattern")
private val polite = Regex("""(?i)^(?:(?:hey|ok|okay)\s+)?(?:nitelm,?\s+)?(?:(?:can|could|would|will) you\s+)?(?:please\s+)?|[\s,]+please[\s.!?]*$|[\s.!?]+$""")
private val timers = listOf(
    whole("""(?:(?:set|start|create)\s+)?(?:an?\s+|the\s+)?timer\s+(?:for|of)\s+($LENGTH)(?:\s+(?:for|to|called)\s+(.+))?"""),
    whole("""(?:(?:set|start|create)\s+)?(?:an?\s+|the\s+)??($LENGTH)[\s-]+timer(?:\s+(?:for|to|called)\s+(.+))?"""),
    whole("""remind me in\s+($LENGTH)\s+(?:to|about|that)\s+(.+)"""),
)
private val timerLast = whole("""remind me (?:to|about|that)\s+(.+?)\s+in\s+($LENGTH)""")
private val alarms = whole("""(?:set|create|add)\s+(?:an?\s+|my\s+)?alarm\s+($WHEN)(?:\s+(?:to|called)\s+(.+))?""")
private val wake = whole("""wake me(?: up)?\s+($WHEN)""")
private val reminder = whole("""remind me\s+($WHEN)\s+(?:to|about|that)\s+(.+)""")
private val events = listOf(
    whole("""remind me (?:to|about|that)\s+(.+?)\s+($WHEN)"""),
    whole("""(?:add|put|schedule|create)\s+(.+?)\s+(?:to|on|in)\s+(?:my\s+|the\s+)?calendar\s+($WHEN)"""),
    whole("""(?:add|put|schedule|create)\s+(.+?)\s+($WHEN)\s+(?:to|on|in)\s+(?:my\s+|the\s+)?calendar"""),
    whole("""schedule\s+(.+?)\s+($WHEN)"""),
)

/** The alarm, timer or calendar event that [prompt] plainly asks for; null for anything else, which the model answers. English only. */
internal fun phoneAction(prompt: String, now: LocalDateTime = LocalDateTime.now()): PhoneAction? {
    if (prompt.length > 200 || '\n' in prompt.trim()) return null
    val text = prompt.trim().replace(polite, "").replace(Regex("\\s+"), " ")
    fun titled(words: String) = words.trim().replace(Regex("(?i)^(?:an?|the)\\s+(?=\\S+\\s)|^my\\s+"), "").ifEmpty { words }.replaceFirstChar { it.uppercase() }.take(100)
    fun said(words: String) = words.trim().replaceFirstChar { it.uppercase() }.take(100)

    val timer = timers.firstNotNullOfOrNull { it.matchEntire(text) }?.let { it.groupValues[1] to it.groupValues[2] }
        ?: timerLast.matchEntire(text)?.let { it.groupValues[2] to it.groupValues[1] }
    if (timer != null) return seconds(timer.first).takeIf { it in 1..86_400 }?.let { PhoneAction.Timer(it, said(timer.second)) }

    /** Android's alarms ring at the next such time; anything later belongs in the calendar. */
    fun ring(at: LocalDateTime?, title: String) = at?.let { if (it <= now.plusDays(1)) PhoneAction.Alarm(it, title) else PhoneAction.Event(it, title.ifEmpty { "Alarm" }) }
    alarms.matchEntire(text)?.let { return ring(moment(it.groupValues[1], now), said(it.groupValues[2])) }
    wake.matchEntire(text)?.let { return ring(moment(it.groupValues[1], now, morning = true), "") }
    reminder.matchEntire(text)?.let { return if (vague(it.groupValues[1])) null else ring(moment(it.groupValues[1], now), said(it.groupValues[2])) }
    events.forEachIndexed { i, pattern ->
        val (what, time) = pattern.matchEntire(text)?.destructured ?: return@forEachIndexed
        if (vague(time)) return null
        val at = moment(time, now)
        return if (i == 0) ring(at, said(what)) else at?.let { PhoneAction.Event(it, titled(what)) }
    }
    return null
}

/** "Schedule chapter 5": a number alone is not a time. */
private fun vague(time: String) = time.trim().all { it.isDigit() || it == '.' }

private fun seconds(length: String): Int = whole("""(half an|an?|\d{1,3})\s*([hms])""").findAll(length).sumOf { m ->
    val unit = when (m.groupValues[2].lowercase()) { "h" -> 3600; "m" -> 60; else -> 1 }
    when (val n = m.groupValues[1].lowercase()) { "half an" -> unit / 2; "a", "an" -> unit; else -> n.toInt() * unit }
}

private val clock = whole("""\b(\d{1,2})(?:[:.](\d{2}))?\s*(?:([ap])\.?m\b\.?)?""")
private val dated = whole("""(\d{1,2})(?:st|nd|rd|th)?\s+(?:of\s+)?($MONTHS)\b|\b($MONTHS)\s+(\d{1,2})(?:st|nd|rd|th)?\b""")

private fun moment(words: String, now: LocalDateTime, morning: Boolean = false): LocalDateTime? = try {
    val text = words.lowercase()
    val date = dated.find(text)
    val weekday = DayOfWeek.entries.firstOrNull { it.name.lowercase() in text }
    val day: LocalDate? = when {
        date != null -> {
            val (d1, m1, m2, d2) = date.destructured
            val month = Month.entries.first { it.name.lowercase().startsWith((m1 + m2).take(3)) }
            LocalDate.of(now.year, month, (d1 + d2).toInt()).let { if (it < now.toLocalDate()) it.plusYears(1) else it }
        }
        "tomorrow" in text -> now.toLocalDate().plusDays(1)
        "today" in text || "tonight" in text -> now.toLocalDate()
        weekday != null -> now.toLocalDate().with(TemporalAdjusters.next(weekday))
        else -> null
    }
    val rest = if (date == null) text else text.removeRange(date.range)
    val am = morning || "morning" in text
    val pm = listOf("afternoon", "evening", "night").any { it in text.replace("midnight", "") }
    val time = clock.find(rest)
    val (hour, minute) = when {
        "noon" in rest.replace("afternoon", "") || "midday" in rest -> 12 to 0
        "midnight" in rest -> 0 to 0
        time != null -> time.groupValues[1].toInt() to (time.groupValues[2].toIntOrNull() ?: 0)
        "evening" in rest || "night" in rest -> 20 to 0
        "afternoon" in rest -> 14 to 0
        else -> 9 to 0
    }
    val half = time?.groupValues?.get(3).orEmpty()
    fun next(at: LocalTime) = now.toLocalDate().atTime(at).let { if (it > now) it else it.plusDays(1) }
    val plain = time != null && half.isEmpty() && hour in 1..12 && !time.groupValues[0].startsWith("0")
    when {
        half.isNotEmpty() && hour !in 1..12 -> null
        // No am or pm said: the part of the day decides, then what is usual, then whichever comes first.
        plain && !am && !pm && day == null -> listOf(hour % 12, hour % 12 + 12).minOf { next(LocalTime.of(it, minute)) }
        else -> {
            val h = when {
                half == "a" || plain && am -> hour % 12
                half == "p" || plain && pm -> hour % 12 + 12
                plain -> if (hour in 7..11) hour else hour % 12 + 12
                else -> hour
            }
            val at = LocalTime.of(h, minute)
            if (day == null) next(at) else day.atTime(at).takeIf { it > now }
        }
    }
} catch (_: DateTimeException) { null }

private fun spoken(seconds: Int): String = listOf(seconds / 3600 to "hour", seconds / 60 % 60 to "minute", seconds % 60 to "second")
    .filter { it.first > 0 }.joinToString(" ") { (n, unit) -> if (n == 1) "1 $unit" else "$n ${unit}s" }

internal fun PhoneAction.whenText(now: LocalDateTime = LocalDateTime.now()): String = when (this) {
    is PhoneAction.Timer -> spoken(seconds)
    is PhoneAction.Alarm -> day(at, now)
    is PhoneAction.Event -> day(at, now)
}

private fun day(at: LocalDateTime, now: LocalDateTime) = when (at.toLocalDate()) {
    now.toLocalDate() -> "today"
    now.toLocalDate().plusDays(1) -> "tomorrow"
    else -> at.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH))
} + " at " + at.format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)).uppercase()

/** What NiteLM says beside the button. Never that it is done: nothing is set until the person taps. With the tool [off], that is said: the model would claim to have set it. */
internal fun phoneAnswer(prompt: String, now: LocalDateTime = LocalDateTime.now(), off: Set<Tool> = emptySet()): String? = phoneAction(prompt, now)?.let { action ->
    if (action.tool in off) return "${action.tool.label} ${if (action.tool == Tool.Alarms) "are" else "is"} turned off. You can turn ${if (action.tool == Tool.Alarms) "them" else "it"} on in Settings, under Plugins."
    val what = if (action.title.isEmpty() || action.title == "Alarm") (if (action is PhoneAction.Timer) "a timer" else "an alarm") else "“${action.title}”"
    val tap = when (action) { is PhoneAction.Timer -> "start it"; is PhoneAction.Alarm -> "set it"; is PhoneAction.Event -> "add it to your calendar" }
    "Here’s $what for ${action.whenText(now)}. Tap the button below to $tap."
}
