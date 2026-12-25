package com.exosynk.planr.today

import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.notes.Note
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.reminder.Repeat
import com.exosynk.planr.time.dayLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

class DayPlanTest {

    private val utc: ZoneId = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 12, 25) // a Friday
    private val now = today.atTime(9, 41)

    private fun due(title: String, at: LocalDateTime, allDay: Boolean = false, zone: ZoneId = utc) =
        Reminder(title = title, dueAt = ReminderTime.toMillis(at, zone), allDay = allDay)

    private fun event(title: String, begin: LocalDateTime, end: LocalDateTime, allDay: Boolean = false) =
        CalendarEvent(1, title, begin, end, allDay, color = 0, calendar = "", location = null)

    private fun plan(
        date: LocalDate = today, now: LocalDateTime = this.now, zone: ZoneId = utc,
        reminders: List<Reminder> = emptyList(), alarms: List<Alarm> = emptyList(), events: List<CalendarEvent> = emptyList(), notes: List<Note> = emptyList(),
    ) = planDay(date, now, reminders, alarms, emptyList(), events, notes, zone)

    private fun names(entries: List<DayEntry>) = entries.map {
        when (it) {
            is DayEntry.Due -> it.of.reminder.title
            is DayEntry.Ring -> it.alarm.label
            is DayEntry.Event -> it.event.title
        }
    }

    private val reminders = listOf(
        due("Call Mum", today.atTime(18, 0)),
        due("Pay electricity bill", today.minusDays(1).atTime(18, 0)),
        due("Credit card due", today.atStartOfDay(), allDay = true),
        due("Send invoice", today.atTime(13, 0)),
    )
    private val wakeUp = Alarm(id = 1, label = "Wake up", hour = 7, daysMask = 0b0011111)
    private val dentist = event("Dentist", today.atTime(10, 30), today.atTime(11, 15))

    // ── The day in order ────────────────────────────────────────────────

    @Test fun allDayFirstThenByTimeWithTheLineAtNow() {
        val p = plan(reminders = reminders, alarms = listOf(wakeUp), events = listOf(dentist))
        assertEquals(listOf("Pay electricity bill"), p.overdue.map { it.title })
        assertEquals(listOf("Credit card due"), names(p.allDay))
        assertEquals(listOf("Wake up", "Dentist", "Send invoice", "Call Mum"), names(p.timed))
        assertEquals(1, p.nowAt)
    }

    @Test fun anotherDayHasNoOverdueAndNoLine() {
        val p = plan(date = today.plusDays(3), reminders = reminders, alarms = listOf(wakeUp), events = listOf(dentist))
        assertTrue(p.overdue.isEmpty())
        assertNull(p.nowAt)
        assertEquals(listOf("Wake up"), names(p.timed))
    }

    @Test fun whatWasDueEarlierTodayStaysInTheDay() {
        val p = plan(reminders = listOf(due("Water plants", today.atTime(8, 0))))
        assertTrue(p.overdue.isEmpty())
        assertEquals(listOf("Water plants"), names(p.timed))
        assertEquals("the line goes below it", 1, p.nowAt)
    }

    @Test fun whatIsDoneStaysWhereItWasButIsNotOverdue() {
        val p = plan(
            reminders = listOf(due("Post", today.atTime(8, 0)).copy(completed = true), due("Rent", today.minusDays(4).atTime(8, 0)).copy(completed = true)),
        )
        assertEquals(listOf("Post"), names(p.timed))
        assertTrue(p.overdue.isEmpty())
    }

    @Test fun theLongestOverdueComesFirst() {
        val p = plan(reminders = listOf(1L, 9, 4).map { due("$it days", today.minusDays(it).atTime(8, 0)) })
        assertEquals(listOf("9 days", "4 days", "1 days"), p.overdue.map { it.title })
    }

    @Test fun notesOfTheDay() {
        val edited = Note(id = 1, title = "Ideas", updatedAt = ReminderTime.toMillis(today.atTime(8, 0), utc))
        val before = Note(id = 2, title = "Old", updatedAt = ReminderTime.toMillis(today.minusDays(1).atTime(23, 59), utc))
        assertEquals(listOf(edited), plan(notes = listOf(edited, before)).notes)
        assertEquals(listOf(before), plan(date = today.minusDays(1), notes = listOf(edited, before)).notes)
    }

    // ── Midnight ────────────────────────────────────────────────────────

    @Test fun aNightShiftIsInBothDaysAtItsTime() {
        val night = event("Night shift", today.minusDays(1).atTime(22, 0), today.atTime(2, 0))
        val before = plan(date = today.minusDays(1), events = listOf(night)).timed.single()
        assertEquals(today.minusDays(1).atTime(22, 0), before.at)
        val after = plan(events = listOf(night), alarms = listOf(wakeUp))
        assertTrue("it doesn't take the whole day", after.allDay.isEmpty())
        assertEquals(listOf("Night shift", "Wake up"), names(after.timed))
        assertEquals(today.atStartOfDay(), after.timed.first().at)
    }

    @Test fun whatEndsAtMidnightIsOver() {
        val party = event("Party", today.minusDays(1).atTime(20, 0), today.atStartOfDay())
        assertTrue(plan(events = listOf(party)).timed.isEmpty())
        assertEquals(listOf("Party"), names(plan(date = today.minusDays(1), events = listOf(party)).timed))
    }

    @Test fun whatGoesOnTheWholeDayIsAllDay() {
        val trip = event("Trip", today.minusDays(1).atTime(18, 0), today.plusDays(2).atTime(9, 0))
        assertEquals(listOf("Trip"), names(plan(events = listOf(trip)).allDay))
        assertEquals(listOf("Trip"), names(plan(date = today.minusDays(1), events = listOf(trip)).timed))
        val leave = event("Parental leave", today.minusDays(90).atStartOfDay(), today.plusDays(1).atStartOfDay(), allDay = true)
        assertEquals(listOf("Parental leave"), names(plan(events = listOf(leave)).allDay))
        assertTrue("its last day was today", plan(date = today.plusDays(1), events = listOf(leave)).allDay.isEmpty())
    }

    // ── When the clocks change ──────────────────────────────────────────

    @Test fun theHourThatDoesNotExist() {
        val berlin = ZoneId.of("Europe/Berlin")
        val night = LocalDate.of(2027, 3, 28) // 02:00 becomes 03:00
        val pills = due("Pills", night.minusDays(3).atTime(2, 30), zone = berlin).copy(repeat = Repeat.DAILY.name)
        val p = plan(date = night, now = night.atTime(1, 0), zone = berlin, reminders = listOf(pills), alarms = listOf(Alarm(label = "Early", hour = 3, daysMask = 0b1111111)))
        assertEquals(listOf("Early", "Pills"), names(p.timed))
        assertEquals("when it really comes", LocalTime.of(3, 30), p.timed.last().at.toLocalTime())
        assertEquals(1, plan(date = night.plusDays(1), now = night.atTime(1, 0), zone = berlin, reminders = listOf(pills)).timed.size)
    }

    @Test fun theHourThatComesTwice() {
        val berlin = ZoneId.of("Europe/Berlin")
        val night = LocalDate.of(2027, 10, 31) // 03:00 becomes 02:00
        val p = plan(
            date = night, now = night.atTime(1, 0), zone = berlin,
            reminders = listOf(due("Pills", night.atTime(2, 30), zone = berlin), due("Bread", night.atTime(7, 0), zone = berlin)),
            events = listOf(event("Flight", night.atTime(4, 0), night.atTime(6, 0))),
        )
        assertEquals(listOf("Pills", "Flight", "Bread"), names(p.timed))
        assertEquals(0, p.nowAt)
    }

    // ── How much is planned ─────────────────────────────────────────────

    @Test fun countsWhatIsStillPlanned() {
        val counts = plannedCounts(
            today, today.plusDays(3), now, reminders + due("Done", today.atTime(8, 0)).copy(completed = true) +
                due("Gym", today.atTime(7, 0)).copy(repeat = Repeat.DAILY.name),
            listOf(wakeUp), emptyList(), listOf(dentist, event("Trip", today.plusDays(1).atTime(9, 0), today.plusDays(2).atTime(9, 0))), utc,
        )
        // All day, alarm, event, two reminders and gym; then the trip and gym; then the same; then the alarm and gym.
        assertEquals(mapOf(today to 6, today.plusDays(1) to 2, today.plusDays(2) to 2, today.plusDays(3) to 2), counts)
    }

    @Test fun aDayInWords() {
        fun say(d: LocalDate, selected: Boolean, planned: Int) = dayLabel(d, today, selected, planned, Locale.UK)
        assertEquals("Friday 25 December, today, selected, 3 planned", say(today, true, 3))
        assertEquals("Saturday 26 December, 1 planned", say(today.plusDays(1), false, 1))
        assertEquals("Sunday 27 December, nothing planned", say(today.plusDays(2), false, 0))
        assertEquals("Friday 1 January 2027, selected, nothing planned", say(today.plusDays(7), true, 0))
    }

    // ── Do today ────────────────────────────────────────────────────────

    private fun moved(r: Reminder) = moveToToday(r, now, utc)

    @Test fun doTodayKeepsTheTimeIfItIsStillToCome() {
        val evening = due("Pay electricity bill", today.minusDays(1).atTime(18, 0)).copy(id = 7, snoozedUntil = 5)
        assertEquals(evening.copy(dueAt = ReminderTime.toMillis(today.atTime(18, 0), utc)), moved(evening))
        val morning = moved(due("Water plants", today.minusDays(1).atTime(8, 0)))!!
        assertEquals(true to today.atStartOfDay(), morning.allDay to ReminderTime.toLocal(morning.dueAt!!, utc))
        val allDay = moved(due("Rent", today.minusDays(3).atStartOfDay(), allDay = true))!!
        assertEquals(true to today.atStartOfDay(), allDay.allDay to ReminderTime.toLocal(allDay.dueAt!!, utc))
    }

    @Test fun doTodayIsOnlyOfferedWhereItMakesSense() {
        val late = due("Late", today.minusDays(1).atTime(18, 0))
        assertNull("it would shift every later one", moved(late.copy(repeat = Repeat.WEEKLY.name)))
        assertNull("XPENC's next sync would move it back", moved(late.copy(externalKey = "xpenc:bill:5")))
        assertNull(moved(Reminder(title = "Some day")))
        assertNull(moved(late.copy(completed = true)))
        assertNull("it is for today already", moved(due("Now", today.atTime(8, 0))))
    }
}
