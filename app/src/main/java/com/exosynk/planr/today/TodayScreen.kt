package com.exosynk.planr.today

import android.Manifest
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.alarm.AlarmGroup
import com.exosynk.planr.connect.PlanrAi
import com.exosynk.planr.connect.XpencDues
import com.exosynk.planr.data.AutoBackup
import com.exosynk.planr.notes.Note
import com.exosynk.planr.reminder.ContactButton
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderCategory
import com.exosynk.planr.reminder.ReminderTick
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.reminder.Reminders
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.ui.components.Bit
import com.exosynk.planr.ui.components.ButtonKind
import com.exosynk.planr.ui.components.ButtonPair
import com.exosynk.planr.ui.components.DetailLine
import com.exosynk.planr.ui.components.GivingRow
import com.exosynk.planr.ui.components.HueTile
import com.exosynk.planr.ui.components.ItemRow
import com.exosynk.planr.ui.components.Pic
import com.exosynk.planr.ui.components.PlanrButton
import com.exosynk.planr.ui.components.PlanrCard
import com.exosynk.planr.ui.components.RowLine
import com.exosynk.planr.ui.components.SectionHead
import com.exosynk.planr.ui.components.Snack
import com.exosynk.planr.ui.components.rememberNow
import com.exosynk.planr.ui.components.timeColumn
import com.exosynk.planr.ui.components.withMargins
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.Hue
import com.exosynk.planr.ui.theme.PlanrTheme
import com.exosynk.planr.ui.theme.hueOf
import com.exosynk.planr.ui.theme.noteHue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

/** How many overdue reminders show before the rest is asked for. */
private const val OVERDUE_SHOWN = 4

/** Everything that can have a place in a day, as saved. */
private class Saved(
    val reminders: List<Reminder>, val lists: List<ReminderCategory>, val alarms: List<Alarm>, val groups: List<AlarmGroup>, val notes: List<Note>,
)

/** What the rows of a day need to say when and where. */
private class Around(val now: LocalDateTime, val t: TimeText, val lists: List<ReminderCategory>, val open: (String) -> Unit) {
    val today: LocalDate = now.toLocalDate()
}

/**
 * One day, today unless another one is picked: what is overdue, then the day in order.
 *
 * @param day the picked day, or null for today.
 * @param open opens a page, see [com.exosynk.planr.ui.Pages].
 */
@Composable
fun TodayScreen(
    room: PaddingValues,
    top: @Composable () -> Unit,
    day: LocalDate?,
    onDay: (LocalDate?) -> Unit,
    open: (String) -> Unit,
    onAdd: () -> Unit,
    onSuggestions: () -> Unit,
    clock: () -> LocalDateTime = LocalDateTime::now,
) {
    val app = PlanrApp.instance
    val t = TimeText.of(LocalContext.current)
    val now = rememberNow(clock)
    val today = now.toLocalDate()
    val date = day ?: today
    var monthOpen by rememberSaveable { mutableStateOf<Long?>(null) }
    val month = monthOpen?.let { YearMonth.from(LocalDate.ofEpochDay(it)) }
    val shown = daysShown(date, month)

    // Null until it is read: an empty day would flash by first.
    val saved by remember {
        val db = app.db
        combine(
            db.reminderDao().observeAll(), db.reminderCategoryDao().observeAll(), db.alarmDao().observeAll(), db.alarmGroupDao().observeAll(), db.noteDao().observeAll(),
        ) { reminders, lists, alarms, groups, notes -> Saved(reminders, lists, alarms, groups, notes) }
    }.collectAsState(null)
    val settings by app.settings.state.collectAsState()
    val events = phoneEvents(settings.deviceCalendar, shown, date, now)
    val planned = remember(saved, events, shown, now) {
        saved?.run { plannedCounts(shown.start, shown.endInclusive, now, reminders, alarms, groups, events) }.orEmpty()
    }
    val plan = remember(saved, events, date, now) { saved?.run { planDay(date, now, reminders, alarms, groups, events, notes) } }
    val newer by AutoBackup.remote.collectAsState()
    val suggestions by PlanrAi.suggestions.collectAsState()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(room.withMargins())) {
        top()
        DayPicker(
            date, today, month, planned, t,
            onSelect = { d -> onDay(d.takeIf { it != today }) },
            onMonth = { monthOpen = it?.atDay(1)?.toEpochDay() },
        )
        newer?.let { from ->
            Box(Modifier.padding(top = 12.dp)) {
                NewerData(
                    from, now,
                    onUse = { app.appScope.launch { Snack.show(AutoBackup.acceptRemote(app) ?: "This phone now has the data from ${from.deviceName}") } },
                    onKeep = { app.appScope.launch { AutoBackup.keepMine(app); Snack.show("Kept this phone's data") } },
                )
            }
        }
        if (suggestions.isNotEmpty()) SuggestionsCard(suggestions.size, onSuggestions)
        if (plan != null) {
            val around = Around(now, t, saved?.lists.orEmpty(), open)
            Overdue(plan.overdue, around)
            YourDay(plan, date, around, onAdd)
            NotesOfTheDay(plan.notes, date == today, open)
            if (!settings.deviceCalendar && !settings.calendarAsked) CalendarOffer()
        }
    }
}

/** Events of the days [shown] and of [date], which may be in another month. Read again when the time moves on, as they can change elsewhere. */
@Composable
private fun phoneEvents(on: Boolean, shown: ClosedRange<LocalDate>, date: LocalDate, now: LocalDateTime): List<CalendarEvent> {
    val context = LocalContext.current
    val events by produceState(emptyList<CalendarEvent>(), on, shown, date, now) {
        value = if (!on) emptyList() else withContext(Dispatchers.IO) {
            val inRange = DeviceCalendar.events(context, shown.start, shown.endInclusive)
            if (date in shown) inRange else (inRange + DeviceCalendar.events(context, date, date)).distinct()
        }
    }
    return events
}

// ── Above the day ───────────────────────────────────────────────────────

/**
 * Another phone saved newer data to the folder both back up to. PLANR stops saving there until
 * this is answered, so neither phone's data is replaced unseen.
 */
@Composable
internal fun NewerData(from: AutoBackup.Remote, now: LocalDateTime, onUse: () -> Unit, onKeep: () -> Unit) {
    val look = PlanrTheme.look
    val saved = TimeText.of(LocalContext.current).at(ReminderTime.toLocal(from.exportedAt), false, now, inSentence = true)
    PlanrCard(padding = PaddingValues(16.dp)) {
        Text("Newer data from ${from.deviceName}", style = look.type.cardTitle, color = look.text)
        Text(
            "Saved $saved." + if (from.localChangesPending) " This phone also has changes that aren't in it; using it here replaces them." else "",
            Modifier.padding(top = 2.dp, bottom = 14.dp), style = look.type.body, color = look.text,
        )
        ButtonPair("Keep this phone's", onKeep, "Use it here", onUse)
    }
}

@Composable
private fun SuggestionsCard(count: Int, onReview: () -> Unit) {
    val look = PlanrTheme.look
    PlanrCard(Modifier.padding(top = 12.dp), padding = PaddingValues(start = 16.dp, end = 8.dp)) {
        GivingRow(
            Modifier.fillMaxWidth().heightIn(min = 56.dp),
            lead = { Pic(Glyph.SPARKLE, size = 22.dp, tint = look.link) },
            side = { PlanrButton("Review", onReview, kind = ButtonKind.TEXT, name = "Review AI suggestions") },
            gap = 10.dp,
        ) {
            Text(if (count == 1) "1 AI suggestion" else "$count AI suggestions", Modifier.padding(vertical = 8.dp), style = look.type.item, color = look.text)
        }
    }
}

// ── The day ─────────────────────────────────────────────────────────────

@Composable
private fun Overdue(overdue: List<Reminder>, a: Around) {
    if (overdue.isEmpty()) return
    var all by rememberSaveable { mutableStateOf(false) }
    val rows = if (all || overdue.size <= OVERDUE_SHOWN + 1) overdue else overdue.take(OVERDUE_SHOWN)
    SectionHead("Overdue", top = 16.dp)
    PlanrCard {
        rows.forEachIndexed { i, r ->
            key(r.id) {
                if (i > 0) RowLine()
                OverdueRow(r, a)
            }
        }
        if (rows.size < overdue.size) {
            RowLine()
            PlanrButton("Show ${overdue.size - rows.size} more", { all = true }, Modifier.padding(horizontal = 4.dp), kind = ButtonKind.TEXT)
        }
    }
}

@Composable
private fun OverdueRow(r: Reminder, a: Around) {
    val app = PlanrApp.instance
    val since = a.t.day(ReminderTime.toLocal(r.dueAt!!).toLocalDate(), a.today)
    val moved = moveToToday(r, a.now)
    val said = (listOf(since, r.repeatRule.often) + r.belongsTo(a.lists)).filter { it.isNotEmpty() }.joinToString(", ")
    val offers = @Composable {
        Row(verticalAlignment = Alignment.CenterVertically) {
            r.contact?.let { ContactButton(it) }
            if (moved != null) {
                PlanrButton(
                    "Do today", { app.appScope.launch { Reminders.doTodayWithUndo(app, r, moved) } },
                    kind = ButtonKind.TEXT, name = "Do today: ${r.title}",
                )
            }
        }
    }
    ItemRow(
        r.title, onClick = { a.open("reminder:${r.id}") },
        lead = { ReminderTick(r) },
        detail = { DetailLine(Bit(said, warn = true)) },
        trailing = offers.takeIf { r.contact != null || moved != null },
    )
}

/** Which list it is on; of what XPENC sent, also how much it is about. */
private fun Reminder.belongsTo(lists: List<ReminderCategory>): List<String> =
    if (fromXpenc) listOfNotNull("XPENC", XpencDues.amountIn(notes)) else listOfNotNull(lists.firstOrNull { it.id == categoryId }?.name)

@Composable
private fun YourDay(plan: DayPlan, date: LocalDate, a: Around, onAdd: () -> Unit) {
    val entries = plan.allDay + plan.timed
    SectionHead("Your day", top = 16.dp)
    if (entries.isEmpty()) {
        PlanrCard(padding = PaddingValues(16.dp)) {
            Text(if (date == a.today) "Nothing planned for today" else "Nothing planned for this day", style = PlanrTheme.type.value, color = PlanrTheme.look.text)
            if (!date.isBefore(a.today)) PlanrButton("Add something", onAdd, Modifier.padding(top = 12.dp), kind = ButtonKind.TONAL, icon = Glyph.ADD)
        }
        return
    }
    val times = entries.map { it.time(a.t) }
    val width = timeColumn(times)
    val line = plan.nowAt?.takeIf { plan.timed.isNotEmpty() }?.plus(plan.allDay.size)
    PlanrCard {
        entries.forEachIndexed { i, e ->
            key(e.key) {
                if (i == line) NowLine(a.t.time(a.now.toLocalTime())) else if (i > 0) RowLine()
                val time = times[i].takeIf { it.isNotEmpty() || width != null }
                when (e) {
                    is DayEntry.Due -> DueRow(e.of, time, width, a)
                    is DayEntry.Ring -> AlarmRow(e.alarm, time, width, a)
                    is DayEntry.Event -> EventRow(e.event, date, time, width, a)
                }
            }
        }
        if (line == entries.size) NowLine(a.t.time(a.now.toLocalTime()))
    }
}

private val DayEntry.key: String
    get() = when (this) {
        is DayEntry.Due -> "due ${of.reminder.id}"
        is DayEntry.Ring -> "alarm ${alarm.id}"
        is DayEntry.Event -> "event ${event.eventId} ${event.begin}"
    }

/** Nothing for an event that began before this day: it says until when it goes on. */
private fun DayEntry.time(t: TimeText): String = when {
    allDay -> "All day"
    this is DayEntry.Event && event.begin.isBefore(at) -> ""
    else -> t.time(at.toLocalTime())
}

@Composable
private fun NowLine(time: String) {
    val look = PlanrTheme.look
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp).clearAndSetSemantics { contentDescription = "It is $time now" },
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Now $time", style = look.type.small.copy(fontWeight = look.type.button.fontWeight), color = look.link)
        Box(Modifier.weight(1f).height(2.dp).background(look.link, CircleShape))
    }
}

@Composable
private fun DueRow(of: ReminderOccurrence, time: String?, width: Dp?, a: Around) {
    val r = of.reminder
    // Only the next one of a repeating reminder can be done.
    val tick = @Composable { ReminderTick(r, enabled = of.isNext) }
    val list = a.lists.firstOrNull { it.id == r.categoryId }
    val bits = buildList {
        if (r.completed) add(Bit("Done"))
        if (r.repeatRule.often.isNotEmpty()) add(Bit(r.repeatRule.often.replaceFirstChar { it.uppercase() }))
        if (r.fromXpenc) add(Bit(r.belongsTo(a.lists).joinToString(", "))) else if (list != null) add(Bit(list.name, hueOf(list.color)))
    }
    ItemRow(
        r.title, onClick = { a.open("reminder:${r.id}") }, time = time, timeWidth = width, done = r.completed,
        lead = if (r.fromXpenc) ({ HueTile(Glyph.WALLET, Hue.GREEN) }) else tick,
        detail = if (bits.isEmpty()) null else ({ DetailLine(*bits.toTypedArray()) }),
        trailing = if (r.fromXpenc) tick else r.contact?.let { { ContactButton(it) } },
    )
}

@Composable
private fun AlarmRow(alarm: Alarm, time: String?, width: Dp?, a: Around) {
    val days = a.t.days(alarm.daysMask, inSentence = true)
    ItemRow(
        alarm.label.ifBlank { "Alarm" }, onClick = { a.open("alarm:${alarm.id}") }, time = time, timeWidth = width,
        lead = { HueTile(Glyph.ALARM, null) },
        detail = { DetailLine(Bit(if (alarm.label.isBlank()) days.replaceFirstChar { it.uppercase() } else "Alarm, $days")) },
    )
}

@Composable
private fun EventRow(ev: CalendarEvent, date: LocalDate, time: String?, width: Dp?, a: Around) {
    val context = LocalContext.current
    val until = when {
        ev.allDay -> a.t.day(ev.lastDay, a.today, inSentence = true).takeIf { ev.lastDay != date }
        ev.lastDay == date -> a.t.time(ev.end.toLocalTime()).takeIf { ev.end != ev.begin }
        else -> a.t.at(ev.end, false, a.now, inSentence = true)
    }
    // A link to a video call says nothing when it is read out.
    val where = ev.location?.lineSequence()?.first()?.trim()?.takeUnless { "://" in it || it.isEmpty() }
    ItemRow(
        ev.title, onClick = { openInCalendar(context, ev) }, time = time, timeWidth = width,
        lead = { HueTile(Glyph.EVENT, Hue.PURPLE) },
        detail = { DetailLine(Bit(listOfNotNull("Event", until?.let { "until $it" }, where).joinToString(", "))) },
    )
}

private fun openInCalendar(context: Context, ev: CalendarEvent) {
    if (runCatching { context.startActivity(DeviceCalendar.openIntent(ev.eventId)) }.isFailure) Snack.show("No app on this phone can show it")
}

@Composable
private fun NotesOfTheDay(notes: List<Note>, isToday: Boolean, open: (String) -> Unit) {
    if (notes.isEmpty()) return
    SectionHead(if (isToday) "Notes edited today" else "Notes edited this day", top = 16.dp)
    PlanrCard {
        notes.forEachIndexed { i, n ->
            key(n.id) {
                if (i > 0) RowLine()
                val lines = n.preview.lineSequence().filter { it.isNotBlank() }.iterator()
                val title = n.title.ifBlank { if (lines.hasNext()) lines.next() else "Note" }
                val more = if (lines.hasNext()) lines.next() else null
                ItemRow(
                    title, onClick = { open("note:${n.id}") },
                    lead = { HueTile(Glyph.NOTE, noteHue(n.color)) },
                    detail = more?.let { { DetailLine(Bit(it)) } },
                )
            }
        }
    }
}

// ── The phone's calendar ────────────────────────────────────────────────

/** Asked once: Settings has the switch from then on. */
@Composable
private fun CalendarOffer() {
    val app = PlanrApp.instance
    val look = PlanrTheme.look
    fun answer(show: Boolean, say: String?) {
        app.settings.edit { it.copy(deviceCalendar = show, calendarAsked = true) }
        if (say != null) Snack.show(say)
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        answer(granted, if (granted) null else "PLANR wasn't allowed to read your calendar. You can change that in Settings.")
    }
    PlanrCard(Modifier.padding(top = 24.dp), padding = PaddingValues(16.dp)) {
        GivingRow(Modifier.fillMaxWidth().padding(bottom = 14.dp), lead = { HueTile(Glyph.EVENT, Hue.PURPLE) }, gap = 14.dp) {
            Column {
                Text("Show your phone's calendar here too?", style = look.type.item, color = look.text)
                Text("PLANR only reads it. Nothing leaves this phone.", style = look.type.detail, color = look.muted)
            }
        }
        ButtonPair(
            "Not now", { answer(false, "You can turn it on later in Settings") },
            "Show", { if (DeviceCalendar.hasPermission(app)) answer(true, null) else ask.launch(Manifest.permission.READ_CALENDAR) },
        )
    }
}
