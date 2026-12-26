package com.exosynk.planr.connect

import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.alarm.AlarmGroup
import com.exosynk.planr.alarm.AlarmTime
import com.exosynk.planr.alarm.DismissChallenge
import com.exosynk.planr.alarm.VibrationPattern
import com.exosynk.planr.alarm.skips
import com.exosynk.planr.alarm.time
import com.exosynk.planr.data.ThemeMode
import com.exosynk.planr.data.ThemeStyle
import com.exosynk.planr.notes.Checklist
import com.exosynk.planr.notes.ChecklistItem
import com.exosynk.planr.notes.Note
import com.exosynk.planr.reminder.AlertStyle
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderCategory
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.reminder.Repeat
import com.exosynk.planr.routine.Routine
import com.exosynk.planr.routine.RoutineLogic
import com.exosynk.planr.routine.Trigger
import com.exosynk.planr.routine.triggerOf
import com.exosynk.planr.ui.theme.Hue
import com.exosynk.planr.ui.theme.hueOf
import java.time.LocalDateTime
import java.time.ZoneId

/** What a suggestion does to PLANR. What is new has no `was`. */
sealed interface AiChange {

    /** @param list a list that isn't there yet, for it to go on. */
    data class SaveReminder(val was: Reminder?, val new: Reminder, val list: ReminderCategory? = null) : AiChange
    data class TickReminder(val reminder: Reminder, val done: Boolean) : AiChange
    data class DeleteReminder(val reminder: Reminder) : AiChange
    data class SaveList(val was: ReminderCategory?, val new: ReminderCategory) : AiChange
    /** @param reminders how many are on it. They stay. */
    data class DeleteList(val list: ReminderCategory, val reminders: Int) : AiChange

    /** @param group a group that isn't there yet, for it to be in. */
    data class SaveAlarm(val was: Alarm?, val new: Alarm, val group: AlarmGroup? = null) : AiChange
    data class SwitchAlarm(val alarm: Alarm, val on: Boolean) : AiChange
    /** @param at the ring that is skipped, or that comes after all. */
    data class SkipAlarm(val alarm: Alarm, val at: LocalDateTime, val skip: Boolean) : AiChange
    data class DeleteAlarm(val alarm: Alarm) : AiChange
    data class SaveGroup(val was: AlarmGroup?, val new: AlarmGroup) : AiChange
    /** @param alarms how many are in it. */
    data class SwitchGroup(val group: AlarmGroup, val on: Boolean, val alarms: Int) : AiChange
    /** @param alarms how many are in it. They stay. */
    data class DeleteGroup(val group: AlarmGroup, val alarms: Int) : AiChange

    data class SaveRoutine(val was: Routine?, val new: Routine) : AiChange
    data class SwitchRoutine(val routine: Routine, val on: Boolean) : AiChange
    data class RunRoutine(val routine: Routine) : AiChange
    data class StopRoutine(val routine: Routine, val since: Long) : AiChange
    data class DeleteRoutine(val routine: Routine) : AiChange

    /** @param added what comes at its end, if that is all that changes. */
    data class SaveNote(val was: Note?, val new: Note, val added: String? = null) : AiChange
    data class PinNote(val note: Note, val on: Boolean) : AiChange
    data class ArchiveNote(val note: Note, val on: Boolean) : AiChange
    data class DeleteNote(val note: Note) : AiChange

    data class SetLook(val style: ThemeStyle, val mode: ThemeMode) : AiChange
}

/**
 * What [s] would change in PLANR as it is now. Whoever wrote it may have seen PLANR hours ago, and may
 * have got it wrong: whatever can't be done throws [Refused], and nothing is guessed.
 */
fun planned(s: PlanrAi.Suggestion, w: AiWorld, now: LocalDateTime, zone: ZoneId = ZoneId.systemDefault()): AiChange =
    AiPlanner(w, now, zone).plan(AiAction.of(s.action) ?: throw Refused("PLANR can't do this one yet"), AiFields(s.payload))

private class AiPlanner(private val w: AiWorld, private val now: LocalDateTime, private val zone: ZoneId) {

    fun plan(a: AiAction, f: AiFields): AiChange = with(f) {
        when (a) {
            AiAction.ADD_REMINDER -> reminder(null)
            AiAction.UPDATE_REMINDER -> reminder(reminderMeant())
            AiAction.COMPLETE_REMINDER -> reminderMeant().let { if (it.completed) throw Refused("It's already done") else AiChange.TickReminder(it, done = true) }
            AiAction.REOPEN_REMINDER -> reminderMeant().let { if (!it.completed) throw Refused("It isn't done") else AiChange.TickReminder(it, done = false) }
            AiAction.DELETE_REMINDER -> AiChange.DeleteReminder(reminderMeant())
            AiAction.ADD_LIST -> list(null)
            AiAction.UPDATE_LIST -> list(listMeant())
            AiAction.DELETE_LIST -> listMeant().let { l -> AiChange.DeleteList(l, w.reminders.count { it.categoryId == l.id }) }

            AiAction.ADD_ALARM -> alarm(null)
            AiAction.UPDATE_ALARM -> alarm(alarmMeant())
            AiAction.SET_ALARM_ENABLED -> alarmMeant().let { AiChange.SwitchAlarm(it, switched(it.enabled)) }
            AiAction.SKIP_ALARM -> skip(alarmMeant())
            AiAction.DELETE_ALARM -> AiChange.DeleteAlarm(alarmMeant())
            AiAction.ADD_ALARM_GROUP -> group(null)
            AiAction.UPDATE_ALARM_GROUP -> group(groupMeant())
            AiAction.SET_ALARM_GROUP_ENABLED -> groupMeant().let { AiChange.SwitchGroup(it, switched(it.enabled), it.alarms) }
            AiAction.DELETE_ALARM_GROUP -> groupMeant().let { AiChange.DeleteGroup(it, it.alarms) }

            AiAction.ADD_ROUTINE -> routine(null)
            AiAction.UPDATE_ROUTINE -> routine(routineMeant())
            AiAction.SET_ROUTINE_ENABLED -> routineMeant().let {
                if (it.parsedTrigger == Trigger.Manual) throw Refused("You run it by hand, so it has no switch")
                AiChange.SwitchRoutine(it, switched(it.enabled))
            }
            AiAction.RUN_ROUTINE -> routineMeant().let { if (it.id in w.running) throw Refused("It is running already") else AiChange.RunRoutine(it) }
            AiAction.STOP_ROUTINE -> routineMeant().let { AiChange.StopRoutine(it, w.running[it.id] ?: throw Refused("It isn't running")) }
            AiAction.DELETE_ROUTINE -> AiChange.DeleteRoutine(routineMeant())

            AiAction.ADD_NOTE -> note(null)
            AiAction.UPDATE_NOTE -> note(noteMeant())
            AiAction.APPEND_NOTE -> addTo(noteMeant())
            AiAction.PIN_NOTE -> noteMeant().let { n -> AiChange.PinNote(n, yes("on").orMissing("on").unless { it == n.pinned }) }
            AiAction.ARCHIVE_NOTE -> noteMeant().let { n -> AiChange.ArchiveNote(n, yes("on").orMissing("on").unless { it == n.archived }) }
            AiAction.DELETE_NOTE -> AiChange.DeleteNote(noteMeant())

            AiAction.SET_LOOK -> {
                val style = choice("theme", ThemeStyle.entries.associateBy { it.name.lowercase() }) ?: w.style
                val mode = choice("mode", ThemeMode.entries.associateBy { it.title.lowercase() }) ?: w.mode
                if (style == w.style && mode == w.mode) throw Refused("It looks like that already")
                AiChange.SetLook(style, mode)
            }
        }
    }

    // ── Which one is meant ──────────────────────────────────────────────

    private fun <T> AiFields.meant(all: List<T>, what: String, id: (T) -> Long): T {
        val wanted = number("id").orMissing("id")
        return all.firstOrNull { id(it) == wanted } ?: throw Refused("That $what isn't in PLANR any more")
    }

    private fun AiFields.reminderMeant() = meant(w.reminders, "reminder") { it.id }
    private fun AiFields.listMeant() = meant(w.lists, "list") { it.id }
    private fun AiFields.alarmMeant() = meant(w.alarms, "alarm") { it.id }
    private fun AiFields.groupMeant() = meant(w.groups, "alarm group") { it.id }
    private fun AiFields.routineMeant() = meant(w.routines, "routine") { it.id }
    private fun AiFields.noteMeant() = meant(w.notes, "note") { it.id }

    private fun AiFields.switched(now: Boolean): Boolean {
        val on = yes("on").orMissing("on")
        if (on == now) throw Refused(if (on) "It is on already" else "It is off already")
        return on
    }

    /** Nobody is asked about what changes nothing. */
    private fun <T> T.unless(isLikeThat: (T) -> Boolean): T = if (isLikeThat(this)) throw Refused("It is like that already") else this

    // ── Reminders ───────────────────────────────────────────────────────

    private fun AiFields.reminder(old: Reminder?): AiChange {
        if (old?.fromXpenc == true) throw Refused("XPENC owns that reminder; change it in XPENC")
        val was = old ?: Reminder(title = "", createdAt = millis(now))
        val title = text("title", 120) ?: was.title.ifEmpty { throw Refused("The reminder needs a title") }
        val at = number("dueAt")
        val day = date("date")
        val (due, allDay) = when {
            at != null -> at.also { AiFields.orWrongYear(ReminderTime.toLocal(it, zone).toLocalDate()) } to false
            day != null -> millis(day.atStartOfDay()) to true
            yes("noDate") == true -> null to false
            old == null -> throw Refused("The reminder needs a time or a date")
            else -> was.dueAt to was.allDay
        }
        val repeat = choice("repeat", Repeat.entries.associateBy { it.name.lowercase() })
        if (due == null && repeat != null && repeat != Repeat.NONE) throw Refused("Without a date it can't repeat")
        val early = number("early", 0..7 * 24 * 60, "The early reminder comes at most a week before") ?: was.earlyMinutes
        val list = list(was.categoryId, old == null)
        val new = was.copy(
            title = title, notes = if (has("notes")) text("notes", 1000).orEmpty() else was.notes,
            dueAt = due, allDay = allDay,
            repeat = (if (due == null) Repeat.NONE else repeat ?: was.repeatRule).name, earlyMinutes = if (due == null) 0 else early,
            categoryId = list.first,
            alertStyle = yes("rings")?.let { if (it) AlertStyle.ALARM else AlertStyle.NOTIFICATION }?.name ?: was.alertStyle,
            pinned = yes("pinned") ?: was.pinned,
        )
        if (list.second == null) new.unless { it == old }
        // Whoever gives something that is done another time wants to be reminded of it again.
        val again = new.completed && due != null && due != was.dueAt
        return AiChange.SaveReminder(old, if (again) new.copy(completed = false, completedAt = null) else new, list.second)
    }

    /** The list it goes on, or the one that has to be made for it. */
    private fun AiFields.list(was: Long?, isNew: Boolean): Pair<Long?, ReminderCategory?> {
        if (clears("listId") || clears("list")) return null to null
        number("listId")?.let { id ->
            if (w.lists.any { it.id == id }) return id to null
            return if (isNew) null to null else throw Refused("That list isn't in PLANR any more")
        }
        val name = text("list", LIST) ?: return was to null
        return w.lists.firstOrNull { it.name.isCalled(name) }?.let { it.id to null } ?: (null to ReminderCategory(name = name, color = unusedColour()))
    }

    private fun AiFields.list(old: ReminderCategory?): AiChange {
        val name = text("name", LIST) ?: old?.name ?: throw Refused("The list needs a name")
        if (old?.name == XpencDues.CATEGORY_NAME && name != old.name) throw Refused("XPENC's dues come into that list, so it keeps its name")
        w.lists.firstOrNull { it.id != old?.id && it.name.isCalled(name) }?.let { throw Refused("There is already a list called ${it.name}") }
        val hue = choice("colour", Hue.entries.associateBy { it.name.lowercase() })
        val was = old ?: ReminderCategory(name = "", color = unusedColour())
        // What came from elsewhere keeps its own shade until another colour is picked.
        val new = was.copy(name = name, color = if (hue == null || (old != null && hue == hueOf(old.color))) was.color else hue.stored)
        return AiChange.SaveList(old, new.unless { it == old })
    }

    /** One that no other list has, as long as there is one. */
    private fun unusedColour(): Int = (Hue.entries.firstOrNull { h -> w.lists.none { hueOf(it.color) == h } } ?: Hue.BLUE).stored

    // ── Alarms ──────────────────────────────────────────────────────────

    private fun AiFields.alarm(old: Alarm?): AiChange {
        val was = old ?: Alarm()
        val time = time("time") ?: if (old == null) throw Refused("The alarm needs a time") else was.time
        val day = date("date")
        val days = days("days")
        if (day != null && days != null && days != 0) throw Refused("An alarm rings on days of the week or on one date, not both")
        val mask = if (day != null) 0 else days ?: was.daysMask
        // A date from last week means nothing any more.
        val before = was.date.takeIf { AlarmTime.next(was, now, zone) != null }
        val date = if (mask != 0) null else day?.toString() ?: if (clears("date")) null else before
        val timed = was.copy(hour = time.hour, minute = time.minute, daysMask = mask, date = date)
        if (AlarmTime.next(timed.copy(skippedAt = 0), now, zone) == null) throw Refused("That time is over")

        val on = yes("on") ?: was.enabled
        val snooze = number("snooze", 0..60, "It can snooze for up to 60 minutes")
        val group = groupFor(was.groupId)
        val new = timed.copy(
            label = if (has("name")) text("name", 40).orEmpty() else was.label,
            enabled = on,
            skippedAt = if (on && timed == was) was.skippedAt else 0,
            groupId = group.first,
            sound = when (choice("sound", listOf("phone", "none", "own").associateWith { it })) {
                "phone" -> null
                "none" -> Alarm.SILENT
                "own" -> was.sound.takeIf { it != null && it != Alarm.SILENT } ?: throw Refused("Only you can choose a sound of your own, in PLANR")
                else -> was.sound
            },
            volume = number("volume", 5..100, "The volume goes from 5 to 100") ?: was.volume,
            gradualVolume = yes("startQuietly") ?: was.gradualVolume,
            readAloud = yes("readAloud") ?: was.readAloud,
            vibrate = yes("vibrate") ?: was.vibrate,
            vibrationPattern = choice("pattern", VibrationPattern.entries.associateBy { it.name.lowercase() })?.name ?: was.vibrationPattern,
            snoozeEnabled = snooze?.let { it > 0 } ?: was.snoozeEnabled,
            snoozeMinutes = snooze?.takeIf { it > 0 } ?: was.snoozeMinutes,
            snoozeRepeat = number("snoozeTimes", 0..10, "It can be snoozed up to 10 times") ?: was.snoozeRepeat,
            dismissChallenge = yes("stopBySums")?.let { if (it) DismissChallenge.MATH else DismissChallenge.NONE }?.name ?: was.dismissChallenge,
            morningBrief = yes("planAfter") ?: was.morningBrief,
        )
        if (group.second == null) new.unless { it == old }
        return AiChange.SaveAlarm(old, new, group.second)
    }

    /** The group it is in, or the one that has to be made for it. */
    private fun AiFields.groupFor(was: Long?): Pair<Long?, AlarmGroup?> {
        if (clears("groupId") || clears("group")) return null to null
        if (number("groupId") != null) return w.group(this)?.id to null
        val name = text("group", GROUP) ?: return was to null
        return w.groups.firstOrNull { it.name.isCalled(name) }?.let { it.id to null } ?: (null to AlarmGroup(name = name))
    }

    private fun AiFields.skip(a: Alarm): AiChange {
        if (!a.isRepeating) throw Refused("It rings only once. Turn it off instead.")
        val skipped = a.skips(now, zone)
        if (yes("skip") == false) return AiChange.SkipAlarm(a, skipped ?: throw Refused("It isn't skipped"), skip = false)
        if (skipped != null) throw Refused("It is skipped already")
        if (!a.enabled) throw Refused("It is off already")
        if (w.groups.any { it.id == a.groupId && !it.enabled }) throw Refused("Its group is off, so it doesn't ring")
        val next = AlarmTime.next(a.copy(skippedAt = 0), now, zone) ?: throw Refused("It doesn't ring any more")
        date("date")?.let { if (it != next.toLocalDate()) throw Refused("It doesn't ring next on that day") }
        return AiChange.SkipAlarm(a, next, skip = true)
    }

    private fun AiFields.group(old: AlarmGroup?): AiChange {
        val name = text("name", GROUP) ?: old?.name ?: throw Refused("The group needs a name")
        w.groups.firstOrNull { it.id != old?.id && it.name.isCalled(name) }?.let { throw Refused("There is already a group called ${it.name}") }
        val was = old ?: AlarmGroup(name = "")
        return AiChange.SaveGroup(old, was.copy(name = name, enabled = yes("on") ?: was.enabled).unless { it == old })
    }

    private val AlarmGroup.alarms: Int get() = w.alarms.count { it.groupId == id }

    // ── Routines ────────────────────────────────────────────────────────

    private fun AiFields.routine(old: Routine?): AiChange {
        val reader = AiRoutine(w, old)
        val before = old?.parsedTrigger ?: triggerOf(emptyList(), all = true)
        val all = choice("match", mapOf("all" to true, "any" to false)) ?: before.needsAll
        val trigger = list("conditions")?.let { reader.readConditions(it, all) } ?: if (before == Trigger.Manual) before else triggerOf(before.conditions, all)
        val steps = list("steps")?.let(reader::readSteps) ?: old?.parsedActions.orEmpty()
        val was = old ?: Routine.of("", trigger, steps)
        val new = was.with(trigger, steps).copy(
            name = text("name", 40) ?: was.name,
            enabled = trigger == Trigger.Manual || yes("on") ?: was.isOnWith(trigger),
            undoOnEnd = yes("putBack") ?: was.undoOnEnd,
        )
        RoutineLogic.missing(new)?.let { throw Refused(it.single()) }
        if (old != null) new.unless { trigger == before && steps == old.parsedActions && it.name == old.name && (it.enabled == old.enabled || trigger == Trigger.Manual) && it.undoOnEnd == old.undoOnEnd }
        return AiChange.SaveRoutine(old, new)
    }

    /** What is only one sentence needs no full stop here. */
    private fun String.single() = if (count { it == '.' } == 1) removeSuffix(".") else this

    // ── Notes ───────────────────────────────────────────────────────────

    private fun AiFields.note(old: Note?): AiChange {
        val was = old ?: Note(createdAt = millis(now), updatedAt = millis(now))
        val title = if (has("title")) text("title", 120).orEmpty().replace('\n', ' ') else was.title
        if (old == null && title.isEmpty()) throw Refused("The note needs a title")
        val body = if (has("body")) text("body", 8_000).orEmpty() else null
        val items = items("items")
        if (body != null && items != null) throw Refused("A note has text or a checklist, not both")
        if (old != null && (body != null || items != null)) {
            if (number("updatedAt") ?: old.updatedAt != old.updatedAt) throw Refused("The note was changed after the AI app read it")
            if (old.isCut) throw Refused("AI apps see only the beginning of this note, so they can only add to it")
        }
        val new = was.copy(title = title).let {
            if (body != null) it.copy(body = body, isChecklist = false, checklist = "")
            else if (items != null) it.copy(body = "", isChecklist = true, checklist = Checklist.encode(items))
            else it
        }
        if (old != null) new.unless { it.title == old.title && it.body == old.body && it.isChecklist == old.isChecklist && it.items == old.items }
        if (old != null && new.isEmpty) throw Refused("Nothing would be left in it. Delete the note instead.")
        return AiChange.SaveNote(old, new.copy(updatedAt = millis(now)))
    }

    /** At its end, whatever is in it by now. */
    private fun AiFields.addTo(n: Note): AiChange {
        val items = items("items") ?: Checklist.fromText(text("text", 8_000).orEmpty()).takeIf { n.isChecklist }
        val lines = if (n.isChecklist || items != null) items.orEmpty().joinToString("\n") { it.asLine() } else text("text", 8_000).orEmpty()
        if (lines.isBlank()) throw Refused("Nothing to add")
        val new = if (n.isChecklist) n.copy(checklist = Checklist.encode(n.items + items.orEmpty())) else n.copy(body = listOf(n.body.trimEnd(), lines).filter { it.isNotEmpty() }.joinToString("\n"))
        if (new.preview.length > MOST_TEXT) throw Refused("The note would be too long")
        return AiChange.SaveNote(n, new.copy(updatedAt = millis(now)), lines)
    }

    /** As PLANR writes it when a checklist becomes text. */
    private fun ChecklistItem.asLine() = (if (done) "☑ " else "") + text

    private fun millis(t: LocalDateTime) = ReminderTime.toMillis(t, zone)

    private companion object {
        /** As long as the forms let a name be. */
        const val LIST = 24
        const val GROUP = 30
        const val MOST_TEXT = 20_000
    }
}
