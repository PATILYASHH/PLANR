package com.exosynk.planr.connect

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.connect.PlanrAi.Suggestion
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.ui.components.ButtonKind
import com.exosynk.planr.ui.components.ButtonPair
import com.exosynk.planr.ui.components.GivingRow
import com.exosynk.planr.ui.components.HueTile
import com.exosynk.planr.ui.components.PlanrButton
import com.exosynk.planr.ui.components.PlanrCard
import com.exosynk.planr.ui.components.PlanrSheet
import com.exosynk.planr.ui.components.Snack
import com.exosynk.planr.ui.components.rememberNow
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.Hue
import com.exosynk.planr.ui.theme.PlanrTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What AI apps suggested through CONECTR, each to accept or reject. Closes by itself after the last one. */
@Composable
fun SuggestionsSheet(onDismiss: () -> Unit) = PlanrSheet("AI suggestions", onDismiss) { close ->
    val app = PlanrApp.instance
    val look = PlanrTheme.look
    val t = TimeText.of(LocalContext.current)
    val now = rememberNow()
    val waiting by PlanrAi.suggestions.collectAsState()
    val reminders by remember { app.db.reminderDao().observeAll() }.collectAsState(null)
    val lists by remember { app.db.reminderCategoryDao().observeAll() }.collectAsState(null)
    var asked by remember { mutableStateOf(false) }
    var answering by remember { mutableStateOf(false) }
    var said by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { runCatching { PlanrAi.refresh(app) } }
        asked = true
    }

    fun answer(s: Suggestion, title: String, accept: Boolean) {
        if (answering) return
        answering = true
        app.appScope.launch(Dispatchers.IO) {
            val message = runCatching {
                if (accept) PlanrAi.accept(app, s)?.let { "Couldn't do that: $it" } ?: "${acceptedAs(s)}: $title"
                else "Rejected: $title".also { PlanrAi.reject(app, s) }
            }.getOrElse { "Something went wrong" }
            withContext(Dispatchers.Main) {
                answering = false
                said = message
                if (PlanrAi.suggestions.value.isEmpty()) {
                    // Nobody would see it on a sheet that is going away.
                    Snack.show(message)
                    close {}
                }
            }
        }
    }

    // Read out when it changes, as the card it is about has gone.
    Text(
        said ?: "Nothing is added until you accept it.",
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
        style = if (said == null) look.type.body else look.type.item, color = if (said == null) look.muted else look.text,
    )
    val all = reminders
    val everyList = lists
    if (all != null && everyList != null) {
        waiting.forEach { s ->
            key(s.id) {
                val text = remember(s, all, everyList, t.is24Hour, now) { suggestionText(s, all, everyList, t, now) }
                SuggestionCard(s, text, { answer(s, text.title, accept = false) }, { answer(s, text.title, accept = true) })
            }
        }
    }
    if (waiting.isEmpty() && asked && said == null) {
        PlanrCard(Modifier.padding(top = 12.dp), padding = PaddingValues(16.dp)) {
            Text("No suggestions right now", style = look.type.cardTitle, color = look.text)
            Text(
                if (PlanrAi.isOn(app)) "Ask Claude or another AI app that you connected to CONECTR to add a reminder or a note. It shows up here."
                else "Share with AI is off. You can turn it on in Settings, under Connected apps.",
                Modifier.padding(top = 2.dp), style = look.type.body, color = look.text,
            )
        }
    }
}

@Composable
private fun SuggestionCard(s: Suggestion, text: SuggestionText, onReject: () -> Unit, onAccept: () -> Unit) {
    val look = PlanrTheme.look
    PlanrCard(Modifier.padding(top = 12.dp), padding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp)) {
        GivingRow(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, lead = { SuggestionTile(s.action) }, gap = 14.dp, atTop = true) {
            Column {
                Text(text.kind, style = look.type.label, color = look.muted)
                Text(text.title, style = look.type.cardTitle, color = look.text)
                if (text.detail.isNotEmpty()) Text(text.detail, Modifier.padding(top = 2.dp), style = look.type.body, color = look.text)
                if (text.problem != null) Text(text.problem, Modifier.padding(top = 2.dp), style = look.type.body, color = look.danger)
            }
        }
        val below = Modifier.padding(top = 14.dp)
        if (text.problem == null) ButtonPair("Reject", onReject, "Accept", onAccept, Glyph.CHECK, below, about = text.title)
        else PlanrButton("Reject", onReject, below, kind = ButtonKind.TONAL, name = "Reject: ${text.title}")
    }
}

@Composable
private fun SuggestionTile(action: String) = when (action) {
    "add_reminder" -> HueTile(Glyph.REMINDER, Hue.BLUE)
    "add_note" -> HueTile(Glyph.NOTE, Hue.PURPLE)
    "complete_reminder" -> HueTile(Glyph.CHECK, Hue.GREEN)
    "update_reminder" -> HueTile(Glyph.EDIT, Hue.BLUE)
    else -> HueTile(Glyph.SPARKLE, null)
}

private fun acceptedAs(s: Suggestion) = when (s.action) {
    "complete_reminder" -> "Done"
    "update_reminder" -> "Changed"
    else -> "Added"
}
