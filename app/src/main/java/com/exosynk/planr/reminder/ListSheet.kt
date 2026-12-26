package com.exosynk.planr.reminder

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.connect.XpencDues
import com.exosynk.planr.ui.components.ButtonKind
import com.exosynk.planr.ui.components.ChipFlow
import com.exosynk.planr.ui.components.ChoiceRow
import com.exosynk.planr.ui.components.ConfirmDialog
import com.exosynk.planr.ui.components.HueDot
import com.exosynk.planr.ui.components.PlanrButton
import com.exosynk.planr.ui.components.PlanrChip
import com.exosynk.planr.ui.components.PlanrField
import com.exosynk.planr.ui.components.PlanrSheet
import com.exosynk.planr.ui.components.SectionHead
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.Hue
import com.exosynk.planr.ui.theme.PlanrTheme
import com.exosynk.planr.ui.theme.hueOf
import com.exosynk.planr.ui.widget.PlanrWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Makes a list, or changes [list]. */
@Composable
fun ListSheet(list: ReminderCategory?, onSaved: (ReminderCategory) -> Unit, onDismiss: () -> Unit) {
    val app = PlanrApp.instance
    val dao = app.db.reminderCategoryDao()
    val lists by remember { dao.observeAll() }.collectAsState(emptyList())
    val others = lists.filter { it.id != list?.id }
    var name by rememberSaveable { mutableStateOf(list?.name ?: "") }
    var hueName by rememberSaveable { mutableStateOf(list?.let { hueOf(it.color).name }) }
    // A new list starts with a colour that no other has, as long as there is one.
    val hue = Hue.entries.firstOrNull { it.name == hueName } ?: Hue.entries.firstOrNull { h -> others.none { hueOf(it.color) == h } } ?: Hue.BLUE
    val sameName = others.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }
    val reminders by remember { app.db.reminderDao().observeAll() }.collectAsState(null)
    var deleting by rememberSaveable { mutableStateOf(false) }

    PlanrSheet(if (list == null) "New list" else "Edit list", onDismiss) { close ->
        if (list?.name == XpencDues.CATEGORY_NAME) {
            Text("XPENC's dues come into this list, so it keeps its name.", Modifier.padding(horizontal = 4.dp), style = PlanrTheme.type.body, color = PlanrTheme.look.muted)
        } else {
            PlanrField(
                "Name", name, { name = it.take(24) }, Modifier.padding(top = 4.dp), placeholder = "Home, Work, Groceries",
                error = sameName?.let { "There is already a list called ${it.name}" },
            )
        }
        SectionHead("Colour") { HueDot(hue, 20.dp) }
        ChipFlow { Hue.entries.forEach { h -> PlanrChip(h.title, { hueName = h.name }, selected = h == hue, dot = h) } }
        PlanrButton(
            "Save list",
            {
                val saved = (list ?: ReminderCategory(name = "", color = 0)).copy(name = name.trim())
                    // What came from elsewhere keeps its own shade until another colour is picked.
                    .let { if (list != null && hue == hueOf(list.color)) it else it.copy(color = hue.stored) }
                close {
                    app.appScope.launch {
                        val row = dao.upsert(saved)
                        withContext(Dispatchers.Main) { onSaved(if (list != null) saved else saved.copy(id = row)) }
                    }
                }
            },
            Modifier.padding(top = 16.dp), wide = true, enabled = name.isNotBlank() && sameName == null,
        )
        if (list != null) PlanrButton("Delete list", { deleting = true }, Modifier.padding(top = 10.dp), kind = ButtonKind.DANGER, icon = Glyph.DELETE, wide = true)
        val onIt = reminders?.count { it.categoryId == list?.id }
        if (deleting && list != null && onIt != null) {
            ConfirmDialog(
                "Delete the list ${list.name}?",
                whatStays(onIt),
                "Delete list",
                onConfirm = {
                    deleting = false
                    close {
                        app.appScope.launch {
                            app.db.reminderDao().uncategorize(list.id)
                            dao.delete(list.id)
                            PlanrWidget.refresh(app)
                        }
                    }
                },
                onDismiss = { deleting = false }, danger = true,
            )
        }
    }
}

/** What happens to the reminders of a list that is deleted. */
internal fun whatStays(reminders: Int): String = when (reminders) {
    0 -> "There is nothing on it."
    1 -> "Its reminder stays, without a list."
    else -> "Its $reminders reminders stay, without a list."
}

/** Which list something is on; a new one can be made on the way. */
@Composable
fun ListChoice(title: String, lists: List<ReminderCategory>, selected: Long?, onPick: (ReminderCategory?) -> Unit, onDismiss: () -> Unit) {
    var making by rememberSaveable { mutableStateOf(false) }
    if (making) return ListSheet(null, onPick, onDismiss)
    PlanrSheet(title, { if (!making) onDismiss() }) { close ->
        Column(Modifier.selectableGroup()) {
            ChoiceRow("No list", selected = lists.none { it.id == selected }) { close { onPick(null) } }
            lists.forEach { ChoiceRow(it.name, selected = it.id == selected, dot = hueOf(it.color)) { close { onPick(it) } } }
        }
        PlanrButton("New list", { close { making = true } }, Modifier.fillMaxWidth().heightIn(min = 56.dp), kind = ButtonKind.TONAL, icon = Glyph.ADD)
    }
}
