package com.exosynk.planr.reminder

import com.exosynk.planr.time.TimeText
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters.nextOrSame

/** Where a reminder is found in the list. */
enum class ReminderGroup(val title: String) {
    PINNED("Pinned"),
    OVERDUE("Overdue"),
    TODAY("Today"),
    TOMORROW("Tomorrow"),
    THIS_WEEK("This week"),
    LATER("Later"),
    NO_DATE("No date"),
    DONE("Completed"),
}

/** The list in sections, each in the order of its days; sections with nothing in them are left out. A week ends on Sunday. */
fun reminderSections(reminders: List<Reminder>, now: LocalDateTime, zone: ZoneId): List<Pair<ReminderGroup, List<Reminder>>> {
    // What is for all of a day comes before what has a time on it.
    val byDay = compareBy<Reminder>({ it.dueAt == null }, { it.at(zone)?.toLocalDate() }, { !it.allDay }, { it.dueAt }).thenByDescending { it.createdAt }
    return reminders.groupBy { it.group(now, zone) }.toSortedMap().map { (group, those) ->
        group to if (group == ReminderGroup.DONE) those.sortedByDescending { it.completedAt ?: 0 } else those.sortedWith(byDay)
    }
}

private fun Reminder.at(zone: ZoneId): LocalDateTime? = dueAt?.let { ReminderTime.toLocal(it, zone) }

/** Past its time, or for all of a day that is over. */
fun Reminder.isLate(now: LocalDateTime, zone: ZoneId): Boolean {
    val at = at(zone) ?: return false
    return if (allDay) at.toLocalDate().isBefore(now.toLocalDate()) else at.isBefore(now)
}

private fun Reminder.group(now: LocalDateTime, zone: ZoneId): ReminderGroup {
    val today = now.toLocalDate()
    val day = at(zone)?.toLocalDate()
    return when {
        completed -> ReminderGroup.DONE
        pinned -> ReminderGroup.PINNED
        day == null -> ReminderGroup.NO_DATE
        isLate(now, zone) -> ReminderGroup.OVERDUE
        day == today -> ReminderGroup.TODAY
        day == today.plusDays(1) -> ReminderGroup.TOMORROW
        !day.isAfter(today.with(nextOrSame(DayOfWeek.SUNDAY))) -> ReminderGroup.THIS_WEEK
        else -> ReminderGroup.LATER
    }
}

/** When it is due and how, as far as the name of its [group] doesn't say so: "18:00, weekly", "Monday at 09:00, with alarm". */
fun Reminder.whenText(group: ReminderGroup, t: TimeText, now: LocalDateTime, zone: ZoneId): String {
    val today = now.toLocalDate()
    if (group == ReminderGroup.DONE) return doneText(t, now, zone)
    val at = at(zone) ?: return "Any time"
    val day = at.toLocalDate()
    // Only there the section doesn't say that it is late.
    val say = group == ReminderGroup.PINNED && isLate(now, zone)
    val due = when {
        group == ReminderGroup.TODAY || group == ReminderGroup.TOMORROW -> if (allDay) "All day" else t.time(at.toLocalTime())
        day.isBefore(today) -> t.day(day, today, inSentence = say)
        else -> t.at(at, allDay, now, inSentence = say)
    }
    return listOfNotNull(
        if (say) "Overdue since $due" else due,
        repeatRule.often.takeIf { it.isNotEmpty() },
        "with alarm".takeIf { style == AlertStyle.ALARM },
    ).joinToString(", ")
}

/** "Done today", "Done Wednesday 23 December". */
fun Reminder.doneText(t: TimeText, now: LocalDateTime, zone: ZoneId): String =
    "Done" + (completedAt?.let { " " + t.day(ReminderTime.toLocal(it, zone).toLocalDate(), now.toLocalDate(), inSentence = true) } ?: "")

/** When it is due, where nothing around it says so: "Tomorrow at 18:00". Null without a date. */
fun Reminder.dueText(t: TimeText, now: LocalDateTime, inSentence: Boolean = false): String? =
    at(ZoneId.systemDefault())?.let { t.at(it, allDay, now, inSentence) }
