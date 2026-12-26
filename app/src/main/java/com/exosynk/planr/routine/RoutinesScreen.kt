package com.exosynk.planr.routine

import android.app.NotificationManager
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.exosynk.planr.alarm.AlarmTime
import com.exosynk.planr.alarm.said
import com.exosynk.planr.phone.PairedDevices
import com.exosynk.planr.smart.Drafts
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.ui.components.ButtonKind
import com.exosynk.planr.ui.components.CardRows
import com.exosynk.planr.ui.components.EmptyCard
import com.exosynk.planr.ui.components.GivingRow
import com.exosynk.planr.ui.components.HueTile
import com.exosynk.planr.ui.components.NavRow
import com.exosynk.planr.ui.components.Pic
import com.exosynk.planr.ui.components.PlanrButton
import com.exosynk.planr.ui.components.PlanrCard
import com.exosynk.planr.ui.components.PlanrSwitch
import com.exosynk.planr.ui.components.SectionHead
import com.exosynk.planr.ui.components.Snack
import com.exosynk.planr.ui.components.besideLine
import com.exosynk.planr.ui.components.onceRead
import com.exosynk.planr.ui.components.openSettings
import com.exosynk.planr.ui.components.rememberNow
import com.exosynk.planr.ui.components.withMargins
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.PlanrTheme
import java.time.LocalDateTime
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

private class Saved(val routines: List<Routine>, val alarms: List<Alarm>, val groups: List<AlarmGroup>)

/** Every routine as a card that says when it starts and what it does, and whether it runs or misses something. */
@Composable
fun RoutinesScreen(room: PaddingValues, top: @Composable () -> Unit, open: (String) -> Unit) {
    val app = PlanrApp.instance
    // Null until it is read: an empty list would flash by first.
    val saved = remember {
        combine(app.db.routineDao().observeAll(), app.db.alarmDao().observeAll(), app.db.alarmGroupDao().observeAll(), ::Saved)
    }.collectAsState(null).value
    val running by remember { RoutineEngine.running(app) }.collectAsState(emptyMap())
    val labels = rememberLabels(saved?.alarms, saved?.groups.orEmpty())
    val routines = saved?.routines.orEmpty()
    // One that is off does nothing, so it misses nothing either.
    val needs = rememberNeeds(routines.filter { it.enabled || it.isByHand })
    val fix = rememberFix(needs.look, open)
    val devices = rememberPaired(needs)
    val now = rememberNow()

    LazyColumn(Modifier.fillMaxSize(), onceRead(saved != null) { rememberLazyListState() }, contentPadding = room.withMargins()) {
        item("top") { top() }
        if (saved == null) return@LazyColumn
        if (routines.isEmpty()) {
            item("nothing") {
                Box(Modifier.padding(top = 14.dp)) {
                    EmptyCard("No routines yet", "A routine does several things at once: when you come home, in your car, or at a set time.", "New routine") { open("routine:0") }
                }
            }
            item("ready") {
                SectionHead("Ready-made")
                ReadyMadeCard { Drafts.routine = it; open("routine:0") }
            }
        }
        items(routines, { it.id }) { r ->
            RoutineCard(r, running[r.id], needs[r.id].firstOrNull(), labels, { address -> devices.firstOrNull { it.address == address }?.kind }, now, open) { need ->
                fix(need) { open("routine:${r.id}") }
            }
        }
        if (routines.isNotEmpty()) {
            item("new") { PlanrButton("New routine", { open("routine:0") }, Modifier.padding(top = 10.dp), kind = ButtonKind.TEXT, icon = Glyph.ADD) }
        }
    }
}

/** @param since when it started, if it runs. 0 when nobody wrote that down. */
@Composable
private fun RoutineCard(
    r: Routine, since: Long?, need: RoutineNeed?, l: RoutineLabels, kind: (String) -> PairedDevices.Kind?, now: LocalDateTime, open: (String) -> Unit, onFix: (RoutineNeed) -> Unit,
) {
    val app = PlanrApp.instance
    val look = PlanrTheme.look
    PlanrCard(Modifier.padding(top = 12.dp), padding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 14.dp)) {
        val (icon, hue) = tile(r.parsedTrigger, kind)
        GivingRow(
            Modifier.fillMaxWidth(), lead = { HueTile(icon, hue) }, gap = 12.dp,
            // One that is only run by hand never starts by itself: a switch would do nothing.
            side = if (r.isByHand) null else ({ PlanrSwitch("${r.name} routine", r.enabled, { on -> app.appScope.launch { Routines.save(app, r.copy(enabled = on)) } }) }),
        ) {
            Column(Modifier.semantics(mergeDescendants = true) { heading() }) {
                Text(r.name, style = look.type.cardTitle, color = look.text)
                if (since != null) IsRunning(since, now, l) else if (!r.enabled && !r.isByHand) Text("Off", style = look.type.detail, color = look.muted)
            }
        }
        Line("When", RoutineText.trigger(r.parsedTrigger, l))
        Line("Then", RoutineText.actions(r.parsedActions, l))
        if (need != null) Missing(need, r.name) { onFix(need) }
        Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp)) {
            if (since != null) {
                PlanrButton("Stop", { RoutineEngine.stop(r.id); Snack.show("Stopped: ${r.name}") }, kind = ButtonKind.TONAL, icon = Glyph.STOP, name = "Stop: ${r.name}")
            } else {
                PlanrButton(
                    "Run now", { RoutineEngine.runNow(r.id); Snack.show("Running: ${r.name}") },
                    kind = ButtonKind.TONAL, icon = Glyph.PLAY, enabled = r.parsedActions.isNotEmpty(), name = "Run now: ${r.name}",
                )
            }
            PlanrButton("Edit", { open("routine:${r.id}") }, kind = ButtonKind.TEXT, name = "Edit: ${r.name}")
        }
    }
}

@Composable
private fun IsRunning(since: Long, now: LocalDateTime, l: RoutineLabels) {
    val look = PlanrTheme.look
    val style = look.type.detail.copy(fontWeight = FontWeight.Medium)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(besideLine(style).size(8.dp).background(look.link, CircleShape))
        Text(if (since == 0L) "Running now" else RoutineText.since(AlarmTime.toLocal(since), now, l.t), Modifier.alignByBaseline(), style = style, color = look.link)
    }
}

/** The first thing that keeps it from working, with a button to put it right. */
@Composable
private fun Missing(need: RoutineNeed, routine: String, onFix: () -> Unit) {
    val look = PlanrTheme.look
    GivingRow(
        Modifier.padding(top = 12.dp).fillMaxWidth().background(look.track, RoundedCornerShape(look.shape.card - 4.dp)).padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        lead = { Pic(Glyph.INFO, size = 22.dp, tint = look.text, line = true) },
        side = { PlanrButton(need.verb, onFix, name = "${need.verb}: $routine") },
        gap = 10.dp,
    ) { Text(need.short, style = look.type.body.copy(fontWeight = FontWeight.Medium, lineHeight = 20.sp), color = look.text) }
}

/** Routines to start from. Tapping one opens the form with it filled in. */
@Composable
internal fun ReadyMadeCard(onPick: (Routine) -> Unit) {
    val context = LocalContext.current
    val all = remember { readyMade(context) }
    PlanrCard { CardRows(all, { it.routine.name }) { NavRow(it.icon, it.hue, it.routine.name, it.says, { onPick(it.routine) }) } }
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
            bySelf = { Steps.isBySelf(PlanrApp.instance, it) },
        )
    }
}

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
