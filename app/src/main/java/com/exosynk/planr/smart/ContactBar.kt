package com.exosynk.planr.smart

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.exosynk.planr.reminder.ContactAction
import com.exosynk.planr.reminder.ReminderContact
import com.exosynk.planr.ui.components.ButtonKind
import com.exosynk.planr.ui.components.ChoiceRow
import com.exosynk.planr.ui.components.GivingRow
import com.exosynk.planr.ui.components.HueTile
import com.exosynk.planr.ui.components.IconAction
import com.exosynk.planr.ui.components.PlanrButton
import com.exosynk.planr.ui.components.PlanrCard
import com.exosynk.planr.ui.components.PlanrField
import com.exosynk.planr.ui.components.Segmented
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.Hue
import com.exosynk.planr.ui.theme.PlanrTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Who came up for [name]. A new one for every look-up, so that two alike still count as two. */
private class Found(val name: String, val people: List<ContactMatch>)

/**
 * Links a contact to a reminder ("call Parth"), which then gets a button to call or message them.
 * The one person a name can only mean is linked right away; otherwise it asks.
 */
@Composable
fun ContactBar(query: String, action: ContactAction, selected: ReminderContact?, onSelect: (ReminderContact?) -> Unit) {
    val context = LocalContext.current
    val look = PlanrTheme.look
    var allowed by remember { mutableStateOf(Contacts.hasPermission(context)) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
    var name by remember(query) { mutableStateOf(query) }
    val found by produceState<Found?>(null, name, allowed) {
        if (allowed) value = Found(name, withContext(Dispatchers.IO) { Contacts.search(context, name) })
    }
    LaunchedEffect(found) {
        val f = found ?: return@LaunchedEffect
        if (selected == null && f.name == name) Contacts.clearMatch(f.people, name)?.let { onSelect(ReminderContact(it.name, it.number, action)) }
    }

    PlanrCard {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            if (selected != null) {
                GivingRow(
                    Modifier.fillMaxWidth(),
                    lead = { HueTile(Glyph.CONTACT, Hue.BLUE) },
                    side = { IconAction(Glyph.CLOSE, "Remove ${selected.name}", { onSelect(null) }) },
                    gap = 14.dp,
                ) {
                    Column {
                        Text("${selected.action.verb} ${selected.name}", style = look.type.item, color = look.text)
                        Text(selected.number, style = look.type.detail, color = look.muted)
                    }
                }
                Segmented(
                    ContactAction.entries.map { it.verb }, selected.action.ordinal, { onSelect(selected.copy(action = ContactAction.entries[it])) },
                    Modifier.padding(vertical = 8.dp), role = Role.RadioButton,
                )
            } else if (!allowed) {
                Text(
                    "Link \"$query\" from your contacts and the reminder gets a ${action.verb} button. Contacts never leave your phone.",
                    Modifier.padding(top = 4.dp, bottom = 10.dp), style = look.type.value, color = look.text,
                )
                PlanrButton("Allow contacts", { permission.launch(Manifest.permission.READ_CONTACTS) }, kind = ButtonKind.TONAL, icon = Glyph.CONTACT)
                Spacer(Modifier.height(8.dp))
            } else {
                val people = found?.people.orEmpty()
                if (people.isEmpty()) {
                    PlanrField(
                        "Search contacts", name, { name = it.take(40) }, Modifier.padding(vertical = 8.dp),
                        error = "No contact is called \"$name\"".takeIf { found?.name == name },
                    )
                } else {
                    Text("Who is \"$name\"?", Modifier.padding(vertical = 4.dp), style = look.type.item, color = look.text)
                    Column(Modifier.selectableGroup()) {
                        people.forEach { p ->
                            ChoiceRow(p.name, selected = false, detail = "${p.label}, ${p.number}") { onSelect(ReminderContact(p.name, p.number, action)) }
                        }
                    }
                }
            }
        }
    }
}
