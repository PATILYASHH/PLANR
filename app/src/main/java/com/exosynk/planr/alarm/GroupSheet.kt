package com.exosynk.planr.alarm

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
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
import com.exosynk.planr.ui.components.ButtonKind
import com.exosynk.planr.ui.components.ChoiceRow
import com.exosynk.planr.ui.components.FormNote
import com.exosynk.planr.ui.components.PlanrButton
import com.exosynk.planr.ui.components.PlanrField
import com.exosynk.planr.ui.components.PlanrSheet
import com.exosynk.planr.ui.theme.Glyph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Makes a group of alarms, or renames [group]. */
@Composable
fun GroupSheet(group: AlarmGroup?, onSaved: (AlarmGroup) -> Unit, onDismiss: () -> Unit) {
    val app = PlanrApp.instance
    val groups by remember { app.db.alarmGroupDao().observeAll() }.collectAsState(emptyList())
    var name by rememberSaveable { mutableStateOf(group?.name ?: "") }
    val sameName = groups.firstOrNull { it.id != group?.id && it.name.equals(name.trim(), ignoreCase = true) }

    PlanrSheet(if (group == null) "New group" else "Rename group", onDismiss) { close ->
        if (group == null) FormNote("One switch turns all alarms of a group on or off.")
        PlanrField(
            "Name", name, { name = it.take(30) }, Modifier.padding(top = 4.dp), placeholder = "Workdays, Holidays",
            error = sameName?.let { "There is already a group called ${it.name}" },
        )
        PlanrButton(
            "Save group",
            {
                val saved = (group ?: AlarmGroup(name = "")).copy(name = name.trim())
                close {
                    app.appScope.launch {
                        val id = Alarms.saveGroup(app, saved)
                        withContext(Dispatchers.Main) { onSaved(saved.copy(id = id)) }
                    }
                }
            },
            Modifier.padding(top = 16.dp), wide = true, enabled = name.isNotBlank() && sameName == null,
        )
    }
}

/**
 * Which group; a new one can be made on the way.
 *
 * @param none what it is called to have no group, where that is possible.
 */
@Composable
fun GroupChoice(title: String, groups: List<AlarmGroup>, selected: Long?, onPick: (AlarmGroup?) -> Unit, onDismiss: () -> Unit, none: String? = "No group") {
    var making by rememberSaveable { mutableStateOf(false) }
    if (making) return GroupSheet(null, onPick, onDismiss)
    PlanrSheet(title, { if (!making) onDismiss() }) { close ->
        Column(Modifier.selectableGroup()) {
            if (none != null) ChoiceRow(none, selected = groups.none { it.id == selected }) { close { onPick(null) } }
            groups.forEach { ChoiceRow(it.name, selected = it.id == selected) { close { onPick(it) } } }
        }
        PlanrButton("New group", { close { making = true } }, Modifier.fillMaxWidth().heightIn(min = 56.dp), kind = ButtonKind.TONAL, icon = Glyph.ADD)
    }
}
