package com.exosynk.planr.today

import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.alarm.Alarms
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.routine.RoutineEngine
import com.exosynk.planr.time.TimeText
import java.time.LocalDateTime

/** One snapshot of the day across every module. */
data class TodayData(
    /** Today, as the Today tab has it. */
    val plan: DayPlan,
    val nextAlarm: Pair<Alarm, LocalDateTime>?,
    val activeRoutines: List<String>,
) {
    /** Not done yet and due today, those for all of the day first. */
    val dueToday: List<Reminder>
        get() = (plan.allDay + plan.timed).filterIsInstance<DayEntry.Due>().map { it.of.reminder }.filterNot { it.completed }

    /** Not done yet and due before today, the oldest first. */
    val overdue: List<Reminder> get() = plan.overdue
}

object TodaySummary {

    suspend fun load(now: LocalDateTime = LocalDateTime.now()): TodayData {
        val app = PlanrApp.instance
        val today = now.toLocalDate()
        val alarms = app.db.alarmDao().getAll()
        val groups = app.db.alarmGroupDao().getAll()
        val events = if (app.settings.current.deviceCalendar) DeviceCalendar.events(app, today, today) else emptyList()
        val active = RoutineEngine.activeIds(app)
        return TodayData(
            plan = planDay(today, now, app.db.reminderDao().getAll(), alarms, groups, events, notes = emptyList()),
            nextAlarm = Alarms.nextOf(alarms, groups, now),
            activeRoutines = app.db.routineDao().getAll().filter { it.id in active }.map { it.name },
        )
    }

    /** Plain text for notifications. */
    fun text(d: TodayData, now: LocalDateTime, t: TimeText): String = buildList {
        val due = d.dueToday
        add(
            when (due.size) {
                0 -> "No reminders due today"
                1 -> "1 reminder today: ${due[0].title}"
                else -> "${due.size} reminders today, first: ${due[0].title}"
            }
        )
        if (d.overdue.isNotEmpty()) add("${d.overdue.size} overdue")
        d.nextAlarmText(now, t)?.let(::add)
    }.joinToString("\n")
}

/** "Next alarm tomorrow at 07:00, Gym". */
fun TodayData.nextAlarmText(now: LocalDateTime, t: TimeText): String? = nextAlarm?.let { (alarm, at) ->
    listOf("Next alarm " + t.at(at, false, now, inSentence = true), alarm.label).filter { it.isNotBlank() }.joinToString(", ")
}
