package com.exosynk.planr.today

import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.time.TimeText
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale

/** "Your day", as a routine's notification says it. */
class TodaySummaryTest {

    private val today = LocalDate.of(2026, 12, 25)
    private val now = today.atTime(9, 41)

    private fun due(title: String, at: LocalDateTime) = Reminder(title = title, dueAt = ReminderTime.toMillis(at))

    private fun said(vararg reminders: Reminder, alarm: Pair<Alarm, LocalDateTime>? = null) =
        TodaySummary.text(TodayData(planDay(today, now, reminders.toList(), emptyList(), emptyList(), emptyList(), emptyList()), alarm, emptyList()), now, TimeText(true, Locale.UK))

    @Test
    fun saysOnlyWhatIsPlanned() {
        assertEquals("No reminders due today", said())
        assertEquals("1 reminder today: Call Mum", said(due("Call Mum", today.atTime(18, 0)), due("Post", today.atTime(8, 0)).copy(completed = true)))
        assertEquals(
            "2 reminders today, first: Call Mum\n1 overdue",
            said(due("Post", today.atTime(19, 0)), due("Rent", today.minusDays(3).atTime(9, 0)), due("Call Mum", today.atTime(18, 0))),
        )
    }

    @Test
    fun namesTheNextAlarm() {
        assertEquals("No reminders due today\nNext alarm tomorrow at 07:00, Gym", said(alarm = Alarm(label = "Gym") to today.plusDays(1).atTime(7, 0)))
        assertEquals("No reminders due today\nNext alarm Monday at 07:00", said(alarm = Alarm() to today.plusDays(3).atTime(7, 0)))
    }
}
