package com.exosynk.planr.reminder

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.data.Backup
import com.exosynk.planr.notes.Note
import com.exosynk.planr.notes.name
import com.exosynk.planr.smart.ContactBar
import com.exosynk.planr.smart.ContactSheet
import com.exosynk.planr.smart.Drafts
import com.exosynk.planr.smart.SmartAdd
import com.exosynk.planr.smart.SmartResult
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.ui.components.ButtonKind
import com.exosynk.planr.ui.components.ChoiceRow
import com.exosynk.planr.ui.components.ChoiceSheet
import com.exosynk.planr.ui.components.DateSheet
import com.exosynk.planr.ui.components.FormNote
import com.exosynk.planr.ui.components.FormPage
import com.exosynk.planr.ui.components.PickRow
import com.exosynk.planr.ui.components.PlanrButton
import com.exosynk.planr.ui.components.PlanrCard
import com.exosynk.planr.ui.components.PlanrField
import com.exosynk.planr.ui.components.PlanrSheet
import com.exosynk.planr.ui.components.RowLine
import com.exosynk.planr.ui.components.SectionHead
import com.exosynk.planr.ui.components.SwitchRow
import com.exosynk.planr.ui.components.TimeSheet
import com.exosynk.planr.ui.components.formSaver
import com.exosynk.planr.ui.components.rememberNow
import com.exosynk.planr.ui.theme.Glyph
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

private val KeptReminder = formSaver(Backup::json, Backup::reminder)

/** The rows that open something to choose from. */
private enum class Choosing { DATE, TIME, REPEAT, HOW, BEFORE, LIST, CONTACT }

/**
 * Makes a reminder, or changes the one with [reminderId].
 *
 * @param fromNoteId the note a new one is about: it gives the title, and the two are linked.
 */
@Composable
fun ReminderEditor(
    modifier: Modifier,
    reminderId: Long,
    fromNoteId: Long?,
    onOpenNote: (Long) -> Unit,
    onDone: () -> Unit,
    clock: () -> LocalDateTime = LocalDateTime::now,
) {
    val app = PlanrApp.instance
    val t = TimeText.of(LocalContext.current)
    val now = rememberNow(clock)
    val today = now.toLocalDate()
    val zone = ZoneId.systemDefault()
    val lists by remember { app.db.reminderCategoryDao().observeAll() }.collectAsState(emptyList())
    // How it was, and how it is in the form.
    var before by rememberSaveable(stateSaver = KeptReminder) { mutableStateOf<Reminder?>(null) }
    var form by rememberSaveable(stateSaver = KeptReminder) { mutableStateOf<Reminder?>(null) }
    var titleTyped by rememberSaveable { mutableStateOf(false) }
    var choosing by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        // Still there after the phone was turned, and on the way back from its note.
        if (form != null) return@LaunchedEffect
        val blank = Reminder(title = "", dueAt = ReminderTime.toMillis(nextHour(clock())))
        val draft = Drafts.reminder
        Drafts.reminder = null
        before = when {
            reminderId != 0L -> app.db.reminderDao().get(reminderId) ?: return@LaunchedEffect onDone()
            fromNoteId != null -> app.db.noteDao().get(fromNoteId)?.let { blank.copy(title = it.name.take(120), noteId = it.id) } ?: blank
            else -> blank
        }
        // Made a moment earlier, which alone isn't a change.
        form = draft?.takeIf { reminderId == 0L }?.copy(createdAt = blank.createdAt) ?: before
    }
    val r = form ?: return
    fun set(how: Reminder.() -> Reminder) { form = form?.how() }
    val due = r.dueAt?.let { ReminderTime.toLocal(it, zone) }
    val note by produceState<Note?>(null, r.noteId) { value = r.noteId?.let { app.db.noteDao().get(it) } }
    val choose = { what: Choosing -> { choosing = what.name } }

    FormPage(
        if (reminderId == 0L) "New reminder" else "Edit reminder",
        changed = r != before, canSave = r.title.isNotBlank(),
        onSave = { Reminders.save(app, r.copy(title = r.title.trim(), completed = false, completedAt = null)) },
        onLeave = onDone, modifier,
    ) {
        if (r.fromXpenc) FormNote("From XPENC, through CONECTR. XPENC keeps the name and date up to date, so edit those in XPENC. Pay or mark it paid there too.")
        if (r.completed) FormNote("${r.doneText(t, now, zone)}. Saving it puts it back on your list.")
        PlanrField(
            "Title", r.title, { titleTyped = true; set { copy(title = it.take(120)) } }, Modifier.padding(top = 12.dp),
            placeholder = "What do you want to remember?",
        )
        if (titleTyped) FromTitle(r, due, now, t, ::set)

        SectionHead("When")
        PlanrCard(padding = PaddingValues(0.dp)) {
            PickRow("Date", due?.let { t.date(it.toLocalDate(), today) } ?: "No date", choose(Choosing.DATE))
            if (due != null) {
                if (!r.allDay) {
                    RowLine()
                    PickRow("Time", t.time(due.toLocalTime()), choose(Choosing.TIME))
                }
                RowLine()
                val at = t.time(LocalTime.of(Reminder.ALL_DAY_ALERT_HOUR, 0))
                SwitchRow("All day", r.allDay, { set { copy(allDay = it) } }, detail = "Reminds you at $at".takeIf { r.allDay })
                RowLine()
                PickRow("Repeat", r.repeatRule.title, choose(Choosing.REPEAT))
            }
        }
        if (due != null) {
            if (!r.completed && r.repeatRule == Repeat.NONE && r.isLate(now, zone)) FormNote("This is in the past, so PLANR won't remind you.", warn = true)
            SectionHead("Alert")
            PlanrCard(padding = PaddingValues(0.dp)) {
                PickRow("How", r.style.title, choose(Choosing.HOW))
                RowLine()
                PickRow("Also remind me", beforehand(r.earlyMinutes), choose(Choosing.BEFORE))
            }
        }
        SectionHead("More")
        PlanrCard(padding = PaddingValues(0.dp)) {
            PickRow("List", lists.firstOrNull { it.id == r.categoryId }?.name ?: "No list", choose(Choosing.LIST))
            RowLine()
            PickRow("Contact", r.contact?.said ?: "Nobody", choose(Choosing.CONTACT))
            note?.let {
                RowLine()
                PickRow("Note", it.name, { onOpenNote(it.id) })
            }
            RowLine()
            SwitchRow("Pin to top", r.pinned, { set { copy(pinned = it) } })
        }
        PlanrField("Details (optional)", r.notes, { set { copy(notes = it.take(1000)) } }, Modifier.padding(top = 20.dp), lines = 3)
        if (reminderId != 0L) {
            PlanrButton(
                "Delete reminder", { app.appScope.launch { Reminders.deleteWithUndo(app, before ?: r) }; onDone() },
                Modifier.padding(top = 24.dp), kind = ButtonKind.DANGER, icon = Glyph.DELETE, wide = true,
            )
        }
    }

    val done = { choosing = null }
    when (Choosing.entries.firstOrNull { it.name == choosing }) {
        Choosing.DATE -> DateSheet(due?.toLocalDate(), today, { day -> set { copy(dueAt = day?.let { ReminderTime.toMillis(it.atTime(due?.toLocalTime() ?: timeOn(it, now)), zone) }) } }, done)
        Choosing.TIME -> if (due != null) TimeSheet(due.toLocalTime(), { set { copy(dueAt = ReminderTime.toMillis(due.toLocalDate().atTime(it), zone)) } }, done)
        Choosing.REPEAT -> ChoiceSheet("Repeat", Repeat.entries.map { it.title }, r.repeatRule.ordinal, { set { copy(repeat = Repeat.entries[it].name) } }, done)
        Choosing.HOW -> PlanrSheet("How to remind you", done) { close ->
            Column(Modifier.selectableGroup()) {
                AlertStyle.entries.forEach { ChoiceRow(it.title, it == r.style, it.detail) { close { set { copy(alertStyle = it.name) } } } }
            }
        }
        Choosing.BEFORE -> {
            val minutes = (listOf(0, 5, 10, 15, 30, 60, 24 * 60) + r.earlyMinutes).distinct().sorted()
            ChoiceSheet("Also remind me", minutes.map(::beforehand), minutes.indexOf(r.earlyMinutes), { set { copy(earlyMinutes = minutes[it]) } }, done)
        }
        Choosing.LIST -> ListChoice("List", lists, r.categoryId, { set { copy(categoryId = it?.id) } }, done)
        Choosing.CONTACT -> ContactSheet(r.contact, { set { withContact(it) } }, done)
        null -> Unit
    }
}

/** What was typed as a title may also say when it is and whom it is about. */
@Composable
private fun FromTitle(r: Reminder, due: LocalDateTime?, now: LocalDateTime, t: TimeText, set: (Reminder.() -> Reminder) -> Unit) {
    val read = remember(r.title, now) { SmartAdd.read(r.title, now) }
    if (read.saysMore(r, due)) {
        val what = listOfNotNull(read.at?.let { t.at(it, read.allDay, now, inSentence = true) }, read.repeat.often.takeIf { it.isNotEmpty() })
        PlanrButton(
            "Set " + what.joinToString(", "),
            {
                set {
                    copy(
                        title = read.title.ifBlank { title },
                        dueAt = read.at?.let { ReminderTime.toMillis(it) } ?: dueAt,
                        allDay = if (read.at != null) read.allDay else allDay,
                        repeat = if (read.repeat != Repeat.NONE) read.repeat.name else repeat,
                    )
                }
            },
            Modifier.padding(top = 10.dp), kind = ButtonKind.TONAL, icon = Glyph.SPARKLE,
        )
    }
    // Someone who was taken off again isn't put back.
    var unwanted by rememberSaveable { mutableStateOf(false) }
    val who = read.contact ?: return
    if (unwanted) return
    Box(Modifier.padding(top = 10.dp)) {
        ContactBar(who.nameQuery, who.action, r.contact, quiet = true) {
            if (it == null) unwanted = true
            set { withContact(it) }
        }
    }
}

/** Whether the title names another day, time or repeat than [r] has. */
private fun SmartResult.saysMore(r: Reminder, due: LocalDateTime?): Boolean {
    val otherTime = at != null && (due == null || allDay != r.allDay || at.toLocalDate() != due.toLocalDate() || (!allDay && at != due))
    return otherTime || (repeat != Repeat.NONE && repeat != r.repeatRule)
}

private fun nextHour(now: LocalDateTime): LocalDateTime = now.truncatedTo(ChronoUnit.HOURS).plusHours(1)

/** The time a day gets that had none before: the next full hour, but still on that day. */
private fun timeOn(day: LocalDate, now: LocalDateTime): LocalTime {
    val next = nextHour(now)
    return if (day == now.toLocalDate() && next.toLocalDate() != day) LocalTime.of(23, 59) else next.toLocalTime()
}

/** "10 min before", "1 day before". */
internal fun beforehand(minutes: Int): String = when {
    minutes <= 0 -> "No"
    minutes % (24 * 60) == 0 -> (minutes / (24 * 60)).let { if (it == 1) "1 day before" else "$it days before" }
    minutes % 60 == 0 -> (minutes / 60).let { if (it == 1) "1 hour before" else "$it hours before" }
    else -> "$minutes min before"
}
