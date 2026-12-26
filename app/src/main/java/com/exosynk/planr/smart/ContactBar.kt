package com.exosynk.planr.smart

import android.Manifest
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.exosynk.planr.reminder.ContactAction
import com.exosynk.planr.reminder.ReminderContact
import com.exosynk.planr.reminder.said
import com.exosynk.planr.ui.components.ButtonKind
import com.exosynk.planr.ui.components.ChoiceRow
import com.exosynk.planr.ui.components.GivingRow
import com.exosynk.planr.ui.components.HueTile
import com.exosynk.planr.ui.components.IconAction
import com.exosynk.planr.ui.components.Permission
import com.exosynk.planr.ui.components.PlanrButton
import com.exosynk.planr.ui.components.PlanrCard
import com.exosynk.planr.ui.components.PlanrField
import com.exosynk.planr.ui.components.PlanrSheet
import com.exosynk.planr.ui.components.Segmented
import com.exosynk.planr.ui.components.rememberPermission
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.Hue
import com.exosynk.planr.ui.theme.PlanrTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Who came up for [name]. A new one for every look-up, so that two alike still count as two. */
private class Found(val name: String, val people: List<ContactMatch>)

@Composable
private fun lookUp(name: String, allowed: Boolean): Found? {
    val context = LocalContext.current
    val found by produceState<Found?>(null, name, allowed) {
        if (allowed) value = Found(name, withContext(Dispatchers.IO) { Contacts.search(context, name) })
    }
    return found
}

@Composable
fun rememberContacts(): Permission = rememberPermission(Manifest.permission.READ_CONTACTS, "Choose Permissions, then Contacts")

/**
 * Links a contact to a reminder ("call Parth"), which then gets a button to call or message them.
 * The one person a name can only mean is linked right away; otherwise it asks.
 *
 * @param quiet shows nothing when nobody has that name: "Call the bank" doesn't have to mean a contact.
 */
@Composable
fun ContactBar(query: String, action: ContactAction, selected: ReminderContact?, quiet: Boolean = false, onSelect: (ReminderContact?) -> Unit) {
    val look = PlanrTheme.look
    val contacts = rememberContacts()
    var name by remember(query) { mutableStateOf(query) }
    val found = lookUp(name, contacts.allowed)
    LaunchedEffect(found) {
        val f = found ?: return@LaunchedEffect
        if (selected == null && f.name == name) Contacts.clearMatch(f.people, name)?.let { onSelect(ReminderContact(it.name, it.number, action)) }
    }
    val people = found?.people.orEmpty()
    if (quiet && selected == null && contacts.allowed && people.isEmpty()) return

    PlanrCard {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            when {
                selected != null -> Linked(selected, onSelect)
                !contacts.allowed -> AskForContacts("Link \"$query\" from your contacts and the reminder gets a ${action.verb} button.", contacts.ask)
                people.isEmpty() -> PlanrField(
                    "Search contacts", name, { name = it.take(40) }, Modifier.padding(vertical = 8.dp),
                    error = "No contact is called \"$name\"".takeIf { found?.name == name },
                )
                else -> {
                    Text("Who is \"$name\"?", Modifier.padding(vertical = 4.dp), style = look.type.item, color = look.text)
                    People(people) { onSelect(ReminderContact(it.name, it.number, action)) }
                }
            }
        }
    }
}

/** Links someone by hand, or changes who is linked and how to reach them. */
@Composable
fun ContactSheet(contact: ReminderContact?, onChange: (ReminderContact?) -> Unit, onDismiss: () -> Unit) = PlanrSheet("Contact", onDismiss) { close ->
    val contacts = rememberContacts()
    var name by rememberSaveable { mutableStateOf("") }
    val found = lookUp(name, contacts.allowed)
    if (contact != null) {
        PlanrCard { Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { Linked(contact, onChange) } }
    } else if (!contacts.allowed) {
        AskForContacts("Link someone from your contacts and the reminder gets a button to call or message them.", contacts.ask)
    } else {
        PlanrField(
            "Name", name, { name = it.take(40) }, Modifier.padding(top = 4.dp, bottom = 8.dp), placeholder = "Who is it about?",
            error = "No contact is called \"$name\"".takeIf { name.trim().length > 1 && found?.name == name && found.people.isEmpty() },
        )
        People(found?.people.orEmpty()) { onChange(ReminderContact(it.name, it.number)) }
    }
    PlanrButton("Done", { close {} }, Modifier.padding(top = 16.dp), wide = true)
}

@Composable
private fun People(people: List<ContactMatch>, onPick: (ContactMatch) -> Unit) = Column(Modifier.selectableGroup()) {
    people.forEach { p -> ChoiceRow(p.name, selected = false, detail = "${p.label}, ${p.number}") { onPick(p) } }
}

@Composable
private fun Linked(contact: ReminderContact, onChange: (ReminderContact?) -> Unit) {
    val look = PlanrTheme.look
    GivingRow(
        Modifier.fillMaxWidth(),
        lead = { HueTile(Glyph.CONTACT, Hue.BLUE) },
        side = { IconAction(Glyph.CLOSE, "Remove ${contact.name}", { onChange(null) }) },
        gap = 14.dp,
    ) {
        Column {
            Text(contact.said, style = look.type.item, color = look.text)
            Text(contact.number, style = look.type.detail, color = look.muted)
        }
    }
    Segmented(
        ContactAction.entries.map { it.verb }, contact.action.ordinal, { onChange(contact.copy(action = ContactAction.entries[it])) },
        Modifier.padding(vertical = 8.dp), role = Role.RadioButton,
    )
}

@Composable
private fun AskForContacts(why: String, ask: () -> Unit) {
    val look = PlanrTheme.look
    Text("$why Contacts never leave your phone.", Modifier.padding(top = 4.dp, bottom = 10.dp), style = look.type.value, color = look.text)
    PlanrButton("Allow contacts", ask, Modifier.padding(bottom = 8.dp), kind = ButtonKind.TONAL, icon = Glyph.CONTACT)
}
