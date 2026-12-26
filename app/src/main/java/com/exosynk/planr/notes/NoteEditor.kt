package com.exosynk.planr.notes

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.data.Backup
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderGroup
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.reminder.isLate
import com.exosynk.planr.reminder.whenText
import com.exosynk.planr.smart.Drafts
import com.exosynk.planr.smart.ShareActivity
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.ui.components.Bit
import com.exosynk.planr.ui.components.ButtonKind
import com.exosynk.planr.ui.components.ChoiceRow
import com.exosynk.planr.ui.components.DetailLine
import com.exosynk.planr.ui.components.FormNote
import com.exosynk.planr.ui.components.IconAction
import com.exosynk.planr.ui.components.ItemRow
import com.exosynk.planr.ui.components.Pic
import com.exosynk.planr.ui.components.PlanrButton
import com.exosynk.planr.ui.components.PlanrCard
import com.exosynk.planr.ui.components.PlanrChip
import com.exosynk.planr.ui.components.PlanrPage
import com.exosynk.planr.ui.components.PlanrSheet
import com.exosynk.planr.ui.components.RowLine
import com.exosynk.planr.ui.components.SectionHead
import com.exosynk.planr.ui.components.Snack
import com.exosynk.planr.ui.components.besideLine
import com.exosynk.planr.ui.components.formSaver
import com.exosynk.planr.ui.components.panel
import com.exosynk.planr.ui.components.rememberNow
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.NOTE_COLOURS
import com.exosynk.planr.ui.theme.PlanrTheme
import com.exosynk.planr.ui.theme.noteColourName
import com.exosynk.planr.ui.theme.noteHue
import com.exosynk.planr.ui.theme.noteTint
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.ZoneId

private val KeptNote = formSaver<Note>(Backup::json, Backup::note)

/**
 * A new note, or the one with [noteId], to write in. It saves itself: on leaving it, and when PLANR
 * isn't in front any more.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NoteEditor(
    modifier: Modifier,
    noteId: Long,
    onRemind: (noteId: Long) -> Unit,
    onOpenReminder: (Long) -> Unit,
    onDone: () -> Unit,
    clock: () -> LocalDateTime = LocalDateTime::now,
) {
    val app = PlanrApp.instance
    val context = LocalContext.current
    val look = PlanrTheme.look
    val scope = rememberCoroutineScope()
    // How it was saved last, and how it is on the page.
    var before by rememberSaveable(stateSaver = KeptNote) { mutableStateOf<Note?>(null) }
    var form by rememberSaveable(stateSaver = KeptNote) { mutableStateOf<Note?>(null) }
    var colours by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    fun millis() = ReminderTime.toMillis(clock())

    LaunchedEffect(Unit) {
        val open = form
        if (open == null && noteId == 0L) {
            before = Note(createdAt = millis(), updatedAt = millis())
            form = Drafts.note ?: before
            Drafts.note = null
            return@LaunchedEffect
        }
        Drafts.note = null
        // On the way back from its reminder it may have been changed there. What is being written here comes first.
        if (open != null && (open.id == 0L || open.since(before ?: open, 0) != null)) return@LaunchedEffect
        val there = app.db.noteDao().get(open?.id ?: noteId) ?: return@LaunchedEffect onDone()
        before = there
        form = there
    }

    /** Saves what is new, and returns the note's id: 0 if there is nothing to keep. */
    suspend fun save(leaving: Boolean): Long {
        val n = form ?: return 0
        val was = before ?: return 0
        if (n.tidy().isEmpty) {
            if (leaving && n.id != 0L) Notes.deleteWithUndo(was)
            return 0
        }
        val new = n.since(was, millis()) ?: return n.id
        val id = Notes.save(new)
        before = new.copy(id = id)
        form = form?.copy(id = id)
        return id
    }

    /** Does [then] with the note's id once what is written is saved. */
    fun saved(leaving: Boolean, then: suspend (Long) -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            withContext(NonCancellable) { then(save(leaving)) }
            // Whoever comes back to this page can go on.
            busy = leaving
        }
    }

    val leave = { saved(leaving = true) { onDone() } }
    BackHandler(onBack = leave)
    // From here on Android may end PLANR, or a notification open something else in it. Waited for, because what is kept of
    // this page right after has to know the id, or a new note would be saved a second time.
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { if (!busy) runBlocking { save(leaving = false) } }

    val n = form ?: return
    fun set(how: Note.() -> Note) { form = form?.how() }
    fun withWords(then: (Note) -> Unit) { if (n.tidy().isEmpty) Snack.show("Write something first") else then(n.tidy()) }

    PlanrPage(if (noteId == 0L) "New note" else "Note", leave, modifier) {
        PlanrCard(Modifier.padding(top = 12.dp), tint = look.noteTint(n.color), padding = PaddingValues(vertical = 8.dp)) {
            Words(
                "Title", n.title, { set { copy(title = it.replace('\n', ' ').take(120)) } }, Modifier.padding(horizontal = 16.dp),
                look.type.cardTitle.copy(fontSize = 20.sp), keyboard = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
            )
            if (n.isChecklist) Items(n.items) { set { copy(checklist = Checklist.encode(it)) } }
            else Words("Write something", n.body, { set { copy(body = it.take(20_000)) } }, Modifier.padding(horizontal = 16.dp), look.type.value, lines = 5)
        }

        FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val hue = noteHue(n.color)
            PlanrChip("Checklist", { set { if (isChecklist) asText() else asChecklist() } }, selected = n.isChecklist, icon = Glyph.CHECKLIST, role = Role.Checkbox)
            PlanrChip(if (hue == null) "Colour" else "Colour: ${hue.title}", { colours = true }, dot = hue, icon = Glyph.PALETTE)
            PlanrChip("Pin to top", { set { copy(pinned = !pinned) } }, selected = n.pinned, icon = Glyph.PIN, role = Role.Checkbox)
            PlanrChip("Remind me", { withWords { saved(leaving = false) { onRemind(it) } } }, icon = Glyph.REMINDER)
            PlanrChip("Share", { withWords { send(context, it) } }, icon = Glyph.SHARE)
            PlanrChip(
                if (n.archived) "Unarchive" else "Archive",
                { withWords { saved(leaving = true) { id -> Notes.archiveWithUndo(it.copy(id = id), !it.archived); onDone() } } },
                icon = if (n.archived) Glyph.UNARCHIVE else Glyph.ARCHIVE,
            )
        }
        FormNote("Notes save themselves.")

        ItsReminders(n.id, clock) { saved(leaving = false) { _ -> onOpenReminder(it.id) } }

        if (n.id != 0L || !n.tidy().isEmpty) {
            PlanrButton(
                "Delete note",
                {
                    if (!busy) {
                        busy = true
                        app.appScope.launch { Notes.deleteWithUndo(n.tidy().takeUnless { it.isEmpty } ?: before ?: n) }
                        onDone()
                    }
                },
                Modifier.padding(top = 16.dp), kind = ButtonKind.DANGER, icon = Glyph.DELETE, wide = true,
            )
        }
    }

    if (colours) {
        PlanrSheet("Colour", { colours = false }) { close ->
            Column(Modifier.selectableGroup()) {
                NOTE_COLOURS.forEach { i ->
                    ChoiceRow(noteColourName(i), i == n.color, pic = { Box(Modifier.size(32.dp).panel(look, look.noteTint(i), corner = 10.dp)) }) {
                        close { set { copy(color = i) } }
                    }
                }
            }
        }
    }
}

/** Something to write in, straight on the card. [label] stands there until then, and is read out after that too. */
@Composable
private fun Words(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier,
    style: TextStyle,
    lines: Int = 1,
    keyboard: KeyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
    actions: KeyboardActions = KeyboardActions.Default,
) {
    val look = PlanrTheme.look
    BasicTextField(
        value, onValueChange, modifier.fillMaxWidth().heightIn(min = 48.dp),
        textStyle = style.copy(color = look.text), minLines = lines, keyboardOptions = keyboard, keyboardActions = actions, cursorBrush = SolidColor(look.text),
    ) { words ->
        Box(Modifier.padding(vertical = 12.dp), contentAlignment = Alignment.TopStart) {
            if (value.isEmpty()) Text(label, style = style, color = look.muted)
            else Box(Modifier.matchParentSize().semantics { text = AnnotatedString(label) })
            words()
        }
    }
}

/** The lines of a list, each to be ticked off, changed or removed. */
@Composable
private fun Items(saved: List<ChecklistItem>, onChange: (List<ChecklistItem>) -> Unit) {
    val look = PlanrTheme.look
    // There is always a line to write in.
    val items = saved.ifEmpty { listOf(ChecklistItem("")) }
    // The line to go on in.
    var next by remember { mutableStateOf<Int?>(null) }

    /** Goes on in an empty line after line [i], which is a new one unless there is one already. */
    fun goOn(i: Int) {
        if (items.getOrNull(i + 1)?.text?.isBlank() != true) onChange(items.take(i + 1) + ChecklistItem("") + items.drop(i + 1))
        next = i + 1
    }

    items.forEachIndexed { i, item ->
        val called = item.text.ifBlank { "item ${i + 1}" }
        val focus = remember { FocusRequester() }
        if (next == i) LaunchedEffect(Unit) {
            focus.requestFocus()
            next = null
        }
        Row(Modifier.padding(horizontal = 4.dp)) {
            val style = if (item.done) look.type.value.copy(textDecoration = TextDecoration.LineThrough) else look.type.value
            Box(
                besideLine(style).size(48.dp).clip(CircleShape)
                    .toggleable(item.done, role = Role.Checkbox) { onChange(items.toMutableList().also { all -> all[i] = item.copy(done = it) }) }
                    .semantics { contentDescription = called.replaceFirstChar { it.uppercase() } },
                contentAlignment = Alignment.Center,
            ) { Pic(if (item.done) Glyph.CHECKBOX else Glyph.CHECKBOX_EMPTY, tint = look.text, line = true) }
            Words(
                "Item ${i + 1}", item.text,
                { typed ->
                    // What is pasted may be several of them, and some keyboards have Enter only.
                    val parts = typed.split('\n')
                    val more = parts.drop(1).dropLast(1).filter { it.isNotBlank() } + parts.drop(1).takeLast(1)
                    // One that is longer already is never cut.
                    val first = item.copy(text = parts[0].take(maxOf(LONGEST, item.text.length)))
                    onChange(items.take(i) + first + more.map { ChecklistItem(it.trim().take(LONGEST)) } + items.drop(i + 1))
                    if (more.isNotEmpty()) next = i + more.size
                },
                Modifier.weight(1f).alignByBaseline().focusRequester(focus), style,
                keyboard = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                actions = KeyboardActions(onNext = { if (item.text.isNotBlank()) goOn(i) }),
            )
            IconAction(Glyph.CLOSE, "Remove $called", { onChange(items.filterIndexed { at, _ -> at != i }) }, besideLine(style), tint = look.muted)
        }
    }
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button) { goOn(items.lastIndex) }.heightIn(min = 48.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Pic(Glyph.ADD, tint = look.text) }
        Text("Add an item", style = look.type.item, color = look.text)
    }
}

/** An item can be this long. */
private const val LONGEST = 1_000

@Composable
private fun ItsReminders(noteId: Long, clock: () -> LocalDateTime, open: (Reminder) -> Unit) {
    val dao = PlanrApp.instance.db.reminderDao()
    val linked by remember(noteId) { if (noteId == 0L) flowOf(emptyList()) else dao.observeForNote(noteId) }.collectAsState(emptyList())
    if (linked.isEmpty()) return
    val now = rememberNow(clock)
    val t = TimeText.of(LocalContext.current)
    val zone = ZoneId.systemDefault()
    SectionHead("Reminders", top = 12.dp)
    PlanrCard {
        linked.sortedWith(compareBy({ it.completed }, { it.dueAt ?: Long.MAX_VALUE })).forEachIndexed { i, r ->
            if (i > 0) RowLine()
            val said = r.whenText(if (r.completed) ReminderGroup.DONE else ReminderGroup.PINNED, t, now, zone)
            ItemRow(r.title, { open(r) }, detail = { DetailLine(Bit(said, warn = !r.completed && r.isLate(now, zone))) }, done = r.completed)
        }
    }
}

/** Hands the words of [n] to another app. PLANR itself has them already. */
private fun send(context: Context, n: Note) {
    val words = Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, listOf(n.title, n.preview).filter { it.isNotBlank() }.joinToString("\n\n"))
    if (n.title.isNotBlank()) words.putExtra(Intent.EXTRA_SUBJECT, n.title)
    context.startActivity(
        Intent.createChooser(words, null).putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(context, ShareActivity::class.java))),
    )
}
