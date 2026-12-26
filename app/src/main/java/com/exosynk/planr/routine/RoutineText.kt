package com.exosynk.planr.routine

import com.exosynk.planr.time.TimeText
import com.exosynk.planr.ui.theme.Glyph

/** The names of what a routine is about, so that it says "Music" rather than a package name. Null for what is deleted. */
class RoutineLabels(val t: TimeText, val app: (String) -> String, val alarm: (Long) -> String?, val group: (Long) -> String?)

/** The kinds of steps a routine can take. */
enum class StepKind(val title: String, val icon: Glyph) {
    DND("Do Not Disturb", Glyph.DND),
    SOUND("Sound mode", Glyph.VIBRATE),
    VOLUME("Media volume", Glyph.VOLUME),
    GROUP("Alarm group", Glyph.ALARM),
    MESSAGE("Show a message", Glyph.MESSAGE),
    PLAN("Show today's plan", Glyph.TODAY),
    APP("Open an app", Glyph.APPS),
    DEVICE("On your computer", Glyph.COMPUTER),
}

val Action.kind: StepKind
    get() = when (this) {
        is Action.Dnd -> StepKind.DND
        is Action.Ringer -> StepKind.SOUND
        is Action.MediaVolume -> StepKind.VOLUME
        is Action.AlarmGroupSwitch -> StepKind.GROUP
        is Action.Notify -> StepKind.MESSAGE
        Action.TodayBrief -> StepKind.PLAN
        is Action.OpenApp -> StepKind.APP
        is Action.OnDevice -> StepKind.DEVICE
    }

/** Routines in plain words. */
object RoutineText {

    /** What starts it: "23:00 to 07:00, every day", "You stop any alarm". */
    fun trigger(t: Trigger, l: RoutineLabels): String = when (t) {
        Trigger.Manual -> "You run it"
        is Trigger.Time -> l.t.time(t.start) + (if (t.isWindow) " to ${l.t.time(t.end)}" else "") + ", " + l.t.days(t.days, inSentence = true)
        is Trigger.AlarmDismissed -> when {
            t.alarmId == null -> "You stop any alarm"
            else -> l.alarm(t.alarmId)?.let { "You stop the alarm $it" } ?: "You stop an alarm that is deleted"
        }
        is Trigger.TagTapped -> tag(t)?.let { "You tap the tag $it" } ?: "You tap any tag that tells PLANR"
    }

    /** The tag's name, or null for any tag. */
    fun tag(t: Trigger.TagTapped): String? = when {
        t.uid == null -> null
        t.name.isNotBlank() -> t.name
        else -> t.uid
    }

    /** What it does: "Do Not Disturb off, then show today's plan". */
    fun actions(list: List<Action>, l: RoutineLabels): String {
        if (list.isEmpty()) return "Nothing yet. Edit it to add a step."
        return list.withIndex().joinToString("") { (i, a) ->
            // Settings are listed. What you see happen comes after them.
            (if (i == 0) "" else if (a.isUndoable) ", " else ", then ") + step(a, l)
        }.replaceFirstChar(Char::uppercase)
    }

    private fun step(a: Action, l: RoutineLabels): String = when (a) {
        is Action.Dnd -> "Do Not Disturb " + onOff(a.on)
        is Action.Ringer -> a.mode.title.lowercase()
        is Action.MediaVolume -> "media volume ${a.percent}%"
        is Action.AlarmGroupSwitch -> (l.group(a.groupId)?.let { "all $it alarms " } ?: "the alarms of a deleted group ") + onOff(a.on)
        is Action.Notify -> "show the message \"${a.text}\""
        Action.TodayBrief -> "show today's plan"
        is Action.OpenApp -> "open ${l.app(a.packageName)}"
        is Action.OnDevice -> "on your computer, " + device(a).replaceFirstChar(Char::lowercase)
    }

    /** "Open the link https://…", "Lock the screen". */
    fun device(a: Action.OnDevice): String = when (a.command) {
        DeviceCommand.OPEN_LINK -> "Open the link ${a.value}"
        DeviceCommand.OPEN_APP -> "Open ${a.value}"
        else -> a.command.title
    }

    /** What is set for a step, beside its [StepKind.title]. Null when there is nothing to set. */
    fun value(a: Action, l: RoutineLabels): String? = when (a) {
        is Action.Dnd -> onOff(a.on).replaceFirstChar(Char::uppercase)
        is Action.Ringer -> a.mode.title
        is Action.MediaVolume -> "${a.percent}%"
        is Action.AlarmGroupSwitch -> (l.group(a.groupId) ?: "A deleted group,") + " " + onOff(a.on)
        is Action.Notify -> a.text
        Action.TodayBrief -> null
        is Action.OpenApp -> l.app(a.packageName)
        is Action.OnDevice -> device(a)
    }

    private fun onOff(on: Boolean) = if (on) "on" else "off"
}
