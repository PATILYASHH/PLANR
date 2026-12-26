package com.exosynk.planr.ui.search

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.alarm.AlarmGroup
import com.exosynk.planr.alarm.about
import com.exosynk.planr.alarm.name
import com.exosynk.planr.alarm.time
import com.exosynk.planr.notes.Note
import com.exosynk.planr.notes.name
import com.exosynk.planr.notes.shortened
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderCategory
import com.exosynk.planr.reminder.ReminderGroup
import com.exosynk.planr.reminder.isLate
import com.exosynk.planr.reminder.whenText
import com.exosynk.planr.routine.Routine
import com.exosynk.planr.routine.RoutineText
import com.exosynk.planr.routine.rememberLabels
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.ui.components.Bit
import com.exosynk.planr.ui.components.CardRows
import com.exosynk.planr.ui.components.DetailLine
import com.exosynk.planr.ui.components.IconAction
import com.exosynk.planr.ui.components.ItemRow
import com.exosynk.planr.ui.components.PlanrCard
import com.exosynk.planr.ui.components.PlanrField
import com.exosynk.planr.ui.components.PlanrPage
import com.exosynk.planr.ui.components.SectionHead
import com.exosynk.planr.ui.components.rememberNow
import com.exosynk.planr.ui.components.timeColumn
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.PlanrTheme
import com.exosynk.planr.ui.theme.hueOf
import kotlinx.coroutines.flow.combine
import java.time.LocalDateTime
import java.time.ZoneId

private class Everything(
    val reminders: List<Reminder>, val lists: List<ReminderCategory>, val notes: List<Note>,
    val alarms: List<Alarm>, val groups: List<AlarmGroup>, val routines: List<Routine>,
)

/** Finds a word in everything there is, done and archived too. */
@Composable
fun SearchScreen(modifier: Modifier, open: (String) -> Unit, onBack: () -> Unit, clock: () -> LocalDateTime = LocalDateTime::now) {
    val db = PlanrApp.instance.db
    // Null until it is read: "Nothing matches" would flash by first.
    val everything by remember {
        val planned = combine(db.reminderDao().observeAll(), db.reminderCategoryDao().observeAll(), db.noteDao().observeAll(), ::Triple)
        combine(planned, db.alarmDao().observeAll(), db.alarmGroupDao().observeAll(), db.routineDao().observeAll()) { (reminders, lists, notes), alarms, groups, routines ->
            Everything(reminders, lists, notes, alarms, groups, routines)
        }
    }.collectAsState(null)
    var query by rememberSaveable { mutableStateOf("") }
    val field = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // Not on the way back from what was found: the keyboard would cover the rest of it.
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!opened) field.requestFocus()
        opened = true
    }

    PlanrPage("Search", onBack, modifier, below = {
        PlanrField(
            "What are you looking for?", query, { query = it.take(80) }, Modifier.focusRequester(field), placeholder = "A word or a time",
            keyboard = KeyboardOptions(imeAction = ImeAction.Search), actions = KeyboardActions(onSearch = { keyboard?.hide() }),
            trailing = if (query.isEmpty()) null else ({ IconAction(Glyph.CLOSE, "Clear", { query = ""; field.requestFocus() }) }),
        )
    }, read = everything != null) {
        val word = query.trim()
        if (word.isEmpty()) Said("Finds reminders, notes, alarms and routines") else everything?.let { Results(word, it, rememberNow(clock), open) }
    }
}

/** Read out when it changes, as the list below the keyboard doesn't show that it did. */
@Composable
private fun Said(text: String) = Text(
    text, Modifier.padding(horizontal = 4.dp, vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
    style = PlanrTheme.type.body, color = PlanrTheme.look.muted,
)

@Composable
private fun ColumnScope.Results(word: String, all: Everything, now: LocalDateTime, open: (String) -> Unit) {
    val t = TimeText.of(LocalContext.current)
    fun String.fits() = contains(word, ignoreCase = true)
    val reminders = remember(word, all) { all.reminders.filter { it.title.fits() || it.notes.fits() || it.contactName.orEmpty().fits() } }
    // What was put away comes last, as what is done does.
    val notes = remember(word, all) { all.notes.filter { it.title.fits() || it.lines.any { line -> line.fits() } }.sortedBy { it.archived } }
    val alarms = remember(word, all, t.is24Hour) { all.alarms.filter { it.label.fits() || t.time(it.time).fits() } }
    val routines = remember(word, all) { all.routines.filter { it.name.fits() } }

    val count = reminders.size + notes.size + alarms.size + routines.size
    Said(if (count == 0) "Nothing matches \"$word\"" else "$count found")
    Section("Reminders", reminders, { it.id }) { r ->
        val zone = ZoneId.systemDefault()
        val list = all.lists.firstOrNull { it.id == r.categoryId }
        // No section says here that it is late.
        val at = r.whenText(if (r.completed) ReminderGroup.DONE else ReminderGroup.PINNED, t, now, zone)
        val where = if (r.title.fits()) null else r.contactName?.takeIf { it.fits() } ?: r.notes.lineSequence().firstOrNull { it.fits() }
        Hit(
            r.title, { open("reminder:${r.id}") }, done = r.completed,
            Bit(at, warn = !r.completed && r.isLate(now, zone)), list?.let { Bit(it.name, hueOf(it.color)) }, where?.let { Bit(shortened(it)) },
        )
    }
    Section("Notes", notes, { it.id }) { n ->
        val where = (n.lines.firstOrNull { it.fits() } ?: n.lines.firstOrNull())?.takeIf { it != n.name }
        Hit(n.name, { open("note:${n.id}") }, done = false, Bit("Archived").takeIf { n.archived }, where?.let { Bit(shortened(it)) })
    }
    val times = timeColumn(alarms.map { t.time(it.time) })
    Section("Alarms", alarms, { it.id }) { a ->
        ItemRow(
            a.name, { open("alarm:${a.id}") }, time = t.time(a.time), timeWidth = times,
            detail = { DetailLine(Bit(a.about(t, now, all.groups.firstOrNull { it.id == a.groupId }))) },
        )
    }
    val labels = rememberLabels(all.alarms, all.groups)
    Section("Routines", routines, { it.id }) { r ->
        Hit(r.name, { open("routine:${r.id}") }, done = false, Bit("Off").takeIf { !r.enabled }, Bit(RoutineText.trigger(r.parsedTrigger, labels)))
    }
}

/** What there is to read in it, whether text or a list. */
private val Note.lines: List<String>
    get() = (if (isChecklist) items.map { it.text } else body.lines()).map { it.trim() }.filter { it.isNotEmpty() }

@Composable
private fun <T> Section(name: String, found: List<T>, id: (T) -> Any, row: @Composable (T) -> Unit) {
    if (found.isEmpty()) return
    Column {
        SectionHead(name, top = 16.dp)
        PlanrCard { CardRows(found, id, row = row) }
    }
}

@Composable
private fun Hit(title: String, onClick: () -> Unit, done: Boolean, vararg about: Bit?) =
    ItemRow(title, onClick, done = done, detail = { DetailLine(*about.filterNotNull().toTypedArray()) })
