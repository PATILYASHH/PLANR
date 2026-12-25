package com.exosynk.planr.notes

import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.reminder.isLate
import com.exosynk.planr.time.TimeText
import java.time.LocalDateTime
import java.time.ZoneId

/** Its title, or else the first words in it. */
val Note.name: String
    get() = title.ifBlank { (if (isChecklist) items.asSequence().map { it.text } else body.lineSequence()).firstOrNull { it.isNotBlank() }?.trim() ?: "Note" }

/** The last line of its card: how far a list is and when it reminds, or else when it was written. */
fun Note.foot(t: TimeText, now: LocalDateTime, reminders: List<Reminder>, zone: ZoneId): String {
    val done = items.takeIf { isChecklist && it.isNotEmpty() }?.let { "${it.count { i -> i.done }} of ${it.size} done" }
    val next = reminders.filter { !it.completed }.minWithOrNull(compareBy(nullsLast()) { it.dueAt })?.onCard(t, now, zone)
    val said = listOfNotNull(done, next).joinToString(", ").replaceFirstChar { it.uppercase() }
    return said.ifEmpty { t.past(ReminderTime.toLocal(updatedAt, zone).toLocalDate(), now.toLocalDate()) }
}

/** "reminder at 18:30", "reminder tomorrow at 09:00", "reminder overdue since yesterday". */
private fun Reminder.onCard(t: TimeText, now: LocalDateTime, zone: ZoneId): String {
    val at = dueAt?.let { ReminderTime.toLocal(it, zone) } ?: return "with a reminder"
    val isToday = at.toLocalDate() == now.toLocalDate()
    return "reminder " + when {
        isLate(now, zone) -> "overdue since " + if (isToday) t.time(at.toLocalTime()) else t.day(at.toLocalDate(), now.toLocalDate(), inSentence = true)
        isToday && !allDay -> "at " + t.time(at.toLocalTime())
        else -> t.at(at, allDay, now, inSentence = true)
    }
}

/** As much of [text] as a card has room for, up to the end of a word. */
internal fun shortened(text: String, most: Int = 160, lines: Int = 8): String {
    val whole = text.trimEnd()
    val few = whole.lineSequence().take(lines).joinToString("\n")
    if (few.length == whole.length && whole.length <= most) return whole
    if (few.length <= most) return few.trimEnd(*LOOSE_ENDS) + "…"
    val word = if (few[most].isWhitespace()) most else few.lastIndexOfAny(charArrayOf(' ', '\n', '\t'), most)
    val end = when {
        word > most / 2 -> word
        // Something as long as a web address: its beginning says more than leaving it out.
        few[most - 1].isHighSurrogate() -> most - 1
        else -> most
    }
    return few.take(end).trimEnd(*LOOSE_ENDS) + "…"
}

private val LOOSE_ENDS = charArrayOf(' ', '\n', '\t', ',', ';', ':', '.', '-')

// ── Saving ──────────────────────────────────────────────────────────────

/** As it is kept: without lines of a list that stayed empty. */
fun Note.tidy(): Note = copy(title = title.trim(), checklist = if (isChecklist) Checklist.encode(items.filter { it.text.isNotBlank() }) else checklist)

/** What there is to save of this note, which was [before] when it was opened, or null if nothing is new. Only what is written counts as editing it. */
fun Note.since(before: Note, now: Long): Note? {
    fun Note.written() = listOf(title, body, checklist, isChecklist)
    val was = before.tidy()
    val n = tidy()
    return (if (n.written() == was.written()) n.copy(updatedAt = before.updatedAt) else n.copy(updatedAt = now)).takeIf { it != was }
}

// ── From text to a list and back ────────────────────────────────────────

/** Each line becomes something to tick off. */
fun Note.asChecklist(): Note = copy(isChecklist = true, body = "", checklist = Checklist.encode(Checklist.fromText(body)))

/** Only what is done keeps its mark: turned into a list again, it still is. */
fun Note.asText(): Note = copy(
    isChecklist = false, checklist = "",
    body = (listOf(body) + items.map { (if (it.done) "☑ " else "") + it.text }).filter { it.isNotBlank() }.joinToString("\n"),
)
