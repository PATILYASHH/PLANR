package com.exosynk.planr.smart

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.exosynk.planr.reminder.ReminderContact
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.ui.components.NavRow
import com.exosynk.planr.ui.components.Pic
import com.exosynk.planr.ui.components.PlanrButton
import com.exosynk.planr.ui.components.PlanrCard
import com.exosynk.planr.ui.components.PlanrField
import com.exosynk.planr.ui.components.PlanrSheet
import com.exosynk.planr.ui.components.RowLine
import com.exosynk.planr.ui.components.SectionHead
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.Hue
import com.exosynk.planr.ui.theme.PlanrTheme
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Behind + on every tab, the Quick add tile and sharing to PLANR: type it the way you would say
 * it, or pick what to make and fill in its form.
 *
 * @param day the day being looked at, which new things are for. Null is no day in particular.
 * @param onAdded gets what to tell the person.
 * @param onOpen gets the form to open, see [com.exosynk.planr.ui.Pages]. What was typed is in [Drafts].
 */
@Composable
fun AddSheet(day: LocalDate?, initialText: String, onDismiss: () -> Unit, onAdded: (String) -> Unit, onOpen: (String) -> Unit) =
    PlanrSheet("Add to your day", onDismiss) { close ->
        AddForm(day, initialText, onAdd = { r, contact -> close { }; SmartAdd.addAndSay(r, contact, onAdded) }) { page -> close { onOpen(page) } }
    }

/** @param onOpen null leaves out the forms, as in the first run. */
@Composable
fun AddForm(day: LocalDate?, initialText: String, onAdd: (SmartResult, ReminderContact?) -> Unit, onOpen: ((String) -> Unit)?) {
    val look = PlanrTheme.look
    val t = TimeText.of(LocalContext.current)
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) { while (true) { delay(20_000); now = LocalDateTime.now() } }
    var text by rememberSaveable { mutableStateOf(initialText.trim().take(LONGEST)) }
    val read = remember(text, now, day) { SmartAdd.read(text, now, day) }
    // Another name is another person: nobody stays linked to it.
    var contact by remember(read.contact?.nameQuery) { mutableStateOf<ReminderContact?>(null) }
    // A second tap while the sheet is closing would add it twice.
    var added by remember { mutableStateOf(false) }

    fun add() {
        val r = SmartAdd.read(text, LocalDateTime.now(), day)
        if (added || !SmartAdd.canAdd(r)) return
        added = true
        onAdd(r, contact)
    }

    Column {
        val today = now.toLocalDate()
        if (day != null && day.isAfter(today)) {
            Text(
                "For ${t.day(day, today).let { if (day == today.plusDays(1)) it.lowercase() else it }}, unless you name another day.",
                Modifier.padding(start = 4.dp, end = 4.dp, bottom = 10.dp), style = look.type.detail, color = look.muted,
            )
        }
        PlanrField(
            "What do you want to plan?", text, { text = it.take(LONGEST) },
            placeholder = "Dentist on Friday at 4 pm",
            keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            actions = KeyboardActions(onDone = { add() }),
        )
        if (read.typed.isNotEmpty()) {
            Row(
                Modifier.padding(start = 4.dp, end = 4.dp, top = 12.dp, bottom = 14.dp).semantics { liveRegion = LiveRegionMode.Polite },
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                val icon = when (read.kind) {
                    SmartKind.REMINDER -> Glyph.SCHEDULE
                    SmartKind.ALARM -> Glyph.ALARM
                    SmartKind.NOTE -> Glyph.NOTE
                }
                Pic(icon, size = 20.dp, tint = look.muted, line = true)
                Text(SmartAdd.understood(read, t, now), style = look.type.body.copy(fontWeight = look.type.item.fontWeight), color = look.text)
            }
            read.contact?.takeIf { read.kind == SmartKind.REMINDER }?.let {
                ContactBar(it.nameQuery, it.action, contact) { picked -> contact = picked }
                Spacer(Modifier.height(14.dp))
            }
            PlanrButton("Add ${read.kind.name.lowercase()}", ::add, icon = Glyph.ADD, wide = true, enabled = SmartAdd.canAdd(read))
        }
        if (onOpen != null) {
            SectionHead("Or start with")
            PlanrCard {
                NavRow(Glyph.REMINDER, Hue.BLUE, "Reminder", "Tells you at a time you pick", {
                    Drafts.reminder = SmartAdd.reminder(read, contact, now)
                    onOpen("reminder:0")
                })
                RowLine()
                NavRow(Glyph.ALARM, Hue.ORANGE, "Alarm", "Rings until you stop it", {
                    Drafts.alarm = SmartAdd.alarm(read, now)
                    onOpen("alarm:0")
                })
                RowLine()
                NavRow(Glyph.NOTE, Hue.PURPLE, "Note", "Text or a checklist", {
                    Drafts.note = SmartAdd.note(read)
                    onOpen("note:0")
                })
                RowLine()
                NavRow(Glyph.ROUTINE, Hue.GREEN, "Routine", "Runs by itself at a set time", {
                    Drafts.routine = SmartAdd.routine(read)
                    onOpen("routine:0")
                })
            }
        }
    }
}

private const val LONGEST = 300
