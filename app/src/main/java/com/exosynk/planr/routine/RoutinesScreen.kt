package com.exosynk.planr.routine

import android.app.NotificationManager
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.alarm.AlarmGroup
import com.exosynk.planr.alarm.AlarmNeed
import com.exosynk.planr.alarm.NeedsCard
import com.exosynk.planr.alarm.said
import com.exosynk.planr.smart.Drafts
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.ui.components.ButtonKind
import com.exosynk.planr.ui.components.EmptyCard
import com.exosynk.planr.ui.components.GivingRow
import com.exosynk.planr.ui.components.HueTile
import com.exosynk.planr.ui.components.PlanrButton
import com.exosynk.planr.ui.components.PlanrCard
import com.exosynk.planr.ui.components.PlanrSwitch
import com.exosynk.planr.ui.components.SectionHead
import com.exosynk.planr.ui.components.Snack
import com.exosynk.planr.ui.components.onceRead
import com.exosynk.planr.ui.components.withMargins
import com.exosynk.planr.ui.components.openSettings
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.Hue
import com.exosynk.planr.ui.theme.PlanrTheme
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

private class Saved(val routines: List<Routine>, val alarms: List<Alarm>, val groups: List<AlarmGroup>)

/** Every routine as a card that says when it starts and what it does, then a few ready-made ones. */
@Composable
fun RoutinesScreen(room: PaddingValues, top: @Composable () -> Unit, open: (String) -> Unit) {
    val app = PlanrApp.instance
    // Null until it is read: an empty list would flash by first.
    val saved = remember {
        combine(app.db.routineDao().observeAll(), app.db.alarmDao().observeAll(), app.db.alarmGroupDao().observeAll(), ::Saved)
    }.collectAsState(null).value
    val running by remember { RoutineEngine.running(app) }.collectAsState(emptyMap())
    val labels = rememberLabels(saved?.alarms, saved?.groups.orEmpty())
    val silence = rememberSilence()

    val routines = saved?.routines.orEmpty()
    val ideas = Routines.templates().filter { idea -> routines.none { it.name.equals(idea.name, ignoreCase = true) } }
    val blocked = !silence.ok && routines.any { (it.enabled || it.isByHand) && it.parsedActions.any(Action::needsSilence) }

    LazyColumn(Modifier.fillMaxSize(), onceRead(saved != null) { rememberLazyListState() }, contentPadding = room.withMargins()) {
        item("top") { top() }
        if (saved == null) return@LazyColumn
        if (blocked) item("needs") { NeedsCard("Routines can't do everything yet", listOf(silence), rememberOpen(), Modifier.padding(top = 14.dp)) }
        if (routines.isEmpty()) {
            item("nothing") {
                Box(Modifier.padding(top = 14.dp)) {
                    EmptyCard("No routines yet", "A routine does several things at once, at a set time or when you stop an alarm.", "New routine") { open("routine:0") }
                }
            }
        }
        items(routines, { it.id }) { r -> RoutineCard(r, r.id in running, labels, open) }
        if (routines.isNotEmpty()) {
            item("new") { PlanrButton("New routine", { open("routine:0") }, Modifier.padding(top = 10.dp), kind = ButtonKind.TEXT, icon = Glyph.ADD) }
        }
        if (ideas.isNotEmpty()) {
            item("ideas") { SectionHead("Ready-made") }
            items(ideas, { "idea-" + it.name }) { IdeaCard(it, labels, open) }
        }
    }
}

@Composable
private fun RoutineCard(r: Routine, running: Boolean, l: RoutineLabels, open: (String) -> Unit) {
    val app = PlanrApp.instance
    val state = if (running) "Running now" else if (!r.enabled && !r.isByHand) "Off" else null
    Described(
        r, l, state, Modifier.padding(top = 12.dp),
        // One that is only run by hand never starts by itself: a switch would do nothing.
        switch = if (r.isByHand) null else ({ PlanrSwitch("${r.name} routine", r.enabled, { on -> app.appScope.launch { Routines.save(app, r.copy(enabled = on)) } }) }),
    ) {
        PlanrButton(
            "Run now", { RoutineEngine.runNow(r.id); Snack.show("Running: ${r.name}") },
            kind = ButtonKind.TONAL, icon = Glyph.PLAY, enabled = r.parsedActions.isNotEmpty(), name = "Run now: ${r.name}",
        )
        PlanrButton("Edit", { open("routine:${r.id}") }, kind = ButtonKind.TEXT, name = "Edit: ${r.name}")
    }
}

@Composable
private fun IdeaCard(idea: Routine, l: RoutineLabels, open: (String) -> Unit) {
    val app = PlanrApp.instance
    Described(idea, l, null, Modifier.padding(bottom = 12.dp)) {
        PlanrButton("Add", { app.appScope.launch { Routines.addWithUndo(app, idea) } }, kind = ButtonKind.TONAL, icon = Glyph.ADD, name = "Add: ${idea.name}")
        PlanrButton("Change first", { Drafts.routine = idea; open("routine:0") }, kind = ButtonKind.TEXT, name = "Change first: ${idea.name}")
    }
}

@Composable
private fun Described(
    r: Routine, l: RoutineLabels, state: String?, modifier: Modifier, switch: (@Composable () -> Unit)? = null, buttons: @Composable () -> Unit,
) {
    val look = PlanrTheme.look
    PlanrCard(modifier, padding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 14.dp)) {
        val (icon, hue) = tile(r.parsedTrigger)
        GivingRow(Modifier.fillMaxWidth(), lead = { HueTile(icon, hue) }, side = switch, gap = 12.dp) {
            Column(Modifier.semantics(mergeDescendants = true) { heading() }) {
                Text(r.name, style = look.type.cardTitle, color = look.text)
                if (state != null) Text(state, style = look.type.detail, color = if (state == "Off") look.muted else look.link)
            }
        }
        Line("When", RoutineText.trigger(r.parsedTrigger, l))
        Line("Then", RoutineText.actions(r.parsedActions, l))
        Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp)) { buttons() }
    }
}

/** "When" and "Then" are as wide as each other, whatever the size of the text, and what comes after them starts below the name. */
@Composable
private fun Line(label: String, text: String) {
    val look = PlanrTheme.look
    val style = look.type.body.copy(lineHeight = 20.sp)
    val bold = style.copy(fontWeight = FontWeight.Medium)
    val measurer = rememberTextMeasurer()
    val width = with(LocalDensity.current) { listOf("When", "Then").maxOf { measurer.measure(it, bold, softWrap = false).size.width }.toDp() } + 8.dp
    Row(Modifier.fillMaxWidth().padding(top = 6.dp).semantics(mergeDescendants = true) { }) {
        Text(label, Modifier.width(max(width, 52.dp)), style = bold, color = look.muted, softWrap = false)
        Text(text, Modifier.weight(1f), style = style, color = look.text)
    }
}

private val Routine.isByHand: Boolean get() = parsedTrigger == Trigger.Manual

private fun tile(t: Trigger): Pair<Glyph, Hue?> = when (t) {
    Trigger.Manual -> Glyph.ROUTINE to null
    is Trigger.AlarmDismissed -> Glyph.SUN to Hue.ORANGE
    is Trigger.Time -> if (t.lasts && t.end < t.start && !t.allDay) Glyph.BEDTIME to Hue.PURPLE else Glyph.SCHEDULE to Hue.BLUE
    is Trigger.Place -> Glyph.PLACE to Hue.GREEN
    is Trigger.Bluetooth -> Glyph.BLUETOOTH to Hue.BLUE
    is Trigger.Wifi -> Glyph.WIFI to Hue.PURPLE
    is Trigger.Power -> Glyph.CHARGING to Hue.GREEN
    is Trigger.Several -> t.parts.firstOrNull()?.let(::tile) ?: (Glyph.ROUTINE to null)
}

// ── What the form needs too ─────────────────────────────────────────────

/** @param alarms null while they are read, so that none of them is taken for deleted. */
@Composable
internal fun rememberLabels(alarms: List<Alarm>?, groups: List<AlarmGroup>): RoutineLabels {
    val t = TimeText.of(LocalContext.current)
    return remember(alarms, groups, t.is24Hour) {
        RoutineLabels(
            t, app = PlanrApp.instance.apps::labelOf,
            alarm = { id -> if (alarms == null) "" else alarms.firstOrNull { it.id == id }?.said(t) },
            group = { id -> groups.firstOrNull { it.id == id }?.name },
            bySelf = { it != Action.Wifi(true) && it != Action.Wifi(false) && it != Action.Bluetooth(true) && it != Action.Bluetooth(false) },
        )
    }
}

/** Android lets an app silence the phone only once that is allowed in its settings. */
internal val Action.needsSilence: Boolean get() = this is Action.Dnd || this == Action.Ringer(RingerMode.SILENT)

/** Whether PLANR may silence the phone. Looks again on the way back from the phone's settings. */
@Composable
internal fun rememberSilence(): AlarmNeed {
    val context = LocalContext.current
    fun look() = context.getSystemService(NotificationManager::class.java)?.isNotificationPolicyAccessGranted == true
    var ok by remember { mutableStateOf(look()) }
    LifecycleResumeEffect(Unit) {
        ok = look()
        onPauseOrDispose { }
    }
    return AlarmNeed(
        "Do Not Disturb", "PLANR can turn it on or off, and the sound off, once you allow it.", ok,
        Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS),
    )
}

@Composable
internal fun rememberOpen(): (AlarmNeed) -> Unit {
    val context = LocalContext.current
    return { need -> need.fix?.let { context.openSettings(it) } }
}
