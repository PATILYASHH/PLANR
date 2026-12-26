package com.exosynk.planr.connect

import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.alarm.AlarmGroup
import com.exosynk.planr.alarm.AlarmTime
import com.exosynk.planr.alarm.minutes
import com.exosynk.planr.alarm.name
import com.exosynk.planr.alarm.often
import com.exosynk.planr.alarm.time
import com.exosynk.planr.alarm.whatStays
import com.exosynk.planr.connect.AiAction.*
import com.exosynk.planr.connect.AiChange.*
import com.exosynk.planr.data.ThemeMode
import com.exosynk.planr.data.ThemeStyle
import com.exosynk.planr.notes.Note
import com.exosynk.planr.notes.name
import com.exosynk.planr.reminder.AlertStyle
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderCategory
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.reminder.beforehand
import com.exosynk.planr.reminder.whatStays
import com.exosynk.planr.routine.Routine
import com.exosynk.planr.routine.RoutineText
import com.exosynk.planr.routine.Trigger
import com.exosynk.planr.routine.tile
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.Hue
import com.exosynk.planr.ui.theme.hueOf
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * What a suggestion would do, in PLANR's words. CONECTR's own summary is only used where PLANR
 * can't tell: what is accepted has to be what was read.
 *
 * @param kind "New alarm".
 * @param did the answer to an Accept: "Added".
 * @param told what the AI app did, once it happened: "added an alarm".
 * @param problem why it can't be accepted, or null when it can.
 */
data class SuggestionText(
    val kind: String, val title: String, val lines: List<Said>, val icon: Glyph, val hue: Hue?, val did: String, val told: String, val problem: String? = null,
) {
    /** All of it in one line, for a notification: "Wake up, 07:00 became 06:30, Mon to Fri". A number goes on, a word begins anew. */
    fun news(): String = lines.fold(title) { said, line ->
        said + if (line.label != null) ". ${line.label}: ${line.text}" else if (line.text.first().isDigit()) ", ${line.text}" else ". ${line.text}"
    }
}

/** One line of a suggestion. [new] is what is new in it. One that [warns] says what is still missing. */
data class Said(val text: String, val label: String? = null, val new: IntRange? = null, val warns: Boolean = false)

/**
 * @param done whether it has happened. Then only what is still true is said.
 * @param needs what a routine misses on this phone.
 */
fun suggestionText(
    s: PlanrAi.Suggestion, w: AiWorld, t: TimeText, now: LocalDateTime, zone: ZoneId = ZoneId.systemDefault(), done: Boolean = false, needs: (Routine) -> List<String> = { emptyList() },
): SuggestionText = try {
    said(planned(s, w, now, zone), w, t, now, zone, done, needs)
} catch (e: Refused) {
    val action = AiAction.of(s.action)
    val (icon, hue) = when (action?.kind) {
        AiKind.REMINDERS -> Glyph.REMINDER to Hue.BLUE
        AiKind.ALARMS -> Glyph.ALARM to Hue.BLUE
        AiKind.ROUTINES -> Glyph.ROUTINE to null
        AiKind.NOTES -> Glyph.NOTE to Hue.PURPLE
        null -> Glyph.SPARKLE to null
    }
    SuggestionText(action?.title ?: "Something else", s.summary, emptyList(), icon, hue, "", "", e.message)
}

fun said(
    c: AiChange, w: AiWorld, t: TimeText, now: LocalDateTime, zone: ZoneId = ZoneId.systemDefault(), done: Boolean = false, needs: (Routine) -> List<String> = { emptyList() },
): SuggestionText = SuggestionWriter(w, t, now, zone, done, needs).write(c)

private class SuggestionWriter(
    private val w: AiWorld, private val t: TimeText, private val now: LocalDateTime, private val zone: ZoneId, private val done: Boolean, private val needs: (Routine) -> List<String>,
) {
    private val l = w.labels(t)

    fun write(c: AiChange): SuggestionText = when (c) {
        is SaveReminder -> if (c.was == null) c.new.about(ADD_REMINDER, listOf(main(c.new, c.list)) + more(c.new) + beginning(c.new.notes), "Added", "added a reminder")
            else c.was.about(UPDATE_REMINDER, changes(c.was, c.new, c.list), "Changed", "changed a reminder")
        is TickReminder -> listOf(main(c.reminder)).unlessDone().let {
            if (c.done) SuggestionText(COMPLETE_REMINDER.title, c.reminder.title, it, Glyph.CHECK, Hue.GREEN, "Done", "ticked off a reminder")
            else c.reminder.about(REOPEN_REMINDER, it, "Back on the list", "put a reminder back on the list")
        }
        is DeleteReminder -> deleted(DELETE_REMINDER, c.reminder.title, "a reminder", main(c.reminder))
        is SaveList -> {
            val hue = hueOf(c.new.color)
            if (c.was == null) SuggestionText(ADD_LIST.title, c.new.name, listOf(Said("Colour: ${hue.title}")), Glyph.LIST, hue, "Added", "added a list")
            else SuggestionText(
                UPDATE_LIST.title, c.was.name,
                listOfNotNull(new("New name", c.new.name).takeIf { c.new.name != c.was.name }, new("Colour", hue.title).takeIf { c.new.color != c.was.color }),
                Glyph.LIST, hue, "Changed", "changed a list",
            )
        }
        is DeleteList -> deleted(DELETE_LIST, c.list.name, "a list", Said(whatStays(c.reminders)))

        is SaveAlarm -> if (c.was == null) c.new.about(ADD_ALARM.title, aboutNew(c.new, c.group), "Added", "added an alarm")
            else c.was.about(UPDATE_ALARM.title, changes(c.was, c.new, c.group), "Changed", "changed an alarm")
        is SwitchAlarm -> c.alarm.about(
            "${turn(c.on)} an alarm", listOf(Said(rings(c.alarm))) + listOf(atTheMoment(!c.on)).unlessDone() + listOfNotNull(groupIsOff(c.alarm.groupId).takeIf { c.on }), turned(c.on), "${turned(c.on).lowercase()} an alarm",
        )
        is SkipAlarm -> t.at(c.at, allDay = false, now, inSentence = true).let {
            if (c.skip) c.alarm.about(SKIP_ALARM.title, listOf(Said("Skips $it, only this once")), "Skipped once", "skipped an alarm once")
            else c.alarm.about("Don't skip an alarm", listOf(Said("Rings $it after all")), "Rings after all", "lets an alarm ring after all")
        }
        is DeleteAlarm -> deleted(DELETE_ALARM, c.alarm.name, "an alarm", Said(rings(c.alarm) + inGroup(c.alarm.groupId)))
        is SaveGroup -> if (c.was == null) c.new.about(ADD_ALARM_GROUP.title, listOf(Said("One switch turns all alarms of a group on or off.")).unlessDone(), "Added", "added an alarm group")
            else c.was.about(UPDATE_ALARM_GROUP.title, listOfNotNull(new("New name", c.new.name).takeIf { c.new.name != c.was.name }, turns(c.was.enabled, c.new.enabled)), "Changed", "changed an alarm group")
        is SwitchGroup -> c.group.about(
            "${turn(c.on)} an alarm group", listOf(Said(if (c.alarms == 1) "1 alarm is in it" else "${if (c.alarms == 0) "No" else c.alarms} alarms are in it")) + listOf(atTheMoment(!c.on)).unlessDone(),
            turned(c.on), "${turned(c.on).lowercase()} an alarm group",
        )
        is DeleteGroup -> deleted(DELETE_ALARM_GROUP, c.group.name, "an alarm group", Said(whatStays(c.alarms, c.group.enabled)))

        is SaveRoutine -> if (c.was == null) c.new.about(ADD_ROUTINE.title, aboutNew(c.new) + missing(c.new), "Added", "added a routine")
            else c.new.about(UPDATE_ROUTINE.title, changes(c.was, c.new) + missing(c.new), "Changed", "changed a routine", c.was.name)
        is SwitchRoutine -> c.routine.about(
            "${turn(c.on)} a routine", listOf(atTheMoment(!c.on)).unlessDone() + if (c.on) missing(c.routine) else emptyList(), turned(c.on), "${turned(c.on).lowercase()} a routine",
        )
        is RunRoutine -> c.routine.about(RUN_ROUTINE.title, listOf(then(c.routine)) + missing(c.routine), "Running", "ran a routine")
        is StopRoutine -> c.routine.about(
            STOP_ROUTINE.title,
            listOf(Said(RoutineText.since(ReminderTime.toLocal(c.since, zone), now, t))).unlessDone() +
                listOfNotNull(Said("Puts everything back").takeIf { c.routine.undoOnEnd && RoutineText.putBack(c.routine.parsedActions, l) != null }).unlessDone(),
            "Stopped", "stopped a routine",
        )
        is DeleteRoutine -> deleted(DELETE_ROUTINE, c.routine.name, "a routine", whenever(c.routine), then(c.routine))

        is SaveNote -> when {
            c.was == null -> c.new.about(ADD_NOTE.title, beginning(c.new.preview), "Added", "added a note")
            c.added != null -> c.was.about(APPEND_NOTE.title, listOf(c.added.started().let { Said(it, new = it.indices) }), "Added", "added to a note")
            else -> c.was.about(UPDATE_NOTE.title, changes(c.was, c.new), "Changed", "changed a note")
        }
        is PinNote -> if (c.on) c.note.about(PIN_NOTE.title, beginning(c.note.preview).unlessDone(), "Pinned to the top", "pinned a note to the top")
            else c.note.about("Unpin a note", beginning(c.note.preview).unlessDone(), "No longer pinned", "unpinned a note")
        is ArchiveNote -> if (c.on) c.note.about(ARCHIVE_NOTE.title, beginning(c.note.preview).unlessDone(), "Archived", "archived a note")
            else c.note.about("Take a note out of the archive", beginning(c.note.preview).unlessDone(), "Back in your notes", "took a note out of the archive")
        is DeleteNote -> deleted(DELETE_NOTE, c.note.name, "a note", *beginning(c.note.preview).toTypedArray())

        is SetLook -> SuggestionText(SET_LOOK.title, look(c.style, c.mode), listOf(Said("It is ${look(w.style, w.mode)} at the moment")).unlessDone(), Glyph.PALETTE, null, "Changed", "changed the look")
    }

    // ── Parts ───────────────────────────────────────────────────────────

    private fun Reminder.about(a: AiAction, lines: List<Said>, did: String, told: String) = SuggestionText(a.title, title, lines, Glyph.REMINDER, Hue.BLUE, did, told)
    private fun Alarm.about(kind: String, lines: List<Said>, did: String, told: String) = SuggestionText(kind, name, lines, Glyph.ALARM, Hue.BLUE, did, told)
    private fun AlarmGroup.about(kind: String, lines: List<Said>, did: String, told: String) = SuggestionText(kind, name, lines, Glyph.ALARM, Hue.BLUE, did, told)
    private fun Note.about(kind: String, lines: List<Said>, did: String, told: String) = SuggestionText(kind, name, lines, Glyph.NOTE, Hue.PURPLE, did, told)
    private fun Routine.about(kind: String, lines: List<Said>, did: String, told: String, called: String = name): SuggestionText {
        val (icon, hue) = tile(parsedTrigger) { address -> w.devices.firstOrNull { it.address == address }?.kind }
        return SuggestionText(kind, called, lines, icon, hue, did, told)
    }

    /** Looks like nothing else: something goes away. */
    private fun deleted(a: AiAction, title: String, what: String, vararg lines: Said) = SuggestionText(a.title, title, lines.toList(), Glyph.DELETE, Hue.RED, "Deleted", "deleted $what")

    private fun new(label: String, value: String) = "$label: ".let { Said(it + value, new = it.length until it.length + value.length) }

    private fun becomes(old: String, new: String, rest: String = "") = (old + if (done) " became " else " becomes ").let { Said(it + new + rest, new = it.length until it.length + new.length) }

    private fun List<Said>.unlessDone() = if (done) emptyList() else this

    private fun atTheMoment(on: Boolean) = Said("It is ${onOff(on)} at the moment")

    private fun turns(was: Boolean, on: Boolean): Said? = if (was == on) null else if (done) Said(turned(on)) else Said("Turns it ${onOff(on)}")

    private fun turn(on: Boolean) = "Turn ${onOff(on)}"
    private fun turned(on: Boolean) = "Turned ${onOff(on)}"
    private fun onOff(on: Boolean) = if (on) "on" else "off"

    /** Enough of [text] to know what it is about. */
    private fun beginning(text: String): List<Said> = if (text.isBlank()) emptyList() else listOf(Said(text.started()))

    private fun String.started() = if (length <= SOME) this else cut(SOME) + "…"

    // ── Reminders ───────────────────────────────────────────────────────

    private fun due(r: Reminder, inSentence: Boolean = false): String =
        r.dueAt?.let { t.at(ReminderTime.toLocal(it, zone), r.allDay, now, inSentence) } ?: if (inSentence) "any time" else "Any time"

    private fun main(r: Reminder, newList: ReminderCategory? = null) = Said(
        listOfNotNull(
            due(r), r.repeatRule.often.takeIf { it.isNotEmpty() }, "with alarm".takeIf { r.style == AlertStyle.ALARM },
            newList?.let { "in the new list ${it.name}" } ?: w.lists.firstOrNull { it.id == r.categoryId }?.let { "in ${it.name}" },
        ).joinToString(", "),
    )

    private fun more(r: Reminder) = listOfNotNull(
        Said("Also remind me: ${beforehand(r.earlyMinutes)}").takeIf { r.earlyMinutes > 0 },
        Said("Pin to top: on").takeIf { r.pinned },
    )

    private fun changes(was: Reminder, new: Reminder, newList: ReminderCategory?) = listOfNotNull(
        new("New title", new.title).takeIf { new.title != was.title },
        becomes(due(was), due(new, inSentence = true)).takeIf { new.dueAt != was.dueAt || new.allDay != was.allDay },
        Said("Puts it back on the list").takeIf { was.completed && !new.completed },
        new("Repeat", new.repeatRule.title).takeIf { new.repeatRule != was.repeatRule },
        new("Alert", new.style.title).takeIf { new.style != was.style },
        new("Also remind me", beforehand(new.earlyMinutes)).takeIf { new.earlyMinutes != was.earlyMinutes },
        newList?.let { new("New list", it.name) } ?: new("List", w.lists.firstOrNull { it.id == new.categoryId }?.name ?: "No list").takeIf { new.categoryId != was.categoryId },
        new("Pin to top", onOff(new.pinned)).takeIf { new.pinned != was.pinned },
        (if (new.notes.isBlank()) Said("Removes its details") else new("New details", new.notes.started())).takeIf { new.notes != was.notes },
    )

    // ── Alarms ──────────────────────────────────────────────────────────

    /** "07:00, Mon to Fri", "Tomorrow at 06:30". Without a date, the day depends on when it is turned on. */
    private fun rings(a: Alarm, inSentence: Boolean = false): String {
        val next = if (a.isRepeating || (!a.enabled && a.date == null)) null else AlarmTime.next(a.copy(skippedAt = 0), now, zone)
        return next?.let { t.at(it, allDay = false, now, inSentence) } ?: "${t.time(a.time)}, ${t.days(a.daysMask, inSentence = true)}"
    }

    private fun inGroup(id: Long?) = w.groups.firstOrNull { it.id == id }?.let { ", in ${it.name}" }.orEmpty()

    private fun groupIsOff(id: Long?): Said? = w.groups.firstOrNull { it.id == id && !it.enabled }?.let { Said("The group ${it.name} is off, so this alarm won't ring.", warns = true) }

    private fun aboutNew(a: Alarm, newGroup: AlarmGroup?) = listOf(Said(rings(a) + (newGroup?.let { ", in the new group ${it.name}" } ?: inGroup(a.groupId)))) +
        settings(Alarm(), a).map { (label, value) -> Said("$label: $value") } +
        listOfNotNull(tooQuiet(a), groupIsOff(a.groupId).takeIf { a.enabled }, Said("It stays off until you turn it on").takeIf { !a.enabled })

    private fun changes(was: Alarm, new: Alarm, newGroup: AlarmGroup?): List<Said> {
        // Being turned on or off alone doesn't change when it rings.
        val before = rings(was.copy(enabled = new.enabled))
        val after = rings(new, inSentence = true)
        val time = when {
            was.daysMask == new.daysMask && was.isRepeating && was.time != new.time -> becomes(t.time(was.time), t.time(new.time), ", ${t.days(new.daysMask, inSentence = true)}")
            !before.equals(after, ignoreCase = true) -> becomes(rings(was), after)
            // Whoever turns it on wants to know when it rings.
            new.enabled && !was.enabled -> Said(rings(new))
            else -> null
        }
        return listOfNotNull(new("New name", new.name).takeIf { new.label != was.label }, time) + settings(was, new).map { (label, value) -> new(label, value) } + listOfNotNull(
            newGroup?.let { new("New group", it.name) } ?: new("Group", w.groups.firstOrNull { it.id == new.groupId }?.name ?: "No group").takeIf { new.groupId != was.groupId },
            turns(was.enabled, new.enabled),
            tooQuiet(new).takeIf { tooQuiet(was) == null },
            groupIsOff(new.groupId).takeIf { new.enabled && (!was.enabled || new.groupId != was.groupId) },
            Said("It is off, and stays off").takeIf { !was.enabled && !new.enabled },
        )
    }

    /** What is set otherwise, as the form calls it. */
    private fun settings(was: Alarm, new: Alarm): List<Pair<String, String>> = listOfNotNull(
        ("Sound" to when (new.sound) { null -> "The phone's alarm sound"; Alarm.SILENT -> "None"; else -> "Your own sound" }).takeIf { new.sound != was.sound },
        ("Volume" to "${new.volume}%").takeIf { new.volume != was.volume },
        ("Start quietly" to onOff(new.gradualVolume)).takeIf { new.gradualVolume != was.gradualVolume },
        ("Say the time and name" to onOff(new.readAloud)).takeIf { new.readAloud != was.readAloud },
        ("Vibrate" to onOff(new.vibrate)).takeIf { new.vibrate != was.vibrate },
        ("Vibration pattern" to new.pattern.title).takeIf { new.pattern != was.pattern },
        ("Snooze" to if (new.snoozeEnabled) "${minutes(new.snoozeMinutes)}, ${often(new.snoozeRepeat).lowercase()}" else "off")
            .takeIf { new.snoozeEnabled != was.snoozeEnabled || (new.snoozeEnabled && (new.snoozeMinutes != was.snoozeMinutes || new.snoozeRepeat != was.snoozeRepeat)) },
        ("To stop it" to new.challenge.title).takeIf { new.challenge != was.challenge },
        ("Show today's plan after" to onOff(new.morningBrief)).takeIf { new.morningBrief != was.morningBrief },
    )

    private fun tooQuiet(a: Alarm): Said? = if (a.sound == Alarm.SILENT && !a.vibrate && !a.readAloud) Said("This alarm makes no sound and doesn't vibrate.", warns = true) else null

    // ── Routines ────────────────────────────────────────────────────────

    private fun whenever(r: Routine) = Said(RoutineText.trigger(r.parsedTrigger, l), WHEN)
    private fun then(r: Routine) = Said(RoutineText.actions(r.parsedActions, l), THEN)

    private fun aboutNew(r: Routine) = listOfNotNull(
        whenever(r), then(r),
        Said("When it ends, everything stays as the routine left it").takeIf { !r.undoOnEnd && r.parsedTrigger.lasts && RoutineText.putBack(r.parsedActions, l) != null },
        Said("It stays off until you turn it on").takeIf { !r.enabled },
    )

    /** With what was there before: an AI app may have left something out. */
    private fun changes(was: Routine, new: Routine) = listOfNotNull(new("New name", new.name).takeIf { new.name != was.name }) +
        (if (new.parsedTrigger != was.parsedTrigger) marked(whenever(new)) + before(whenever(was).text) else emptyList()) +
        (if (new.parsedActions != was.parsedActions) marked(then(new)) + before(then(was).text) else emptyList()) +
        listOfNotNull(
            new("Put everything back", onOff(new.undoOnEnd)).takeIf { new.undoOnEnd != was.undoOnEnd },
            turns(was.enabled, new.enabled).takeIf { new.parsedTrigger != Trigger.Manual },
        )

    private fun marked(line: Said) = listOf(line.copy(new = line.text.indices))

    private fun before(text: String): List<Said> = if (text.isBlank()) emptyList() else listOf(Said(text, "Before")).unlessDone()

    private fun missing(r: Routine) = needs(r).map { Said(it, warns = true) }

    // ── Notes and the look ──────────────────────────────────────────────

    private fun changes(was: Note, new: Note) = listOfNotNull(
        (if (new.title.isBlank()) Said("Removes its title") else new("New title", new.title)).takeIf { new.title != was.title },
    ) + when {
        new.preview == was.preview -> emptyList()
        new.preview.isBlank() -> listOf(Said("Removes its text"))
        else -> marked(Said(new.preview.started(), "New")) + before(was.preview.started())
    }

    /** Glass is always dark. */
    private fun look(style: ThemeStyle, mode: ThemeMode) = style.title + if (style == ThemeStyle.GLASS) "" else ", ${mode.title.lowercase()}"

    private companion object {
        const val SOME = 280
        const val WHEN = "When"
        const val THEN = "Then"
    }
}
