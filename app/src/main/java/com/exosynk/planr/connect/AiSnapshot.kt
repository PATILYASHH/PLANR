package com.exosynk.planr.connect

import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.alarm.AlarmScheduler
import com.exosynk.planr.alarm.AlarmTime
import com.exosynk.planr.alarm.DismissChallenge
import com.exosynk.planr.alarm.skips
import com.exosynk.planr.alarm.time
import com.exosynk.planr.notes.Note
import com.exosynk.planr.phone.Radio
import com.exosynk.planr.reminder.AlertStyle
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.routine.Action
import com.exosynk.planr.routine.Routine
import com.exosynk.planr.routine.RoutineText
import com.exosynk.planr.routine.Trigger
import com.exosynk.planr.routine.triggerOf
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.ui.theme.hueOf
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * What AI apps can read about PLANR: only what the person chose to share. CONECTR takes it to their
 * account as it is. Everything that came after PLANR 0.9 is something an older CONECTR leaves alone.
 */
object AiSnapshot {

    /** Of what is done, only the latest. */
    private const val MOST_DONE = 200

    /** How much of a note goes out. */
    const val NOTE = 4_000

    /** @param needs what a routine still needs before it works, with or without the names of places, networks and devices. */
    fun build(w: AiWorld, c: AiChoices, t: TimeText, now: LocalDateTime, zone: ZoneId, needs: (Routine, Boolean) -> List<String>): JSONObject {
        val root = JSONObject()
            .put("format", PlanrAi.FORMAT).put("version", PlanrAi.VERSION)
            .put("updatedAt", now.atZone(zone).toInstant().toEpochMilli())
            .put("actions", AiAction.entries.map { it.id }.toJson())
            .put("without", AiAction.entries.filter { !c.asksFirst(it) }.map { it.id }.toJson())
            .put("sees", JSONObject().put("reminders", c.reminders).put("alarms", c.alarms).put("names", c.names))
            .put("look", JSONObject().put("theme", w.style.name.lowercase()).put("mode", w.mode.title.lowercase()))
            // An older CONECTR expects these three, so they are there even when they are empty.
            .put("lists", (if (c.reminders) w.lists else emptyList()).map { JSONObject().put("id", it.id).put("name", it.name).put("colour", hueOf(it.color).name.lowercase()) }.toJson())
            .put("reminders", (if (c.reminders) reminders(w) else emptyList()).map { reminder(it, zone) }.toJson())
        if (c.alarms) {
            val groups = w.groups.associateBy { it.id }
            root.put("alarms", w.alarms.map { alarm(it, AlarmScheduler.isArmed(it, groups), now, zone) }.toJson())
                .put("alarmGroups", w.groups.map { JSONObject().put("id", it.id).put("name", it.name).put("on", it.enabled) }.toJson())
                .put("routines", w.routines.map { routine(it, w, c.names, t, needs(it, c.names)) }.toJson())
        }
        if (c.alarms || c.names) root.put("routineKit", kit(w, c.names))
        // Notes last, newest first, as many as fit.
        var room = PlanrAi.MAX_CHARS - root.toString().length - 32
        val notes = if (c.reminders) w.notes.filterNot { it.archived || it.isEmpty }.sortedByDescending { it.updatedAt } else emptyList()
        return root.put("notes", notes.asSequence().map(::note).takeWhile { room -= it.toString().length + 1; room >= 0 }.toList().toJson())
    }

    private fun reminders(w: AiWorld): List<Reminder> {
        val (done, open) = w.reminders.partition { it.completed }
        return open + done.sortedByDescending { it.completedAt ?: 0L }.take(MOST_DONE)
    }

    private fun reminder(r: Reminder, zone: ZoneId) = JSONObject()
        .put("id", r.id).put("title", r.title).put("notes", r.notes.ifBlank { null } ?: JSONObject.NULL)
        .put("dueAt", r.dueAt ?: JSONObject.NULL).put("allDay", r.allDay).put("listId", r.categoryId ?: JSONObject.NULL)
        .put("completed", r.completed).put("repeat", r.repeatRule.name.lowercase())
        .apply {
            // As the phone's own clock says it: an AI app doesn't know where the phone is.
            r.dueAt?.let { Instant.ofEpochMilli(it).atZone(zone).truncatedTo(ChronoUnit.MINUTES) }
                ?.let { put("due", if (r.allDay) it.toLocalDate().toString() else it.toOffsetDateTime().toString()) }
            if (r.fromXpenc) put("xpenc", true)
            if (r.earlyMinutes > 0) put("early", r.earlyMinutes)
            if (r.style == AlertStyle.ALARM) put("rings", true)
            if (r.pinned) put("pinned", true)
        }

    private fun alarm(a: Alarm, armed: Boolean, now: LocalDateTime, zone: ZoneId) = JSONObject()
        .put("id", a.id).put("name", a.label).put("time", a.time.toString())
        .apply {
            if (a.isRepeating) put("days", AiFields.days(a.daysMask)) else a.date?.let { put("date", it) }
            a.groupId?.let { put("groupId", it) }
            if (armed) AlarmTime.next(a, now, zone)?.let { put("next", it.toString()) }
            a.skips(now, zone)?.let { put("skips", it.toString()) }
        }
        .put("on", a.enabled)
        .put("snooze", if (a.snoozeEnabled) a.snoozeMinutes else 0).put("snoozeTimes", a.snoozeRepeat)
        .put("volume", a.volume).put("sound", when (a.sound) { null -> "phone"; Alarm.SILENT -> "none"; else -> "own" })
        .put("startQuietly", a.gradualVolume).put("readAloud", a.readAloud)
        .put("vibrate", a.vibrate).put("pattern", a.pattern.name.lowercase())
        .put("stopBySums", a.challenge == DismissChallenge.MATH).put("planAfter", a.morningBrief)

    private fun routine(r: Routine, w: AiWorld, names: Boolean, t: TimeText, needs: List<String>): JSONObject {
        val trigger = r.parsedTrigger
        val steps = r.parsedActions
        val ai = AiRoutine(w, r)
        val labels = w.labels(t)
        return JSONObject().put("id", r.id).put("name", r.name)
            // One that is run by hand has no switch.
            .apply { if (trigger != Trigger.Manual) put("on", r.enabled) }
            .put("running", r.id in w.running)
            .put("when", RoutineText.trigger(if (names) trigger else trigger.unnamed(), labels))
            .put("then", RoutineText.actions(if (names) steps else steps.map { it.unnamed() }, labels))
            .put("match", if (trigger.needsAll) "all" else "any")
            .put("conditions", ai.conditions(trigger, names)).put("steps", ai.steps(steps, names))
            .put("putBack", r.undoOnEnd)
            .apply { if (needs.isNotEmpty()) put("needs", needs.toJson()) }
    }

    /** As a routine says it before something was chosen: "a place", "a device", "a network". */
    private fun Trigger.unnamed(): Trigger = when (this) {
        is Trigger.Several -> triggerOf(parts.map { it.unnamed() }, all)
        is Trigger.Place -> copy(name = "")
        is Trigger.Bluetooth -> copy(name = "")
        is Trigger.Wifi -> copy(name = "")
        is Trigger.TagTapped -> if (uid == null) this else Trigger.TagTapped(uid = "")
        else -> this
    }

    private fun Action.unnamed(): Action = when (this) {
        is Action.JoinWifi -> copy(name = "")
        is Action.ConnectDevice -> copy(name = "")
        is Action.OnDevice -> copy(value = "")
        else -> this
    }

    /** What a routine can use on this phone. */
    private fun kit(w: AiWorld, names: Boolean) = JSONObject()
        .put("oneTap", Radio.entries.filterNot(w.bySelf).map { it.name.lowercase() }.toJson())
        .put("places", ready(w.whyNoPlaces).apply { if (names && w.whyNoPlaces == null) put("names", w.places.map { it.name }.toJson()) })
        .put("tags", ready(w.tagsHidden).apply { if (names && w.tagsHidden == null) put("names", w.tags.map { it.name ?: it.uid }.toJson()) })
        .put("computer", ready(w.computerMissing))
        .apply {
            if (!names) return@apply
            put("devices", w.devices.map { JSONObject().put("name", it.name).put("playsSound", it.plays) }.toJson())
            w.devicesHidden?.let { put("devicesWhy", it) }
            put("networks", w.networks.toJson())
        }

    private fun ready(whyNot: String?) = JSONObject().put("ready", whyNot == null).apply { if (whyNot != null) put("why", whyNot) }

    private fun note(n: Note) = JSONObject()
        .put("id", n.id).put("title", n.title).put("body", n.preview.cut(NOTE)).put("updatedAt", n.updatedAt)
        .apply {
            if (n.isChecklist) put("items", n.items.take(AiFields.MOST_ITEMS).map { JSONObject().put("text", it.text.cut(AiFields.LONGEST_ITEM)).put("done", it.done) }.toJson())
            if (n.pinned) put("pinned", true)
            if (n.isCut) put("cut", true)
        }

    private fun List<Any>.toJson() = JSONArray(this)
}

/** Whether AI apps see only the beginning of it. What they can't read they may not replace. */
internal val Note.isCut: Boolean
    get() = if (isChecklist) items.size > AiFields.MOST_ITEMS || items.any { it.text.length > AiFields.LONGEST_ITEM } else body.length > AiSnapshot.NOTE
