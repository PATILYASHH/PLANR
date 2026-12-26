package com.exosynk.planr.reminder

import android.content.Context
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.connect.XpencDues
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.today.moveToToday
import com.exosynk.planr.ui.components.Bit
import com.exosynk.planr.ui.components.ButtonKind
import com.exosynk.planr.ui.components.CardRows
import com.exosynk.planr.ui.components.ChipRow
import com.exosynk.planr.ui.components.DetailLine
import com.exosynk.planr.ui.components.EmptyCard
import com.exosynk.planr.ui.components.ItemRow
import com.exosynk.planr.ui.components.MenuItem
import com.exosynk.planr.ui.components.Pic
import com.exosynk.planr.ui.components.PlanrButton
import com.exosynk.planr.ui.components.PlanrCard
import com.exosynk.planr.ui.components.PlanrChip
import com.exosynk.planr.ui.components.SectionHead
import com.exosynk.planr.ui.components.Swipe
import com.exosynk.planr.ui.components.SwipeRow
import com.exosynk.planr.ui.components.onceRead
import com.exosynk.planr.ui.components.rememberNow
import com.exosynk.planr.ui.components.withMargins
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.Hue
import com.exosynk.planr.ui.theme.PlanrTheme
import com.exosynk.planr.ui.theme.hueOf
import com.exosynk.planr.ui.theme.moves
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.ZoneId

private class Saved(val reminders: List<Reminder>, val lists: List<ReminderCategory>)

/** What every row needs to know. */
private class Around(val now: LocalDateTime, val t: TimeText, val lists: List<ReminderCategory>, val open: (String) -> Unit, val onMove: (Reminder) -> Unit)

/** How many of the completed ones are shown at first. */
private const val DONE_SHOWN = 20

/** Every reminder in its section, or only those on one list. */
@Composable
fun RemindersScreen(
    room: PaddingValues,
    top: @Composable () -> Unit,
    open: (String) -> Unit,
    onAdd: () -> Unit,
    clock: () -> LocalDateTime = LocalDateTime::now,
) {
    val app = PlanrApp.instance
    val t = TimeText.of(LocalContext.current)
    val now = rememberNow(clock)
    // Null until it is read: an empty list would flash by first.
    val saved = remember {
        combine(app.db.reminderDao().observeAll(), app.db.reminderCategoryDao().observeAll()) { reminders, lists -> Saved(reminders, lists) }
    }.collectAsState(null).value
    var picked by rememberSaveable { mutableStateOf<Long?>(null) }
    var doneOpen by rememberSaveable { mutableStateOf(false) }
    // The list and the reminder whose sheet is open; list 0 is a new one.
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    var moving by rememberSaveable { mutableStateOf<Long?>(null) }

    val lists = saved?.lists.orEmpty()
    val list = lists.firstOrNull { it.id == picked }
    val sections = remember(saved, list, now) {
        reminderSections(saved?.reminders.orEmpty().filter { list == null || it.categoryId == list.id }, now, ZoneId.systemDefault())
    }
    val around = Around(now, t, lists, open, onMove = { moving = it.id })

    LazyColumn(Modifier.fillMaxSize(), onceRead(saved != null) { rememberLazyListState() }, contentPadding = room.withMargins()) {
        item("top") { top() }
        if (saved == null) return@LazyColumn
        item("lists") {
            Column(Modifier.padding(top = 4.dp)) {
                ChipRow {
                    PlanrChip("All", { picked = null }, selected = list == null)
                    lists.forEach { PlanrChip(it.name, { picked = it.id }, selected = it.id == list?.id, dot = hueOf(it.color)) }
                    PlanrChip("New list", { editing = 0 }, icon = Glyph.ADD)
                }
                if (list != null) PlanrButton("Edit list", { editing = list.id }, kind = ButtonKind.TEXT, icon = Glyph.EDIT)
            }
        }
        if (sections.none { (group, _) -> group != ReminderGroup.DONE }) {
            item("nothing") {
                Box(Modifier.padding(top = 16.dp)) {
                    when {
                        sections.isNotEmpty() -> EmptyCard("Nothing left to do")
                        list != null -> EmptyCard("Nothing in ${list.name}", "A reminder comes here from its menu, or when you pick the list in its form.")
                        else -> EmptyCard("No reminders yet", action = "Add a reminder", onAction = onAdd)
                    }
                }
            }
        }
        sections.forEach { (group, those) ->
            item(group.name) {
                if (group == ReminderGroup.DONE) {
                    Completed(those, doneOpen, { doneOpen = it }, around)
                } else {
                    Column {
                        SectionHead(group.title)
                        PlanrCard(Modifier.animateContentSize(PlanrTheme.look.moves())) { CardRows(those, { it.id }) { ReminderRow(it, group, around) } }
                    }
                }
            }
        }
    }

    editing?.let { id ->
        val which = lists.firstOrNull { it.id == id }
        if (which != null || id == 0L) ListSheet(which, onSaved = { picked = it.id }, onDismiss = { editing = null })
    }
    moving?.let { id ->
        val r = saved?.reminders?.firstOrNull { it.id == id }
        if (r != null) ListChoice("Move to a list", lists, r.categoryId, { to -> app.appScope.launch { Reminders.moveTo(app, r, to) } }) { moving = null }
    }
}

/** What is done stays out of the way until it is asked for. */
@Composable
private fun Completed(done: List<Reminder>, open: Boolean, onOpen: (Boolean) -> Unit, a: Around) {
    val app = PlanrApp.instance
    val look = PlanrTheme.look
    Column(Modifier.padding(top = 8.dp)) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(look.shape.control)).clickable(role = Role.Button) { onOpen(!open) }
                .semantics(mergeDescendants = true) {
                    heading()
                    if (open) collapse { onOpen(false); true } else expand { onOpen(true); true }
                }
                .heightIn(min = 48.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(ReminderGroup.DONE.title, style = look.type.section, color = look.text)
            Text("${done.size}", Modifier.weight(1f).padding(start = 8.dp), style = look.type.value, color = look.muted)
            Pic(if (open) Glyph.COLLAPSE else Glyph.EXPAND, tint = look.muted)
        }
        if (open) {
            PlanrCard { CardRows(done, { it.id }, first = DONE_SHOWN) { ReminderRow(it, ReminderGroup.DONE, a) } }
            PlanrButton(
                "Delete all completed", { app.appScope.launch { Reminders.deleteCompletedWithUndo(app, done) } },
                Modifier.padding(top = 12.dp), kind = ButtonKind.DANGER, icon = Glyph.DELETE,
            )
        }
    }
}

@Composable
private fun ReminderRow(r: Reminder, group: ReminderGroup, a: Around) {
    val app = PlanrApp.instance
    val context = LocalContext.current
    val zone = ZoneId.systemDefault()
    val list = a.lists.firstOrNull { it.id == r.categoryId }
    val bits = listOfNotNull(
        Bit(r.whenText(group, a.t, a.now, zone), warn = !r.completed && r.isLate(a.now, zone)),
        list?.let { Bit(it.name, hueOf(it.color)) },
        if (r.fromXpenc) XpencDues.amountIn(r.notes)?.let { Bit(it) } else null,
    )
    val finish = { app.appScope.launch { if (r.completed) Reminders.reopen(app, r) else Reminders.completeWithUndo(app, r) }; Unit }
    val delete = { app.appScope.launch { Reminders.deleteWithUndo(app, r) }; Unit }
    SwipeRow(
        on = Swipe(if (r.completed) Glyph.UNDO else Glyph.CHECK, Hue.GREEN, leaves = r.completed || r.repeatRule == Repeat.NONE, finish),
        back = Swipe(Glyph.DELETE, Hue.RED, onSwiped = delete),
    ) {
        ItemRow(
            r.title, onClick = { a.open("reminder:${r.id}") }, done = r.completed,
            lead = { ReminderTick(r) },
            detail = { DetailLine(*bits.toTypedArray()) },
            menu = menu(r, a, context, finish, delete),
        )
    }
}

private fun menu(r: Reminder, a: Around, context: Context, finish: () -> Unit, delete: () -> Unit): List<MenuItem> = buildList {
    val app = PlanrApp.instance
    add(if (r.completed) MenuItem("Mark as not done", Glyph.UNDO, onClick = finish) else MenuItem("Mark as done", Glyph.CHECK, onClick = finish))
    if (!r.completed) {
        moveToToday(r, a.now)?.let { add(MenuItem("Do today", Glyph.TODAY) { app.appScope.launch { Reminders.doTodayWithUndo(app, r, it) } }) }
        r.contact?.let { add(MenuItem(it.said, it.icon) { reach(context, it) }) }
        add(MenuItem(if (r.pinned) "Unpin" else "Pin to top", Glyph.PIN) { app.appScope.launch { Reminders.pin(app, r, !r.pinned) } })
        add(MenuItem("Move to a list", Glyph.LIST) { a.onMove(r) })
        r.noteId?.let { add(MenuItem("Open its note", Glyph.NOTE) { a.open("note:$it") }) }
    }
    add(MenuItem("Delete", Glyph.DELETE, danger = true, onClick = delete))
}
