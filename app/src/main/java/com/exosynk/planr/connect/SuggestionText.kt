package com.exosynk.planr.connect

import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderCategory
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.time.TimeText
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * What a suggestion would do, in PLANR's words. CONECTR's own summary is only used where PLANR
 * can't tell: what is accepted has to be what was read.
 *
 * @param problem why it can't be accepted, or null when it can.
 */
data class SuggestionText(val kind: String, val title: String, val detail: String, val problem: String? = null)

fun suggestionText(
    s: PlanrAi.Suggestion,
    reminders: List<Reminder>,
    lists: List<ReminderCategory>,
    t: TimeText,
    now: LocalDateTime,
    zone: ZoneId = ZoneId.systemDefault(),
): SuggestionText {
    fun whenAndWhere(r: Reminder) = (r.dueAt?.let { t.at(ReminderTime.toLocal(it, zone), r.allDay, now) } ?: "No date") +
        (lists.firstOrNull { it.id == r.categoryId }?.let { ", in ${it.name}" } ?: "")
    fun find(id: Long) = reminders.firstOrNull { it.id == id }
    val kind = when (s.action) {
        "add_reminder" -> "New reminder"
        "add_note" -> "New note"
        "complete_reminder" -> "Mark as done"
        "update_reminder" -> "Change a reminder"
        else -> "Something else"
    }
    if (!s.supported) return SuggestionText(kind, s.summary, "", "PLANR can't do this one yet")
    val change = try {
        PlanrAi.plan(s, ::find, { id -> lists.any { it.id == id } }, ReminderTime.toMillis(now, zone), zone)
    } catch (e: PlanrAi.ApplyException) {
        return SuggestionText(kind, s.summary, "", e.message)
    }
    return when (change) {
        is PlanrAi.Change.AddReminder -> change.reminder.let { r ->
            SuggestionText(kind, r.title, listOf(whenAndWhere(r), r.notes.started()).filter { it.isNotBlank() }.joinToString("\n"))
        }
        is PlanrAi.Change.AddNote -> SuggestionText(kind, change.note.title, change.note.body.started())
        is PlanrAi.Change.Complete -> find(change.id)!!.let { SuggestionText(kind, it.title, whenAndWhere(it)) }
        is PlanrAi.Change.Update -> {
            val new = change.reminder
            val old = find(new.id)!!
            SuggestionText(
                kind, old.title,
                listOfNotNull(
                    "New title: ${new.title}".takeIf { new.title != old.title },
                    "New time: ${t.at(ReminderTime.toLocal(new.dueAt ?: 0, zone), new.allDay, now)}".takeIf { new.dueAt != old.dueAt || new.allDay != old.allDay },
                    (if (new.notes.isBlank()) "Removes its details" else "New details: ${new.notes.started()}").takeIf { new.notes != old.notes },
                ).ifEmpty { listOf("Nothing changes") }.joinToString("\n"),
            )
        }
    }
}

/** Enough to know what it is about. */
private fun String.started() = if (length <= 280) this else take(280) + "…"
