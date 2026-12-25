package com.exosynk.planr.today

import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.alarm.AlarmGroup
import com.exosynk.planr.notes.Note
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.reminder.Repeat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Something with a place in the day. */
sealed interface DayEntry {
    /** When it comes on that day. */
    val at: LocalDateTime
    val allDay: Boolean

    data class Due(val of: ReminderOccurrence, override val at: LocalDateTime) : DayEntry {
        override val allDay get() = of.reminder.allDay
    }

    data class Ring(val alarm: Alarm, override val at: LocalDateTime) : DayEntry {
        override val allDay get() = false
    }

    data class Event(val event: CalendarEvent, override val at: LocalDateTime, override val allDay: Boolean) : DayEntry
}

/**
 * One day, as Today shows it.
 *
 * @param overdue only on today: what was due on an earlier day and isn't done, the oldest first.
 * @param nowAt only on today: how many of [timed] have come, so where the line for the time now goes.
 */
data class DayPlan(
    val overdue: List<Reminder>,
    val allDay: List<DayEntry>,
    val timed: List<DayEntry>,
    val nowAt: Int?,
    val notes: List<Note>,
)

fun planDay(
    date: LocalDate,
    now: LocalDateTime,
    reminders: List<Reminder>,
    alarms: List<Alarm>,
    groups: List<AlarmGroup>,
    events: List<CalendarEvent>,
    notes: List<Note>,
    zone: ZoneId = ZoneId.systemDefault(),
): DayPlan {
    val today = now.toLocalDate()
    val (allDay, timed) = entries(date, date, now, reminders, alarms, groups, events, zone).getValue(date).partition { it.allDay }
    return DayPlan(
        overdue = if (date != today) emptyList() else reminders.filter { it.isOverdue(today, zone) }.sortedBy { it.dueAt },
        allDay = allDay,
        timed = timed.sortedBy { it.at },
        nowAt = if (date != today) null else timed.count { !it.at.isAfter(now) },
        notes = CalendarModel.notesByDay(notes, zone)[date].orEmpty(),
    )
}

/** How much is still planned on each day: open reminders, alarms and events. */
fun plannedCounts(
    from: LocalDate,
    to: LocalDate,
    now: LocalDateTime,
    reminders: List<Reminder>,
    alarms: List<Alarm>,
    groups: List<AlarmGroup>,
    events: List<CalendarEvent>,
    zone: ZoneId = ZoneId.systemDefault(),
): Map<LocalDate, Int> = entries(from, to, now, reminders.filterNot { it.completed }, alarms, groups, events, zone).mapValues { it.value.size }

private fun entries(
    from: LocalDate, to: LocalDate, now: LocalDateTime,
    reminders: List<Reminder>, alarms: List<Alarm>, groups: List<AlarmGroup>, events: List<CalendarEvent>, zone: ZoneId,
): Map<LocalDate, List<DayEntry>> {
    // When the clocks go forward, what is set for the hour that is missing comes an hour later.
    fun LocalDateTime.onTheClock() = atZone(zone).toLocalDateTime()
    val due = CalendarModel.reminderDays(reminders, from, to, zone)
    return generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.associateWith { date ->
        events.mapNotNull { it.on(date) } +
            CalendarModel.alarmsOn(date, alarms, groups, now, zone).map { (alarm, time) -> DayEntry.Ring(alarm, date.atTime(time).onTheClock()) } +
            due[date].orEmpty().map { DayEntry.Due(it, it.at.onTheClock()) }
    }
}

/** The part of an event that is on [date]. One that began the day before is there from midnight on. */
private fun CalendarEvent.on(date: LocalDate): DayEntry.Event? {
    if (!isOn(date)) return null
    val midnight = date.atStartOfDay()
    val whole = allDay || (!begin.isAfter(midnight) && !end.isBefore(midnight.plusDays(1)))
    return DayEntry.Event(this, maxOf(begin, midnight), whole)
}

fun Reminder.isOverdue(today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Boolean =
    !completed && dueAt != null && ReminderTime.toLocal(dueAt, zone).toLocalDate().isBefore(today)

/** A day as a screen reader says it: "Friday 25 December, today, selected, 3 planned". */
fun dayLabel(d: LocalDate, today: LocalDate, selected: Boolean, planned: Int, locale: Locale): String = listOfNotNull(
    d.format(DateTimeFormatter.ofPattern(if (d.year == today.year) "EEEE d MMMM" else "EEEE d MMMM yyyy", locale)),
    "today".takeIf { d == today },
    "selected".takeIf { selected },
    if (planned == 0) "nothing planned" else "$planned planned",
).joinToString(", ")

/**
 * [r] for today: at its time if that is still to come, otherwise all day. Null when it shouldn't be
 * offered: a repeating reminder would shift every later one too, and XPENC's next sync would move
 * its own back.
 */
fun moveToToday(r: Reminder, now: LocalDateTime, zone: ZoneId = ZoneId.systemDefault()): Reminder? {
    val today = now.toLocalDate()
    if (!r.isOverdue(today, zone) || r.repeatRule != Repeat.NONE || r.fromXpenc) return null
    val sameTime = today.atTime(ReminderTime.toLocal(r.dueAt!!, zone).toLocalTime())
    return if (!r.allDay && sameTime.isAfter(now)) r.copy(dueAt = ReminderTime.toMillis(sameTime, zone))
    else r.copy(dueAt = ReminderTime.toMillis(today.atStartOfDay(), zone), allDay = true)
}
