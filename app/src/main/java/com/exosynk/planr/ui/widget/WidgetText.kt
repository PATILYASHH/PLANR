package com.exosynk.planr.ui.widget

import com.exosynk.planr.alarm.name
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.today.DayEntry
import com.exosynk.planr.today.TodayData
import com.exosynk.planr.today.nextAlarmText
import java.time.LocalDateTime

/** What the small widget says: when, what, and how much is left. */
data class NextUp(val label: String, val title: String, val detail: String)

/** A line of the Today widget. */
data class WidgetRow(val time: String, val title: String)

private const val NO_ALARMS = "No alarms set"
internal const val OVERDUE = "Overdue"

/** What today still asks for: reminders that aren't done, and what hasn't begun yet. */
private fun TodayData.left(now: LocalDateTime): List<DayEntry> = (plan.allDay + plan.timed).filter {
    when (it) {
        is DayEntry.Due -> !it.of.reminder.completed
        is DayEntry.Ring -> it.at.isAfter(now)
        // A holiday is nothing to do.
        is DayEntry.Event -> !it.allDay && it.at.isAfter(now)
    }
}

private val DayEntry.title: String
    get() = when (this) {
        is DayEntry.Due -> of.reminder.title
        is DayEntry.Ring -> alarm.name
        is DayEntry.Event -> event.title
    }

/** The next thing with a time; without one, what is to do at any time today; without that, what is overdue. */
fun nextUp(d: TodayData, now: LocalDateTime, t: TimeText): NextUp {
    val left = d.left(now)
    val next = left.firstOrNull { !it.allDay && it.at.isAfter(now) } ?: left.firstOrNull()
    val alarm = d.nextAlarm?.let { (_, at) -> "next alarm " + t.at(at, false, now, inSentence = true) }
    fun detail(vararg parts: String?) = parts.filterNotNull().joinToString(", ").replaceFirstChar { it.uppercase() }
    return when {
        next != null -> NextUp(
            label = if (next.allDay) "Today" else (if (next.at.isAfter(now)) "Next, " else "Today, ") + t.time(next.at.toLocalTime()),
            title = next.title,
            detail = detail(
                "${left.size - 1} more today".takeIf { left.size > 1 }, "${d.overdue.size} overdue".takeIf { d.overdue.isNotEmpty() },
            ).ifEmpty { "Nothing else today" },
        )
        d.overdue.isNotEmpty() -> NextUp(OVERDUE, d.overdue.first().title, detail("${d.overdue.size - 1} more overdue".takeIf { d.overdue.size > 1 }, alarm))
        else -> NextUp("Today", "Nothing left", detail(alarm).ifEmpty { NO_ALARMS })
    }
}

/** Overdue, then all day, then in the order of the day. Alarms aren't in it: the next one has a line of its own. */
fun todayRows(d: TodayData, now: LocalDateTime, t: TimeText): List<WidgetRow> =
    d.overdue.map { WidgetRow(OVERDUE, it.title) } +
        d.left(now).filter { it !is DayEntry.Ring }.map { WidgetRow(if (it.allDay) "All day" else t.time(it.at.toLocalTime()), it.title) }

fun alarmLine(d: TodayData, now: LocalDateTime, t: TimeText): String = d.nextAlarmText(now, t) ?: NO_ALARMS

/** When the widgets have to be written again: something begins, or the day ends. */
fun changesAt(d: TodayData, now: LocalDateTime): LocalDateTime =
    d.left(now).map { it.at }.filter { it.isAfter(now) }.minOrNull() ?: now.toLocalDate().plusDays(1).atStartOfDay()
