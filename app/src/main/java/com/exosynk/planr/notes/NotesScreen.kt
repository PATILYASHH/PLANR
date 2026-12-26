package com.exosynk.planr.notes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.smart.Drafts
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.ui.components.ChipRow
import com.exosynk.planr.ui.components.EmptyCard
import com.exosynk.planr.ui.components.Pic
import com.exosynk.planr.ui.components.PlanrCard
import com.exosynk.planr.ui.components.PlanrChip
import com.exosynk.planr.ui.components.SectionHead
import com.exosynk.planr.ui.components.besideLine
import com.exosynk.planr.ui.components.onceRead
import com.exosynk.planr.ui.components.rememberNow
import com.exosynk.planr.ui.components.withMargins
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.PlanrTheme
import com.exosynk.planr.ui.theme.noteTint
import kotlinx.coroutines.flow.combine
import java.time.LocalDateTime
import java.time.ZoneId

/** Which notes are shown. */
private enum class Show(val title: String) { ALL("All"), CHECKLISTS("Checklists"), ARCHIVED("Archived") }

private class Saved(val notes: List<Note>, val reminders: Map<Long?, List<Reminder>>)

private val GAP = 12.dp

/** Two columns, unless the text is so large that only a word or two would fit on a line. */
private object Columns : StaggeredGridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): IntArray {
        val half = (availableSize - spacing) / 2
        return if (half >= 120.dp.toPx() * fontScale) intArrayOf(half, half) else intArrayOf(availableSize)
    }
}

/** The notes as cards, pinned ones first. */
@Composable
fun NotesScreen(room: PaddingValues, top: @Composable () -> Unit, open: (String) -> Unit, clock: () -> LocalDateTime = LocalDateTime::now) {
    val app = PlanrApp.instance
    val t = TimeText.of(LocalContext.current)
    val now = rememberNow(clock)
    // Null until it is read: an empty tab would flash by first.
    val saved = remember {
        combine(app.db.noteDao().observeAll(), app.db.reminderDao().observeAll()) { notes, reminders -> Saved(notes, reminders.groupBy { it.noteId }) }
    }.collectAsState(null).value
    var picked by rememberSaveable { mutableStateOf(Show.ALL.name) }
    val show = Show.entries.firstOrNull { it.name == picked } ?: Show.ALL

    val shown = saved?.notes.orEmpty().filter { it.archived == (show == Show.ARCHIVED) && (it.isChecklist || show != Show.CHECKLISTS) }
    val (pinned, others) = shown.partition { it.pinned }
    val card = @Composable { n: Note ->
        NoteCard(n, n.foot(t, now, saved?.reminders?.get(n.id).orEmpty(), ZoneId.systemDefault())) { open("note:${n.id}") }
    }

    val wide = StaggeredGridItemSpan.FullLine
    LazyVerticalStaggeredGrid(
        Columns, Modifier.fillMaxSize(), onceRead(saved != null) { rememberLazyStaggeredGridState() },
        contentPadding = room.withMargins(), horizontalArrangement = Arrangement.spacedBy(GAP),
    ) {
        item("top", span = wide) { top() }
        if (saved == null) return@LazyVerticalStaggeredGrid
        item("chips", span = wide) {
            ChipRow(Modifier.padding(top = 4.dp, bottom = if (pinned.isEmpty()) GAP else 0.dp)) {
                Show.entries.forEach { PlanrChip(it.title, { picked = it.name }, selected = it == show) }
            }
        }
        if (shown.isEmpty()) {
            item("nothing", span = wide) {
                when (show) {
                    Show.ALL -> EmptyCard("No notes yet", "For whatever has no time: ideas, lists, things to look up.", "Add a note") { open("note:0") }
                    Show.CHECKLISTS -> EmptyCard("No checklists yet", "A checklist is a note with lines to tick off.", "Add a checklist") {
                        Drafts.note = Note(isChecklist = true)
                        open("note:0")
                    }
                    Show.ARCHIVED -> EmptyCard("Nothing archived", "Archive a note to put it away without deleting it.")
                }
            }
        }
        if (pinned.isNotEmpty()) {
            item("pinned", span = wide) { SectionHead("Pinned") }
            items(pinned, key = { it.id }, span = { wide }) { card(it) }
            if (others.isNotEmpty()) item("others", span = wide) { SectionHead("Other notes", top = 20.dp - GAP) }
        }
        items(others, key = { it.id }) { card(it) }
    }
}

/** How many lines of a list are on its card. One more takes no more room than saying that there is one. */
private const val LINES = 5

@Composable
private fun NoteCard(n: Note, foot: String, onClick: () -> Unit) {
    val look = PlanrTheme.look
    PlanrCard(Modifier.padding(bottom = GAP), onClick, tint = look.noteTint(n.color), padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (n.title.isNotBlank() || n.pinned) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val style = look.type.cardTitle.copy(fontSize = 16.sp)
                    if (n.title.isNotBlank()) Text(n.title, Modifier.weight(1f).alignByBaseline(), style = style, color = look.text)
                    else Spacer(Modifier.weight(1f))
                    // The head above says it in words.
                    if (n.pinned) Pic(Glyph.PIN, besideLine(style), size = 18.dp, tint = look.text)
                }
            }
            if (n.isChecklist) {
                val items = n.items
                val few = if (items.size <= LINES + 1) items else items.take(LINES)
                few.forEach { Line(it) }
                if (few.size < items.size) Text("and ${items.size - few.size} more", style = look.type.body, color = look.text)
            } else if (n.body.isNotBlank()) {
                Text(shortened(n.body), style = look.type.body, color = look.text)
            }
            Text(foot, Modifier.padding(top = 2.dp), style = look.type.small, color = if (n.color == 0) look.muted else look.text)
        }
    }
}

@Composable
private fun Line(item: ChecklistItem) {
    val look = PlanrTheme.look
    val words = shortened(item.text, most = 60, lines = 1)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pic(if (item.done) Glyph.CHECKBOX else Glyph.CHECKBOX_EMPTY, besideLine(look.type.body), size = 20.dp, tint = look.text, line = true)
        Text(
            words, Modifier.alignByBaseline().semantics { if (item.done) text = AnnotatedString("$words, done") },
            style = look.type.body, color = look.text,
        )
    }
}
