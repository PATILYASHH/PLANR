package com.exosynk.planr.connect

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.connect.PlanrAi.Suggestion
import com.exosynk.planr.routine.RoutineNeeds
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
import com.exosynk.planr.ui.theme.PlanrTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime

/** What AI apps suggested through CONECTR, each to accept or reject. Closes by itself after the last one. */
@Composable
fun SuggestionsSheet(onDismiss: () -> Unit) = PlanrSheet("AI suggestions", onDismiss) { close ->
    val app = PlanrApp.instance
    val look = PlanrTheme.look
    val t = TimeText.of(LocalContext.current)
    val now = rememberNow()
    val waiting by PlanrAi.suggestions.collectAsState()
    var texts by remember { mutableStateOf(emptyMap<String, SuggestionText>()) }
    var asked by remember { mutableStateOf(false) }
    var answering by remember { mutableStateOf<String?>(null) }
    var said by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { runCatching { PlanrAi.takeIn(app) } }
        asked = true
    }
    // The one that is being answered stays as it was read, though PLANR has changed by it.
    LaunchedEffect(now, t.is24Hour) { inWords(app, t, now).collect { new -> texts = new + texts.filterKeys { it == answering } } }

    fun answer(s: Suggestion, text: SuggestionText, accept: Boolean) {
        if (answering != null) return
        answering = s.id
        app.appScope.launch(Dispatchers.IO) {
            val message = runCatching {
                if (accept) PlanrAi.accept(app, s).said else "Rejected: ${text.title}".also { PlanrAi.reject(app, s, text.problem) }
            }.getOrElse { "Something went wrong" }
            withContext(Dispatchers.Main) {
                answering = null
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
        said ?: "Nothing changes until you accept it.",
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
        style = if (said == null) look.type.body else look.type.item, color = if (said == null) look.muted else look.text,
    )
    waiting.forEach { s ->
        val text = texts[s.id] ?: return@forEach
        key(s.id) { SuggestionCard(text, { answer(s, text, accept = false) }, { answer(s, text, accept = true) }) }
    }
    if (waiting.isEmpty() && asked && said == null) {
        PlanrCard(Modifier.padding(top = 12.dp), padding = PaddingValues(16.dp)) {
            Text("No suggestions right now", style = look.type.cardTitle, color = look.text)
            Text(
                if (PlanrAi.isOn(app)) "Ask Claude or another AI app that you connected to CONECTR to set an alarm, make a routine, or add a reminder or a note. It shows up here."
                else "Share with AI is off. You can turn it on in Settings, under Connected apps.",
                Modifier.padding(top = 2.dp), style = look.type.body, color = look.text,
            )
        }
    }
}

/** Every suggestion in words, and anew whenever PLANR changes: what can't be done now may be possible then. */
private fun inWords(app: PlanrApp, t: TimeText, now: LocalDateTime): Flow<Map<String, SuggestionText>> {
    val db = app.db
    return combine(
        PlanrAi.suggestions, db.reminderDao().observeAll(), db.reminderCategoryDao().observeAll(), db.alarmDao().observeAll(), db.alarmGroupDao().observeAll(),
        db.routineDao().observeAll(), db.noteDao().observeAll(), app.settings.state,
    ) { PlanrAi.suggestions.value }.conflate().map { waiting ->
        if (waiting.isEmpty()) return@map emptyMap()
        val world = AiWorld.read(app)
        val needs = RoutineNeeds(app)
        waiting.associate { s -> s.id to suggestionText(s, world, t, now) { r -> needs.of(r).map { it.short } } }
    }.flowOn(Dispatchers.IO)
}

@Composable
private fun SuggestionCard(text: SuggestionText, onReject: () -> Unit, onAccept: () -> Unit) {
    val look = PlanrTheme.look
    PlanrCard(Modifier.padding(top = 12.dp), padding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp)) {
        GivingRow(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, lead = { HueTile(text.icon, text.hue) }, gap = 14.dp, atTop = true) {
            Column {
                Text(text.kind, style = look.type.label, color = look.muted)
                Text(text.title, style = look.type.cardTitle, color = look.text)
                Lines(text.lines)
                if (text.problem != null) Text(text.problem, Modifier.padding(top = 3.dp), style = look.type.body, color = look.danger)
            }
        }
        val below = Modifier.padding(top = 14.dp)
        if (text.problem == null) ButtonPair("Reject", onReject, "Accept", onAccept, Glyph.CHECK, below, about = text.title)
        else PlanrButton("Reject", onReject, below, kind = ButtonKind.TONAL, name = "Reject: ${text.title}")
    }
}

/** What is new stands out. "When" and "Then" are as wide as each other, whatever the size of the text. */
@Composable
private fun Lines(lines: List<Said>) {
    val look = PlanrTheme.look
    val style = look.type.body
    val bold = style.copy(fontWeight = FontWeight.Medium)
    val measurer = rememberTextMeasurer()
    val widest = lines.mapNotNull { it.label }.maxOfOrNull { measurer.measure(it, bold, softWrap = false).size.width } ?: 0
    val width = with(LocalDensity.current) { widest.toDp() } + 12.dp
    lines.forEach { line ->
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            if (line.label != null) Text(line.label, Modifier.width(width), style = bold, color = look.muted, softWrap = false)
            Text(line.text.bold(line.new), Modifier.weight(1f), style = style, color = if (line.warns) look.danger else look.text)
        }
    }
}

private fun String.bold(where: IntRange?): AnnotatedString =
    if (where == null) AnnotatedString(this) else AnnotatedString(this, listOf(AnnotatedString.Range(SpanStyle(fontWeight = FontWeight.Bold), where.first, where.last + 1)))
