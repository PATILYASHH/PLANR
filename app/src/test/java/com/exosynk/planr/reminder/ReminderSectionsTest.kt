package com.exosynk.planr.reminder

import com.exosynk.planr.time.TimeText
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

class ReminderSectionsTest {

    private val zone = ZoneId.of("Asia/Kolkata")
    private val friday = LocalDate.of(2026, 12, 25)
    private val now = friday.atTime(9, 41)

    private fun reminder(title: String, at: LocalDateTime?, allDay: Boolean = false) =
        Reminder(title = title, dueAt = at?.let { ReminderTime.toMillis(it, zone) }, allDay = allDay, createdAt = 0)

    private fun sections(vararg r: Reminder, now: LocalDateTime = this.now) =
        reminderSections(r.toList(), now, zone).map { (group, those) -> group.title to those.map { it.title } }

    @Test fun eachOneIsWhereItsDayPutsIt() = assertEquals(
        listOf(
            "Overdue" to listOf("Wednesday", "Eight o'clock"),
            "Today" to listOf("All of today", "One", "Six"),
            "Tomorrow" to listOf("Saturday"),
            "This week" to listOf("Sunday"),
            "Later" to listOf("Monday", "Next year"),
            "No date" to listOf("Some day"),
        ),
        sections(
            reminder("Six", friday.atTime(18, 0)), reminder("One", friday.atTime(13, 0)), reminder("Eight o'clock", friday.atTime(8, 0)),
            // What time an all-day one was saved with doesn't matter.
            reminder("All of today", friday.atTime(23, 0), allDay = true),
            reminder("Next year", friday.plusDays(200).atTime(8, 0)), reminder("Monday", friday.plusDays(3).atTime(8, 0)),
            reminder("Sunday", friday.plusDays(2).atTime(8, 0)), reminder("Saturday", friday.plusDays(1).atTime(8, 0)),
            reminder("Some day", null), reminder("Wednesday", friday.minusDays(2).atTime(18, 0)),
        ),
    )

    @Test fun theWeekEndsOnSunday() {
        val sunday = friday.plusDays(2).atTime(12, 0)
        assertEquals(
            listOf("Tomorrow" to listOf("Monday"), "Later" to listOf("Tuesday")),
            sections(reminder("Monday", sunday.plusDays(1)), reminder("Tuesday", sunday.plusDays(2)), now = sunday),
        )
        val monday = sunday.plusDays(1)
        assertEquals(
            listOf("This week" to listOf("Wednesday", "Sunday"), "Later" to listOf("Next Monday")),
            sections(reminder("Wednesday", monday.plusDays(2)), reminder("Sunday", monday.plusDays(6)), reminder("Next Monday", monday.plusDays(7)), now = monday),
        )
    }

    @Test fun pinnedOnesAreOnlyAtTheTop() = assertEquals(
        listOf("Pinned" to listOf("Late", "Six", "Some day"), "Overdue" to listOf("Late too")),
        sections(
            reminder("Some day", null).copy(pinned = true), reminder("Six", friday.atTime(18, 0)).copy(pinned = true),
            reminder("Late", friday.minusDays(1).atTime(8, 0)).copy(pinned = true), reminder("Late too", friday.minusDays(1).atTime(8, 0)),
        ),
    )

    @Test fun completedOnesComeLastTheNewestFirst() = assertEquals(
        listOf("No date" to listOf("Open"), "Completed" to listOf("Just now", "Before", "Long ago")),
        sections(
            reminder("Before", friday.atTime(8, 0)).copy(completed = true, completedAt = 20),
            // Also when it is pinned: it is done.
            reminder("Just now", null).copy(completed = true, completedAt = 30, pinned = true),
            reminder("Long ago", friday.atTime(18, 0)).copy(completed = true, completedAt = null),
            reminder("Open", null),
        ),
    )

    @Test fun undatedOnesTheNewestFirst() = assertEquals(
        listOf("No date" to listOf("New", "Old")),
        sections(reminder("Old", null).copy(createdAt = 1), reminder("New", null).copy(createdAt = 2)),
    )

    @Test fun nothingAtAll() = assertEquals(emptyList<Any>(), sections())

    // ── When, in words ──────────────────────────────────────────────────

    private fun said(r: Reminder) = reminderSections(listOf(r), now, zone).single().let { (group, _) -> r.whenText(group, TimeText(true, Locale.UK), now, zone) }

    @Test fun saysWhatItsSectionDoesNot() {
        assertEquals("13:00", said(reminder("", friday.atTime(13, 0))))
        assertEquals("18:00, weekly", said(reminder("", friday.atTime(18, 0)).copy(repeat = Repeat.WEEKLY.name)))
        assertEquals("All day", said(reminder("", friday.plusDays(1).atStartOfDay(), allDay = true)))
        assertEquals("Yesterday", said(reminder("", friday.minusDays(1).atTime(18, 0))))
        assertEquals("Wednesday 23 December, weekly", said(reminder("", friday.minusDays(2).atTime(18, 0)).copy(repeat = Repeat.WEEKLY.name)))
        assertEquals("Today at 08:00", said(reminder("", friday.atTime(8, 0))))
        assertEquals("Sunday at 10:00", said(reminder("", friday.plusDays(2).atTime(10, 0))))
        assertEquals("Monday at 09:00, with alarm", said(reminder("", friday.plusDays(3).atTime(9, 0)).copy(alertStyle = AlertStyle.ALARM.name)))
        assertEquals("Any time", said(reminder("", null)))
        // Without a date nothing rings, whatever it was set to before.
        assertEquals("Any time", said(reminder("", null).copy(alertStyle = AlertStyle.ALARM.name, repeat = Repeat.DAILY.name)))
    }

    @Test fun pinnedAndCompletedOnesSayMore() {
        assertEquals("Today at 18:00", said(reminder("", friday.atTime(18, 0)).copy(pinned = true)))
        assertEquals("Overdue since yesterday", said(reminder("", friday.minusDays(1).atTime(18, 0)).copy(pinned = true)))
        val done = reminder("", friday.atTime(18, 0)).copy(completed = true, repeat = Repeat.DAILY.name)
        assertEquals("Done today", said(done.copy(completedAt = ReminderTime.toMillis(friday.atTime(8, 0), zone))))
        assertEquals("Done Wednesday 23 December", said(done.copy(completedAt = ReminderTime.toMillis(friday.minusDays(2).atTime(8, 0), zone))))
        assertEquals("Done", said(done))
    }
}
