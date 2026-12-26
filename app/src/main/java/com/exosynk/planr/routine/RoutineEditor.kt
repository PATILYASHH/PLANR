package com.exosynk.planr.routine

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.alarm.GroupChoice
import com.exosynk.planr.alarm.NeedsCard
import com.exosynk.planr.alarm.said
import com.exosynk.planr.data.Backup
import com.exosynk.planr.data.InstalledApp
import com.exosynk.planr.smart.Drafts
import com.exosynk.planr.ui.components.AppIcon
import com.exosynk.planr.ui.components.ButtonKind
import com.exosynk.planr.ui.components.ChoiceRow
import com.exosynk.planr.ui.components.ChoiceSheet
import com.exosynk.planr.ui.components.DaysRow
import com.exosynk.planr.ui.components.FormNote
import com.exosynk.planr.ui.components.FormPage
import com.exosynk.planr.ui.components.IconAction
import com.exosynk.planr.ui.components.ItemRow
import com.exosynk.planr.ui.components.LevelRow
import com.exosynk.planr.ui.components.NavRow
import com.exosynk.planr.ui.components.PickRow
import com.exosynk.planr.ui.components.PlanrButton
import com.exosynk.planr.ui.components.PlanrCard
import com.exosynk.planr.ui.components.PlanrField
import com.exosynk.planr.ui.components.PlanrSheet
import com.exosynk.planr.ui.components.RowLine
import com.exosynk.planr.ui.components.SectionHead
import com.exosynk.planr.ui.components.SwitchRow
import com.exosynk.planr.ui.components.TimeSheet
import com.exosynk.planr.ui.components.formSaver
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.PlanrTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalTime

// A name can still be empty here, unlike in a backup.
private val KeptRoutine = formSaver<Routine>({ Backup.json(it) }, { Backup.routine(it)!!.copy(name = it.optString("name")) })

/** What is being chosen: something about the start, a kind of step, or what one is set to. */
private enum class Choosing { STARTS, AT, UNTIL, ALARM, STEP, DND, SOUND, VOLUME, GROUP, SWITCH, MESSAGE, APP }

private enum class Starts(val title: String) { TIME("At a set time"), ALARM("When you stop an alarm"), HAND("When you run it") }

private val Trigger.starts: Starts
    get() = when (this) {
        is Trigger.Time -> Starts.TIME
        is Trigger.AlarmDismissed -> Starts.ALARM
        else -> Starts.HAND
    }

/** Makes a routine, or changes the one with [routineId]. */
@Composable
fun RoutineEditor(modifier: Modifier, routineId: Long, onDone: () -> Unit) {
    val app = PlanrApp.instance
    val alarms by remember { app.db.alarmDao().observeAll() }.collectAsState(null)
    val groups by remember { app.db.alarmGroupDao().observeAll() }.collectAsState(emptyList())
    val labels = rememberLabels(alarms, groups)
    val silence = rememberSilence()
    // How it was, and how it is in the form.
    var before by rememberSaveable(stateSaver = KeptRoutine) { mutableStateOf<Routine?>(null) }
    var form by rememberSaveable(stateSaver = KeptRoutine) { mutableStateOf<Routine?>(null) }
    var choosing by rememberSaveable { mutableStateOf<String?>(null) }
    // The step that is being changed, or the number of steps for a new one. And its group, until it is said what to do with it.
    var at by rememberSaveable { mutableIntStateOf(0) }
    var groupId by rememberSaveable { mutableLongStateOf(0) }
    // Why something that was tapped didn't happen.
    var refused by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        // Still there after the phone was turned.
        if (form != null) return@LaunchedEffect
        val draft = Drafts.routine
        Drafts.routine = null
        before = if (routineId == 0L) Routine.of("", Trigger.Time(7 * 60), emptyList()) else app.db.routineDao().get(routineId)?.with() ?: return@LaunchedEffect onDone()
        form = draft?.takeIf { routineId == 0L } ?: before
    }
    val r = form ?: return
    val trigger = r.parsedTrigger
    val steps = r.parsedActions
    fun set(how: Routine.() -> Routine) { refused = null; form = form?.how() }
    fun set(t: Trigger) = set { with(trigger = t) }
    fun put(step: Action) = set { with(actions = if (at < steps.size) steps.toMutableList().also { it[at] = step } else steps + step) }
    val choose = { what: Choosing -> { choosing = what.name } }

    FormPage(
        if (routineId == 0L) "New routine" else "Edit routine",
        changed = r != before, canSave = r.name.isNotBlank() && steps.isNotEmpty(),
        onSave = {
            // One that was run by hand had no switch, so nobody could see that it was off.
            val on = r.enabled || (trigger != Trigger.Manual && before?.parsedTrigger == Trigger.Manual)
            Routines.save(app, r.copy(name = r.name.trim(), enabled = on))
        },
        onLeave = onDone, modifier,
    ) {
        PlanrField("Name", r.name, { set { copy(name = it.take(40)) } }, Modifier.padding(top = 12.dp), placeholder = "Bedtime, Pack for school")

        SectionHead("When")
        PlanrCard(padding = PaddingValues(0.dp)) {
            PickRow("Starts", trigger.starts.title, choose(Choosing.STARTS))
            when (trigger) {
                is Trigger.Time -> {
                    RowLine()
                    PickRow(if (trigger.lasts) "From" else "At", labels.t.time(trigger.start), choose(Choosing.AT))
                    RowLine()
                    SwitchRow("Ends at a set time", trigger.lasts, { on -> set(trigger.copy(end = if (on) (trigger.start + 8 * 60) % DAY else Trigger.NO_END)) })
                    if (trigger.lasts) {
                        RowLine()
                        PickRow("Until", labels.t.time(trigger.end), choose(Choosing.UNTIL))
                        RowLine()
                        SwitchRow(
                            "Then put things back", r.undoOnEnd, { set { copy(undoOnEnd = it) } },
                            detail = "Do Not Disturb, sound, volume and alarm groups go back to how they were",
                        )
                    }
                    RowLine()
                    DaysRow("Days", trigger.days) { if (it != 0) set(trigger.copy(days = it)) else refused = "It needs at least one day." }
                }
                is Trigger.AlarmDismissed -> {
                    RowLine()
                    PickRow("Alarm", trigger.alarmId?.let { labels.alarm(it) ?: "Deleted" } ?: "Any alarm", choose(Choosing.ALARM))
                }
                else -> Unit
            }
        }
        refused?.let { FormNote(it, warn = true) }
        if (trigger == Trigger.Manual) FormNote("Run it with its button in Routines.")
        if (trigger is Trigger.AlarmDismissed && trigger.alarmId != null && labels.alarm(trigger.alarmId) == null) {
            FormNote("The alarm it waits for is deleted, so it won't start. Pick another one.", warn = true)
        }

        SectionHead("Then")
        if (steps.isEmpty()) {
            FormNote("Add at least one step: what should happen?")
        } else {
            PlanrCard(padding = PaddingValues(0.dp)) {
                steps.forEachIndexed { i, step ->
                    if (i > 0) RowLine()
                    StepRow(step, labels, onChange = { at = i; choosing = step.kind.sheet?.name }, onRemove = { set { with(actions = steps.filterIndexed { n, _ -> n != i }) } })
                }
            }
        }
        PlanrButton("Add a step", { at = steps.size; choosing = Choosing.STEP.name }, Modifier.padding(top = 12.dp), kind = ButtonKind.TONAL, icon = Glyph.ADD)
        if (!silence.ok && steps.any(Action::needsSilence)) NeedsCard("PLANR can't do this yet", listOf(silence), rememberOpen(), Modifier.padding(top = 16.dp))
        if (routineId != 0L) {
            PlanrButton(
                "Delete routine", { app.appScope.launch { Routines.deleteWithUndo(app, routineId) }; onDone() },
                Modifier.padding(top = 24.dp), kind = ButtonKind.DANGER, icon = Glyph.DELETE, wide = true,
            )
        }
    }

    val now = Choosing.entries.firstOrNull { it.name == choosing } ?: return
    // One sheet may have opened the next.
    val done = { if (choosing == now.name) choosing = null }
    val step = steps.getOrNull(at)
    when (now) {
        Choosing.STARTS -> ChoiceSheet("Starts", Starts.entries.map { it.title }, trigger.starts.ordinal, { set(startOf(Starts.entries[it], trigger, before)) }, done)
        Choosing.AT -> if (trigger is Trigger.Time) {
            TimeSheet(clock(trigger.start), { t ->
                if (t.minuteOfDay == trigger.end) refused = SAME_TIME else set(trigger.copy(start = t.minuteOfDay))
            }, done)
        }
        Choosing.UNTIL -> if (trigger is Trigger.Time) {
            TimeSheet(clock(trigger.end), { t -> if (t.minuteOfDay == trigger.start) refused = SAME_TIME else set(trigger.copy(end = t.minuteOfDay)) }, done, "Until")
        }
        Choosing.ALARM -> alarms?.let { AlarmChoice(it, (trigger as? Trigger.AlarmDismissed)?.alarmId, labels, { id -> set(Trigger.AlarmDismissed(id)) }, done) }
        Choosing.STEP -> PlanrSheet("Add a step", done) { close ->
            StepKind.entries.filter { it.sheet != null || it == StepKind.PLAN }.forEach { kind ->
                NavRow(kind.icon, null, kind.title, null, { close { kind.sheet?.let { choosing = it.name } ?: put(Action.TodayBrief) } })
            }
        }
        Choosing.DND -> ChoiceSheet(StepKind.DND.title, listOf("On", "Off"), (step as? Action.Dnd)?.let { if (it.on) 0 else 1 } ?: -1, { put(Action.Dnd(it == 0)) }, done)
        Choosing.SOUND -> ChoiceSheet(StepKind.SOUND.title, RingerMode.entries.map { it.title }, (step as? Action.Ringer)?.mode?.ordinal ?: -1, { put(Action.Ringer(RingerMode.entries[it])) }, done)
        Choosing.VOLUME -> VolumeSheet((step as? Action.MediaVolume)?.percent ?: 30, { put(Action.MediaVolume(it)) }, done)
        Choosing.GROUP -> GroupChoice(StepKind.GROUP.title, groups, (step as? Action.AlarmGroupSwitch)?.groupId, { if (it != null) { groupId = it.id; choosing = Choosing.SWITCH.name } }, done, none = null)
        Choosing.SWITCH -> ChoiceSheet(
            "${labels.group(groupId) ?: "New"} alarms", listOf("Turn on", "Turn off"),
            (step as? Action.AlarmGroupSwitch)?.takeIf { it.groupId == groupId }?.let { if (it.on) 0 else 1 } ?: -1,
            { put(Action.AlarmGroupSwitch(groupId, it == 0)) }, done,
        )
        Choosing.MESSAGE -> MessageSheet((step as? Action.Notify)?.text.orEmpty(), { put(Action.Notify(it)) }, done)
        Choosing.APP -> AppSheet((step as? Action.OpenApp)?.packageName, { put(Action.OpenApp(it)) }, done)
    }
}

private const val DAY = 24 * 60
private const val SAME_TIME = "It can't end when it starts."

private fun clock(minuteOfDay: Int): LocalTime = LocalTime.of(minuteOfDay / 60, minuteOfDay % 60)
private val LocalTime.minuteOfDay: Int get() = hour * 60 + minute

/** Another way to start. Going back to how it was saved also brings back its time or alarm. */
private fun startOf(starts: Starts, now: Trigger, before: Routine?): Trigger =
    listOfNotNull(now, before?.parsedTrigger).firstOrNull { it.starts == starts } ?: when (starts) {
        Starts.TIME -> Trigger.Time(7 * 60)
        Starts.ALARM -> Trigger.AlarmDismissed()
        Starts.HAND -> Trigger.Manual
    }

/** Where a kind of step is set. Null when there is nothing to set. */
private val StepKind.sheet: Choosing?
    get() = when (this) {
        StepKind.DND -> Choosing.DND
        StepKind.SOUND -> Choosing.SOUND
        StepKind.VOLUME -> Choosing.VOLUME
        StepKind.GROUP -> Choosing.GROUP
        StepKind.MESSAGE -> Choosing.MESSAGE
        StepKind.APP -> Choosing.APP
        else -> null
    }

@Composable
private fun StepRow(step: Action, l: RoutineLabels, onChange: () -> Unit, onRemove: () -> Unit) {
    val title = step.kind.title
    val value = when (step) {
        is Action.Dnd -> if (step.on) "On" else "Off"
        is Action.Ringer -> step.mode.title
        is Action.MediaVolume -> "${step.percent}%"
        is Action.AlarmGroupSwitch -> (l.group(step.groupId) ?: "A deleted group,") + if (step.on) " on" else " off"
        is Action.Notify -> step.text
        is Action.OpenApp -> l.app(step.packageName)
        else -> null
    }
    Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { if (value != null) PickRow(title, value, onChange) else ItemRow(title, onClick = null) }
        IconAction(Glyph.CLOSE, "Remove: $title", onRemove, tint = PlanrTheme.look.muted)
    }
}

@Composable
private fun AlarmChoice(alarms: List<Alarm>, selected: Long?, l: RoutineLabels, onPick: (Long?) -> Unit, onDismiss: () -> Unit) {
    val ids = listOf(null) + alarms.map { it.id }
    ChoiceSheet("Alarm", listOf("Any alarm") + alarms.map { it.said(l.t) }, ids.indexOf(selected), { onPick(ids[it]) }, onDismiss)
}

@Composable
private fun VolumeSheet(percent: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) = PlanrSheet(StepKind.VOLUME.title, onDismiss) { close ->
    var now by rememberSaveable { mutableIntStateOf(percent) }
    PlanrCard(padding = PaddingValues(0.dp)) { LevelRow("Volume", now, { now = it }) }
    PlanrButton("Set $now%", { close { onPick(now) } }, Modifier.padding(top = 16.dp), wide = true)
}

@Composable
private fun MessageSheet(text: String, onPick: (String) -> Unit, onDismiss: () -> Unit) = PlanrSheet(StepKind.MESSAGE.title, onDismiss) { close ->
    var now by rememberSaveable { mutableStateOf(text) }
    FormNote("It comes as a notification.")
    PlanrField("Message", now, { now = it.take(200) }, placeholder = "Pack your bag")
    PlanrButton("Done", { close { onPick(now.trim()) } }, Modifier.padding(top = 16.dp), wide = true, enabled = now.isNotBlank())
}

@Composable
private fun AppSheet(selected: String?, onPick: (String) -> Unit, onDismiss: () -> Unit) = PlanrSheet(StepKind.APP.title, onDismiss) { close ->
    val apps by produceState<List<InstalledApp>?>(null) {
        value = withContext(Dispatchers.IO) { PlanrApp.instance.apps.launchableApps(forceRefresh = true) }
    }
    var query by rememberSaveable { mutableStateOf("") }
    PlanrField("Search apps", query, { query = it }, Modifier.padding(top = 4.dp))
    val found = apps?.filter { it.label.contains(query.trim(), ignoreCase = true) }
    if (found?.isEmpty() == true) FormNote("No app is called \"${query.trim()}\"")
    LazyColumn(Modifier.padding(top = 8.dp).heightIn(max = 420.dp).selectableGroup()) {
        items(found.orEmpty(), { it.packageName }) { app ->
            ChoiceRow(app.label, app.packageName == selected, pic = { AppIcon(app.packageName, 36.dp) }) { close { onPick(app.packageName) } }
        }
    }
}
