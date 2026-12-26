package com.allniteco.nitelm

import com.allniteco.nitelm.core.PhoneAction
import com.allniteco.nitelm.core.PhoneAction.*
import com.allniteco.nitelm.core.phoneAction
import com.allniteco.nitelm.core.phoneAnswer
import java.time.LocalDateTime
import org.junit.Assert.*
import org.junit.Test

class PhoneActionTest {
    private val now = LocalDateTime.of(2026, 12, 26, 15, 30) // a Saturday
    private fun at(day: Int, hour: Int, minute: Int = 0) = LocalDateTime.of(2026, 12, day, hour, minute)
    private fun check(vararg cases: Pair<String, PhoneAction?>) = cases.forEach { (ask, expected) -> assertEquals(ask, expected, phoneAction(ask, now)) }

    @Test fun timers() = check(
        "Set a timer for 10 minutes" to Timer(600, ""),
        "set a 5 minute timer please" to Timer(300, ""),
        "Start a 1 hour and 30 minutes timer" to Timer(5400, ""),
        "timer for an hour" to Timer(3600, ""),
        "Set a timer for 12 min for the pasta" to Timer(720, "The pasta"),
        "Remind me in 20 minutes to check the oven" to Timer(1200, "Check the oven"),
        "remind me to check the oven in half an hour." to Timer(1800, "Check the oven"),
    )

    @Test fun alarms() = check(
        "Set an alarm for 7 am" to Alarm(at(27, 7), ""),
        "Wake me up at 6:45" to Alarm(at(27, 6, 45), ""),
        "Please set an alarm for 18:20" to Alarm(at(26, 18, 20), ""),
        // Without am or pm, the next time the clock shows it.
        "set an alarm for 4" to Alarm(at(26, 16), ""),
        "set an alarm for 7:30 tomorrow morning" to Alarm(at(27, 7, 30), ""),
        "Remind me to call mum at 5pm" to Alarm(at(26, 17), "Call mum"),
        "remind me at 9 tonight to take the bins out" to Alarm(at(26, 21), "Take the bins out"),
        "set an alarm for noon" to Alarm(at(27, 12), ""),
    )

    @Test fun eventsForLaterDays() = check(
        "Remind me on Friday at 3 pm to send the report" to Event(LocalDateTime.of(2027, 1, 1, 15, 0), "Send the report"),
        "Add dinner with Sam to my calendar tomorrow at 7 pm" to Event(at(27, 19), "Dinner with Sam"),
        "Schedule a dentist visit on 30 December at 10:15" to Event(at(30, 10, 15), "Dentist visit"),
        "schedule team lunch for January 5 at noon" to Event(LocalDateTime.of(2027, 1, 5, 12, 0), "Team lunch"),
        "Remind me tomorrow to water the plants" to Alarm(at(27, 9), "Water the plants"),
        // Android's alarms only reach a day ahead.
        "Set an alarm for Monday at 6 am" to Event(at(28, 6), "Alarm"),
    )

    @Test fun ordinaryQuestionsAreLeftToTheModel() = check(
        "How do I set an alarm on Android?" to null,
        "Write a story about an alarm at 7 am" to null,
        "What is a timer?" to null,
        "Remind me what photosynthesis is" to null,
        "Remind me to breathe" to null,
        "Schedule chapter 5" to null,
        "set an alarm for 27:00" to null,
        "Schedule lunch on 31 February at 2 pm" to null,
        "Set a timer for 0 minutes" to null,
        "Create a study schedule for tomorrow with maths at 5 pm and physics at 6 pm, then explain why" to null,
    )

    @Test fun theAnswerSaysExactlyWhatWillBeSet() {
        assertEquals("Here’s a timer for 1 hour 30 minutes. Tap the button below to start it.", phoneAnswer("Start a 1 hour and 30 minutes timer", now))
        assertEquals("Here’s an alarm for tomorrow at 7:00 AM. Tap the button below to set it.", phoneAnswer("Set an alarm for 7 am", now))
        assertEquals("Here’s “Call mum” for today at 5:00 PM. Tap the button below to set it.", phoneAnswer("Remind me to call mum at 5pm", now))
        assertEquals("Here’s “Team lunch” for Tuesday, 5 January at 12:00 PM. Tap the button below to add it to your calendar.",
            phoneAnswer("schedule team lunch for January 5 at noon", now))
        assertNull(phoneAnswer("Hello", now))
    }
}
