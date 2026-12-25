package com.exosynk.planr.routine

import com.exosynk.planr.ui.components.daysText
import com.exosynk.planr.ui.components.formatClock

/** Name lookups so routine descriptions show "YouTube" rather than a package name. */
class RoutineLabels(
    val app: (String) -> String,
    val alarm: (Long) -> String?,
    val group: (Long) -> String?,
)

object RoutineText {

    fun trigger(t: Trigger, l: RoutineLabels): String = when (t) {
        Trigger.Manual -> "you tap Run"
        is Trigger.Time -> {
            val days = daysText(t.days).let { if (it == "Every day") "every day" else it }
            if (t.isWindow) "it's ${formatClock(t.start)}–${formatClock(t.end)}, $days"
            else "it's ${formatClock(t.start)}, $days"
        }
        is Trigger.AlarmDismissed -> t.alarmId?.let { "the “${l.alarm(it) ?: "deleted"}” alarm is dismissed" }
            ?: "any alarm is dismissed"
    }

    fun action(a: Action, l: RoutineLabels): String = when (a) {
        is Action.Dnd -> if (a.on) "Do Not Disturb on" else "Do Not Disturb off"
        is Action.Ringer -> "sound mode: ${a.mode.title.lowercase()}"
        is Action.MediaVolume -> "media volume ${a.percent}%"
        is Action.AlarmGroupSwitch -> "alarm group “${l.group(a.groupId) ?: "deleted"}” ${if (a.on) "on" else "off"}"
        is Action.Notify -> "notify “${a.text}”"
        Action.TodayBrief -> "show today's brief"
        is Action.OpenApp -> "open ${l.app(a.packageName)}"
    }

    /** Short titles for the "add action" / trigger pickers. */
    val triggerChoices: List<Pair<String, Trigger>> = listOf(
        "Time" to Trigger.Time(7 * 60),
        "Alarm dismissed" to Trigger.AlarmDismissed(),
        "Manual" to Trigger.Manual,
    )

    val actionChoices: List<Pair<String, Action>> = listOf(
        "Do Not Disturb" to Action.Dnd(true),
        "Sound mode" to Action.Ringer(RingerMode.VIBRATE),
        "Media volume" to Action.MediaVolume(30),
        "Alarm group on/off" to Action.AlarmGroupSwitch(0, false),
        "Show a message" to Action.Notify("Time to…"),
        "Today's brief" to Action.TodayBrief,
        "Open an app" to Action.OpenApp(""),
    )
}
