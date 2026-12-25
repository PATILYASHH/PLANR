package com.exosynk.planr.today

import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.reminder.Reminder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

/** "Your day", as a routine's notification says it. */
class TodaySummaryTest {

    private val today = LocalDate.of(2026, 12, 25)
    private fun day(
        due: List<Reminder> = emptyList(),
        overdue: List<Reminder> = emptyList(),
        alarm: Pair<Alarm, LocalDateTime>? = null,
    ) = TodayData(alarm, due, overdue, pinnedNotes = 0, activeRoutines = emptyList())

    @Test
    fun saysOnlyWhatIsPlanned() {
        assertEquals("No reminders due today", TodaySummary.text(day(), today))
        assertEquals(
            "2 reminders today, first: Call Mum\n1 overdue",
            TodaySummary.text(day(listOf(Reminder(1, "Call Mum"), Reminder(2, "Post")), listOf(Reminder(3, "Rent"))), today),
        )
    }

    @Test
    fun namesTheNextAlarm() {
        val text = TodaySummary.text(day(alarm = Alarm(label = "Gym") to today.plusDays(1).atTime(7, 0)), today)
        assertEquals("(Gym)", text.lines().last().substringAfterLast(" "))
        assertFalse(text, text.contains("Level") || text.contains("Off-Grid"))
    }
}
