package com.exosynk.planr.smart

import android.content.Context
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.alarm.AlarmTime
import com.exosynk.planr.alarm.Alarms
import com.exosynk.planr.notes.Note
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderContact
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.reminder.Reminders
import com.exosynk.planr.reminder.Repeat
import com.exosynk.planr.routine.Routine
import com.exosynk.planr.routine.Trigger
import com.exosynk.planr.routine.triggerOf
import com.exosynk.planr.time.EVERY_DAY
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.time.dayBit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** Hands what was typed to the form that is opened next, which takes it once. */
object Drafts {
    var reminder: Reminder? = null
    var alarm: Alarm? = null
    var note: Note? = null
    var routine: Routine? = null
}

/** From a typed sentence to something in the planner. */
object SmartAdd {

    /** @param day the day being looked at, which is meant when the text names none. A day that is over can't be. */
    fun read(text: String, now: LocalDateTime, day: LocalDate? = null): SmartResult =
        SmartParser.parse(text, now, day?.takeIf { it.isAfter(now.toLocalDate()) })

    fun canAdd(r: SmartResult): Boolean = r.typed.isNotEmpty() && (r.kind != SmartKind.ALARM || r.at != null)

    /** What was understood, to check before adding it: "Reminder, tomorrow at 18:00". */
    fun understood(r: SmartResult, t: TimeText, now: LocalDateTime): String = when (r.kind) {
        SmartKind.NOTE -> "Note"
        SmartKind.REMINDER -> listOfNotNull(
            "Reminder",
            r.at?.let { t.at(it, r.allDay, now, inSentence = true) } ?: "no date",
            r.repeat.title.lowercase().takeIf { r.repeat != Repeat.NONE },
        ).joinToString(", ")
        SmartKind.ALARM -> when {
            r.at == null -> "Alarm. Add a time, like \"at 6:30\""
            days(r) != 0 -> "Alarm at ${t.time(r.at.toLocalTime())}, ${t.days(days(r), inSentence = true)}"
            else -> "Alarm, ${t.at(r.at, false, now, inSentence = true)}"
        }
    }

    /** Adds it, and returns what to tell the person. */
    suspend fun add(context: Context, r: SmartResult, contact: ReminderContact?): String {
        val now = LocalDateTime.now()
        return when (r.kind) {
            SmartKind.REMINDER -> {
                val made = reminder(r, contact, now).let { if (r.at == null) it.copy(dueAt = null) else it }
                Reminders.save(context, made)
                "Added: ${made.title}" + (r.at?.let { ", " + TimeText.of(context).at(it, r.allDay, now, inSentence = true) } ?: "")
            }
            SmartKind.ALARM -> {
                val made = alarm(r, now)
                Alarms.save(context, made)
                AlarmTime.next(made, now)?.let { AlarmTime.untilText(now, it) } ?: "Alarm added"
            }
            SmartKind.NOTE -> {
                PlanrApp.instance.db.noteDao().upsert(note(r))
                "Note added"
            }
        }
    }

    /** Adds it, also when the screen that asked is gone by then, and hands over what to tell the person. */
    fun addAndSay(r: SmartResult, contact: ReminderContact?, say: (String) -> Unit) {
        val app = PlanrApp.instance
        app.appScope.launch {
            val said = add(app, r, contact)
            withContext(Dispatchers.Main) { say(said) }
        }
    }

    // ── Any of them can also become something else than it sounded like ──

    /** Without a date in the text, it starts at the next full hour. */
    fun reminder(r: SmartResult, contact: ReminderContact?, now: LocalDateTime): Reminder = Reminder(
        title = r.title.ifBlank { r.typed },
        dueAt = ReminderTime.toMillis(r.at ?: now.truncatedTo(ChronoUnit.HOURS).plusHours(1)),
        allDay = r.allDay,
        repeat = r.repeat.name,
    ).withContact(contact)

    fun alarm(r: SmartResult, now: LocalDateTime): Alarm {
        val days = days(r)
        val made = Alarm(label = r.title, daysMask = days).let { if (r.at == null || r.allDay) it else it.copy(hour = r.at.hour, minute = r.at.minute) }
        val day = r.at?.toLocalDate()
        // Only one that isn't for the next time the clock gets there needs its date.
        return if (days != 0 || day == null || day == AlarmTime.next(made, now)?.toLocalDate()) made else made.copy(date = day.toString())
    }

    /** "Every week", without saying which day, is the day it is for. */
    private fun days(r: SmartResult): Int = when {
        r.alarmDays != 0 || r.repeat != Repeat.WEEKLY || r.at == null -> r.alarmDays
        else -> dayBit(r.at.dayOfWeek)
    }

    /** A note keeps every word, a date too. */
    fun note(r: SmartResult): Note {
        val (title, body) = if (r.kind == SmartKind.NOTE) r.title to r.body else SmartParser.asNote(r.typed)
        return Note(title = title, body = body)
    }

    /** Without a time in the text it has no condition yet. */
    fun routine(r: SmartResult): Routine {
        val time = r.at?.takeIf { !r.allDay }?.let { at -> Trigger.Time(at.hour * 60 + at.minute, days = days(r).takeIf { it != 0 } ?: EVERY_DAY) }
        return Routine.of(r.title.take(40), triggerOf(listOfNotNull(time), all = true), emptyList())
    }
}
