package com.exosynk.planr.routine

import com.exosynk.planr.phone.Radio
import com.exosynk.planr.time.EVERY_DAY
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.ui.theme.Glyph
import java.time.LocalDateTime

/**
 * The names of what a routine is about, so that it says "Music" rather than a package name. Null for what is deleted.
 *
 * @param bySelf whether this phone lets PLANR do a step without a tap.
 */
class RoutineLabels(
    val t: TimeText, val app: (String) -> String, val alarm: (Long) -> String?, val group: (Long) -> String?, val bySelf: (Action) -> Boolean,
)

/** The kinds of steps a routine can take. */
enum class StepKind(val title: String, val icon: Glyph) {
    WIFI("Wi-Fi on or off", Glyph.WIFI),
    JOIN("Join a Wi-Fi network", Glyph.WIFI_PASSWORD),
    BLUETOOTH("Bluetooth on or off", Glyph.BLUETOOTH),
    DEVICE("Connect a Bluetooth device", Glyph.BLUETOOTH_CONNECTED),
    DND("Do Not Disturb", Glyph.DND),
    SOUND("Sound mode", Glyph.VIBRATE),
    VOLUME("Media volume", Glyph.VOLUME),
    BRIGHTNESS("Brightness", Glyph.BRIGHTNESS),
    ROTATE("Auto-rotate", Glyph.ROTATE),
    PLAN("Show today's plan", Glyph.TODAY),
    MESSAGE("Show a message", Glyph.MESSAGE),
    GROUP("Turn an alarm group on or off", Glyph.ALARM),
    APP("Open an app", Glyph.APPS),
    COMPUTER("On your computer", Glyph.COMPUTER),
}

val Action.kind: StepKind
    get() = when (this) {
        is Action.Wifi -> StepKind.WIFI
        is Action.JoinWifi -> StepKind.JOIN
        is Action.Bluetooth -> StepKind.BLUETOOTH
        is Action.ConnectDevice -> StepKind.DEVICE
        is Action.Dnd -> StepKind.DND
        is Action.Ringer -> StepKind.SOUND
        is Action.MediaVolume -> StepKind.VOLUME
        is Action.Brightness -> StepKind.BRIGHTNESS
        is Action.AutoRotate -> StepKind.ROTATE
        is Action.AlarmGroupSwitch -> StepKind.GROUP
        is Action.Notify -> StepKind.MESSAGE
        Action.TodayBrief -> StepKind.PLAN
        is Action.OpenApp -> StepKind.APP
        is Action.OnDevice -> StepKind.COMPUTER
    }

/** A condition or a step in the form. [missing] something, it doesn't work yet, and [title] says what to do about it. */
data class RowText(val title: String, val detail: String?, val missing: Boolean = false)

/** Routines in plain words. */
object RoutineText {

    // ── When ────────────────────────────────────────────────────────────

    /** When it runs: "23:00 to 07:00, every day", "You are at Home, 18:00 to 23:00", "Car Audio connects, or at 07:00". */
    fun trigger(t: Trigger, l: RoutineLabels): String {
        val said = when (t) {
            Trigger.Manual -> "you run it"
            is Trigger.Several -> if (t.parts.isEmpty()) "nothing yet. Edit it to add a condition." else if (t.all) all(t.parts, l) else t.parts.joinToString(", or ") { either(it, l) }
            is Trigger.Time -> (if (t.allDay) "all day" else hours(t, l)) + ", " + l.t.days(t.days, inSentence = true)
            else -> begins(t, l)
        }
        return if (beginsWithName(t)) said else said.capitalised()
    }

    /** A name stays as it is, such as "iPod". */
    private fun beginsWithName(t: Trigger): Boolean = when (t) {
        is Trigger.Bluetooth -> t.name.isNotEmpty()
        is Trigger.Wifi -> t.name.isNotEmpty()
        is Trigger.Several -> t.parts.firstOrNull { !t.all || it !is Trigger.Time }?.let(::beginsWithName) == true
        else -> false
    }

    /** Days alone only say which times count, so it still begins with arriving. With hours, you may be there already. */
    private fun all(parts: List<Trigger>, l: RoutineLabels): String {
        val times = parts.filterIsInstance<Trigger.Time>()
        val others = parts - times.toSet()
        val onlyDays = times.all { it.allDay }
        val what = if (others.size == 1 && onlyDays) begins(others.single(), l) else others.joinToString(" and ") { holds(it, l) }
        val hours = times.filter { !it.allDay }.mapIndexed { i, t -> if (t.lasts && !(i == 0 && others.isEmpty())) hours(t, l) else spanned(t, l) }
        val masks = times.map { it.days }
        val both = masks.fold(EVERY_DAY, Int::and)
        val days = if (both == EVERY_DAY && (others.isNotEmpty() || hours.isNotEmpty())) emptyList() else if (both == 0) masks.distinct() else listOf(both)
        return (listOf(what).filter { it.isNotEmpty() } + hours + days.map { l.t.days(it, inSentence = true) }).joinToString(", ")
    }

    private fun either(t: Trigger, l: RoutineLabels): String = when {
        t !is Trigger.Time -> begins(t, l)
        t.allDay -> l.t.days(t.days, inSentence = true)
        t.days == EVERY_DAY -> spanned(t, l)
        else -> spanned(t, l) + ", " + l.t.days(t.days, inSentence = true)
    }

    private fun hours(t: Trigger.Time, l: RoutineLabels) = l.t.time(t.start) + if (t.lasts) " to ${l.t.time(t.end)}" else ""
    private fun spanned(t: Trigger.Time, l: RoutineLabels) = (if (t.lasts) "from " else "at ") + hours(t, l)

    /** Something happens. */
    private fun begins(t: Trigger, l: RoutineLabels): String = when (t) {
        is Trigger.Place -> (if (t.there) "you arrive at " else "you leave ") + t.name.ifEmpty { "a place" }
        is Trigger.Bluetooth -> t.name.ifEmpty { "a device" } + if (t.connected) " connects" else " disconnects"
        is Trigger.Wifi -> (if (t.name.isEmpty()) "a network" else "${t.name} Wi-Fi") + if (t.connected) " connects" else " disconnects"
        is Trigger.Power -> if (t.plugged) "you plug in the charger" else "you unplug the charger"
        is Trigger.AlarmDismissed -> when {
            t.alarmId == null -> "you stop any alarm"
            else -> l.alarm(t.alarmId)?.let { "you stop the alarm $it" } ?: "you stop an alarm that is deleted"
        }
        is Trigger.TagTapped -> tag(t)?.let { if (it.isEmpty()) "you tap a tag" else "you tap the tag $it" } ?: "you tap any tag that tells PLANR"
        is Trigger.Time, is Trigger.Several, Trigger.Manual -> trigger(t, l)
    }

    /** Something is so. */
    private fun holds(t: Trigger, l: RoutineLabels): String = when (t) {
        is Trigger.Place -> (if (t.there) "you are at " else "you are away from ") + t.name.ifEmpty { "a place" }
        is Trigger.Bluetooth -> t.name.ifEmpty { "a device" } + isConnected(t.connected)
        is Trigger.Wifi -> (if (t.name.isEmpty()) "a network" else "${t.name} Wi-Fi") + isConnected(t.connected)
        is Trigger.Power -> "the charger " + if (t.plugged) "is plugged in" else "is not plugged in"
        else -> begins(t, l)
    }

    private fun isConnected(yes: Boolean) = if (yes) " is connected" else " is not connected"

    /** A condition in the form: "You are at Home", "Within 150 m". */
    fun row(t: Trigger, l: RoutineLabels): RowText = when (t) {
        Trigger.Manual -> RowText("You run it", "With its button in Routines")
        is Trigger.Time -> RowText(if (t.allDay) "All day" else if (t.lasts) hours(t, l) else "At ${hours(t, l)}", l.t.days(t.days))
        is Trigger.AlarmDismissed -> {
            val name = t.alarmId?.let(l.alarm)
            if (t.alarmId != null && name == null) RowText("You stop an alarm that is deleted", "Choose another one", missing = true)
            else RowText("You stop an alarm", name ?: "Any alarm")
        }
        is Trigger.Place -> if (t.id.isEmpty()) RowText("Choose the place", if (t.there) "You are there" else "You are away", missing = true)
            else RowText(holds(t, l).capitalised(), (if (t.there) "Within " else "Farther than ") + distance(t.metres))
        is Trigger.Bluetooth -> if (t.address.isEmpty()) RowText("Choose the device", "Bluetooth device", missing = true) else RowText(holds(t, l), "Bluetooth device")
        is Trigger.Wifi -> if (t.name.isEmpty()) RowText("Choose the network", "Wi-Fi network", missing = true) else RowText(t.name + isConnected(t.connected), "Wi-Fi network")
        is Trigger.Power -> RowText(holds(t, l).capitalised(), null)
        is Trigger.TagTapped -> RowText("You tap an NFC tag", tag(t) ?: "Any tag that tells PLANR")
        is Trigger.Several -> RowText(trigger(t, l), null)
    }

    /** The tag's name in ORBTR, or null for any tag. */
    fun tag(t: Trigger.TagTapped): String? = when {
        t.uid == null -> null
        t.name.isNotBlank() -> t.name
        else -> t.uid
    }

    fun distance(metres: Int): String = if (metres % 1000 == 0) "${metres / 1000} km" else "$metres m"

    /** How long it has been running: "Running since 18:12", "Running since Monday at 18:12". */
    fun since(at: LocalDateTime, now: LocalDateTime, t: TimeText): String {
        val today = now.toLocalDate()
        val day = at.toLocalDate()
        return "Running since " + when (day) {
            today -> ""
            today.minusDays(1) -> "yesterday at "
            else -> t.past(day, today) + " at "
        } + t.time(at.toLocalTime())
    }

    // ── Then ────────────────────────────────────────────────────────────

    /** What it does: "Do Not Disturb off, then show today's plan". */
    fun actions(list: List<Action>, l: RoutineLabels): String {
        if (list.isEmpty()) return "Nothing yet. Edit it to add a step."
        return list.withIndex().joinToString("") { (i, a) ->
            // Settings are listed. What you see happen comes after them.
            (if (i == 0) "" else if (a.isUndoable) ", " else ", then ") + step(a, l)
        }.capitalised()
    }

    private fun step(a: Action, l: RoutineLabels): String = when (a) {
        is Action.Wifi -> "Wi-Fi " + onOff(a.on)
        is Action.JoinWifi -> "join " + a.name.ifEmpty { "a Wi-Fi network" }
        is Action.Bluetooth -> "Bluetooth " + onOff(a.on)
        is Action.ConnectDevice -> "connect " + a.name.ifEmpty { "a device" }
        is Action.Dnd -> "Do Not Disturb " + onOff(a.on)
        is Action.Ringer -> a.mode.title.lowercase()
        is Action.MediaVolume -> "media volume ${a.percent}%"
        is Action.Brightness -> "brightness ${a.percent}%"
        is Action.AutoRotate -> "auto-rotate " + onOff(a.on)
        is Action.AlarmGroupSwitch -> (l.group(a.groupId)?.let { "all $it alarms " } ?: "the alarms of a deleted group ") + onOff(a.on)
        is Action.Notify -> "show the message \"${a.text}\""
        Action.TodayBrief -> "show today's plan"
        is Action.OpenApp -> "open ${l.app(a.packageName)}"
        is Action.OnDevice -> "on your computer, " + device(a).replaceFirstChar(Char::lowercase)
    }

    /** "Open the link https://…", "Lock the screen". */
    fun device(a: Action.OnDevice): String = when {
        a.value.isEmpty() -> a.command.title
        a.command == DeviceCommand.OPEN_LINK -> "Open the link ${a.value}"
        a.command == DeviceCommand.OPEN_APP -> "Open ${a.value}"
        else -> a.command.title
    }

    /** A step in the form, and how it happens: "Wi-Fi on", "One tap from you". */
    fun row(a: Action, l: RoutineLabels): RowText {
        val how = if (l.bySelf(a)) BY_SELF else ONE_TAP
        return when {
            a is Action.JoinWifi && a.name.isEmpty() -> RowText("Choose the network", "Join a Wi-Fi network", missing = true)
            a is Action.ConnectDevice && a.address.isEmpty() -> RowText("Choose the device", "Connect a Bluetooth device", missing = true)
            a is Action.AlarmGroupSwitch && l.group(a.groupId) == null -> RowText(step(a, l).capitalised(), "Choose another group", missing = true)
            a is Action.Notify -> RowText(StepKind.MESSAGE.title, a.text)
            a is Action.OnDevice -> RowText(device(a), "On your computer, through ORBTR")
            else -> RowText(step(a, l).capitalised(), how)
        }
    }

    /** What a notification asks for: "Tap to turn Bluetooth on and connect JBL Flip". */
    fun tapTo(radio: Radio, on: Boolean, steps: List<Action>): String = "Tap to turn ${radio.title} ${onOff(on)}" + steps.filter { on }.mapNotNull {
        when {
            it is Action.JoinWifi && radio == Radio.WIFI -> " and join ${it.name}"
            it is Action.ConnectDevice && radio == Radio.BLUETOOTH -> " and connect ${it.name}"
            else -> null
        }
    }.joinToString("")

    /** What becomes of what the steps changed: "Volume goes back by itself, Wi-Fi with one more tap". Null if there is nothing. */
    fun putBack(steps: List<Action>, l: RoutineLabels): String? {
        val (alone, tapped) = steps.mapNotNull { a -> goesBack(a)?.let { a to it } }.partition { (a, _) -> l.bySelf(a) }.toList().map { half -> half.map { it.second }.distinct() }
        val taps = tapped.joinToString(" and ")
        return when {
            alone.size > 3 -> (if (tapped.isEmpty()) "everything" else "everything else") + " goes back by itself"
            alone.size > 1 -> listOf(alone.dropLast(1).joinToString(), alone.last()).joinToString(" and ") + " go back by themselves"
            alone.size == 1 -> "${alone.single()} goes back by itself"
            tapped.isNotEmpty() -> return "$taps ${if (tapped.size == 1) "goes" else "go"} back with one more tap"
            else -> return steps.filterIsInstance<Action.ConnectDevice>().firstOrNull()?.let { "${it.name} disconnects, if this connected it" }
        }.capitalised() + if (tapped.isEmpty()) "" else ", $taps with one more tap"
    }

    private fun goesBack(a: Action): String? = when (a) {
        is Action.Wifi -> "Wi-Fi"
        is Action.Bluetooth -> "Bluetooth"
        is Action.Dnd -> "Do Not Disturb"
        is Action.Ringer -> "sound"
        is Action.MediaVolume -> "volume"
        is Action.Brightness -> "brightness"
        is Action.AutoRotate -> "auto-rotate"
        is Action.AlarmGroupSwitch -> "alarms"
        // Leaving a network is a choice of its own. What a device does needs more words.
        is Action.JoinWifi, is Action.ConnectDevice, is Action.Notify, Action.TodayBrief, is Action.OpenApp, is Action.OnDevice -> null
    }

    const val BY_SELF = "By itself"
    const val ONE_TAP = "One tap from you"

    private fun onOff(on: Boolean) = if (on) "on" else "off"

    private fun String.capitalised() = replaceFirstChar(Char::uppercase)
}
