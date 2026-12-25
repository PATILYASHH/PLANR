package com.exosynk.planr.ui.widget

import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.today.CalendarEvent
import com.exosynk.planr.today.TodayData
import com.exosynk.planr.today.planDay
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale

/** What the widgets on the home screen say. */
class WidgetTextTest {

    private val today = LocalDate.of(2026, 12, 25) // a Friday
    private val now = today.atTime(9, 41)
    private val t = TimeText(is24Hour = true, Locale.UK)

    private fun due(title: String, at: LocalDateTime, allDay: Boolean = false) = Reminder(title = title, dueAt = ReminderTime.toMillis(at), allDay = allDay)

    private fun event(title: String, begin: LocalDateTime, end: LocalDateTime, allDay: Boolean = false) =
        CalendarEvent(1, title, begin, end, allDay, color = 0, calendar = "", location = null)

    private fun day(
        vararg reminders: Reminder, alarms: List<Alarm> = emptyList(), events: List<CalendarEvent> = emptyList(),
        next: LocalDateTime? = null, now: LocalDateTime = this.now,
    ) = TodayData(planDay(today, now, reminders.toList(), alarms, emptyList(), events, emptyList()), next?.let { Alarm(label = "Gym") to it }, emptyList())

    private val mum = due("Call Mum", today.atTime(18, 0))
    private val bins = due("Put the bins out", today.atTime(21, 30))
    private val rent = due("Pay the rent", today.minusDays(2).atTime(9, 0))
    private val monday = today.plusDays(3).atTime(7, 0)

    private fun next(d: TodayData, now: LocalDateTime = this.now) = nextUp(d, now, t)

    // ── Next up ─────────────────────────────────────────────────────────

    @Test fun whatComesNextAndHowMuchIsLeft() {
        assertEquals(NextUp("Next, 18:00", "Call Mum", "1 more today"), next(day(bins, mum)))
        assertEquals(NextUp("Next, 18:00", "Call Mum", "Nothing else today"), next(day(mum)))
        assertEquals("Next, 6:00 PM", nextUp(day(mum), now, TimeText(is24Hour = false, Locale.US)).label)
    }

    @Test fun nothingLeftSaysWhenTheNextAlarmIs() {
        assertEquals(NextUp("Today", "Nothing left", "Next alarm Monday at 07:00"), next(day(next = monday)))
        assertEquals(NextUp("Today", "Nothing left", "Next alarm tomorrow at 07:00"), next(day(mum.copy(completed = true), next = today.plusDays(1).atTime(7, 0))))
        assertEquals(NextUp("Today", "Nothing left", "No alarms set"), next(day()))
    }

    @Test fun overdueIsCountedAndComesUpWhenNothingElseDoes() {
        assertEquals("1 more today, 1 overdue", next(day(rent, mum, bins)).detail)
        assertEquals("1 overdue", next(day(rent, mum)).detail)
        assertEquals(NextUp("Overdue", "Pay the rent", "Next alarm Monday at 07:00"), next(day(rent, next = monday)))
        val older = due("Renew the pass", today.minusDays(9).atTime(9, 0))
        assertEquals(NextUp("Overdue", "Renew the pass", "1 more overdue, next alarm Monday at 07:00"), next(day(rent, older, next = monday)))
    }

    @Test fun whatTheDayStillAsksForComesUpAfterWhatHasATime() {
        val milk = due("Buy milk", today.atStartOfDay(), allDay = true)
        val post = due("Post the parcel", today.atTime(9, 0))
        assertEquals(NextUp("Next, 18:00", "Call Mum", "2 more today"), next(day(milk, post, mum)))
        val evening = today.atTime(20, 0)
        assertEquals(NextUp("Today", "Buy milk", "2 more today"), next(day(milk, post, mum, now = evening), evening))
        assertEquals("one that is late says when it was due", NextUp("Today, 09:00", "Post the parcel", "Nothing else today"), next(day(post)))
    }

    @Test fun alarmsAndEventsAreInTheDayUntilTheyHaveBegun() {
        val sleep = Alarm(id = 1, hour = 22, minute = 30, daysMask = 0b1111111)
        val woke = Alarm(id = 2, label = "Wake up", hour = 7, daysMask = 0b1111111)
        val dentist = event("Dentist", today.atTime(10, 30), today.atTime(11, 15))
        val holiday = event("Christmas Day", today.atStartOfDay(), today.plusDays(1).atStartOfDay(), allDay = true)
        val d = { at: LocalDateTime -> day(alarms = listOf(sleep, woke), events = listOf(dentist, holiday), now = at) }
        assertEquals(NextUp("Next, 10:30", "Dentist", "1 more today"), next(d(now)))
        val later = today.atTime(10, 45)
        assertEquals(NextUp("Next, 22:30", "Alarm", "Nothing else today"), next(d(later), later))
        val night = today.atTime(23, 0)
        assertEquals("a holiday is nothing to do", "Nothing left", next(d(night), night).title)
    }

    // ── The list on the Today widget ────────────────────────────────────

    @Test fun theListIsInTheOrderOfTheTodayTab() {
        val milk = due("Buy milk", today.atStartOfDay(), allDay = true)
        val dentist = event("Dentist", today.atTime(10, 30), today.atTime(11, 15))
        val gym = Alarm(id = 1, label = "Gym", hour = 17, daysMask = 0b1111111)
        val d = day(mum, milk, rent, bins.copy(completed = true), alarms = listOf(gym), events = listOf(dentist))
        assertEquals(
            listOf(WidgetRow("Overdue", "Pay the rent"), WidgetRow("All day", "Buy milk"), WidgetRow("10:30", "Dentist"), WidgetRow("18:00", "Call Mum")),
            todayRows(d, now, t),
        )
    }

    @Test fun theNextAlarmHasALineOfItsOwn() {
        assertEquals("Next alarm Monday at 07:00, Gym", alarmLine(day(next = monday), now, t))
        assertEquals("Next alarm today at 22:30", alarmLine(day().copy(nextAlarm = Alarm(label = "") to today.atTime(22, 30)), now, t))
        assertEquals("No alarms set", alarmLine(day(), now, t))
    }

    // ── When to look again ──────────────────────────────────────────────

    @Test fun itIsReadAgainWhenTheNextThingBeginsOrTheDayEnds() {
        assertEquals(today.atTime(18, 0), changesAt(day(mum, bins), now))
        assertEquals(today.plusDays(1).atStartOfDay(), changesAt(day(rent), now))
        assertEquals("a second is enough to be past it", today.atTime(21, 30), changesAt(day(mum, bins, now = today.atTime(18, 0)), today.atTime(18, 0)))
    }
}
