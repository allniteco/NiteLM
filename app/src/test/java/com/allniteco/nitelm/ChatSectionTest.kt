package com.allniteco.nitelm

import com.allniteco.nitelm.core.Conversation
import com.allniteco.nitelm.ui.chatSection
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class ChatSectionTest {
    private val dhaka = ZoneId.of("Asia/Dhaka")
    private val today = LocalDate.of(2027, 1, 1)
    private fun section(at: LocalDateTime, pinned: Boolean = false, zone: ZoneId = dhaka) =
        chatSection(Conversation(pinned = pinned, updatedAt = at.atZone(dhaka).toInstant().toEpochMilli()), today, zone)

    @Test fun chatsAreGroupedByCalendarDayNotByHours() {
        assertEquals("Today", section(LocalDateTime.of(2027, 1, 1, 0, 0)))
        assertEquals("Yesterday", section(LocalDateTime.of(2026, 12, 31, 23, 59)))
        assertEquals("Yesterday", section(LocalDateTime.of(2026, 12, 31, 0, 0)))
        assertEquals("Earlier", section(LocalDateTime.of(2026, 12, 30, 23, 59)))
        assertEquals("Earlier", section(LocalDateTime.of(2020, 1, 1, 12, 0)))
    }

    @Test fun theDayIsTheOneWhereThePhoneIs() =
        assertEquals("Yesterday", section(LocalDateTime.of(2027, 1, 1, 3, 0), zone = ZoneId.of("UTC")))

    @Test fun aChatFromBeforeTheClockWasSetBackCountsAsToday() =
        assertEquals("Today", section(LocalDateTime.of(2027, 1, 3, 9, 0)))

    @Test fun pinnedChatsStayTogetherWhateverTheirDay() =
        assertEquals("Pinned", section(LocalDateTime.of(2020, 1, 1, 12, 0), pinned = true))
}
