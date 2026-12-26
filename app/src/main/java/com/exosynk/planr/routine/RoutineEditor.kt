package com.exosynk.planr.routine

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.alarm.AlarmGroup
import com.exosynk.planr.alarm.MissingCard
import com.exosynk.planr.data.Backup
import com.exosynk.planr.phone.WifiJoin
import com.exosynk.planr.smart.Drafts
import com.exosynk.planr.ui.Pages
import com.exosynk.planr.ui.change
import com.exosynk.planr.ui.components.AllowRow
import com.exosynk.planr.ui.components.ButtonKind
import com.exosynk.planr.ui.components.FormNote
import com.exosynk.planr.ui.components.FormPage
import com.exosynk.planr.ui.components.LocalUnsaved
import com.exosynk.planr.ui.components.PlanrButton
import com.exosynk.planr.ui.components.PlanrCard
import com.exosynk.planr.ui.components.PlanrField
import com.exosynk.planr.ui.components.RowLine
import com.exosynk.planr.ui.components.SectionHead
import com.exosynk.planr.ui.components.Segmented
import com.exosynk.planr.ui.components.SwitchRow
import com.exosynk.planr.ui.components.formSaver
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.PlanrTheme
import com.exosynk.planr.ui.turn
import kotlinx.coroutines.launch

// A name can still be empty here, unlike in a backup.
private val KeptRoutine = formSaver<Routine>({ Backup.json(it) }, { Backup.routine(it)!!.copy(name = it.optString("name")) })

/** Makes a routine, or changes the one with [routineId]. [open] opens another page of PLANR on top of it. */
@Composable
fun RoutineEditor(modifier: Modifier, routineId: Long, open: (String) -> Unit, onDone: () -> Unit) {
    val app = PlanrApp.instance
    // Null while they are read, so that none of them is taken for deleted.
    val alarms by remember { app.db.alarmDao().observeAll() }.collectAsState(null)
    val groups by remember { app.db.alarmGroupDao().observeAll() }.collectAsState(null)
    // How it was, and what the form begins with. Both outlive turning the phone.
    var before by rememberSaveable(stateSaver = KeptRoutine) { mutableStateOf<Routine?>(null) }
    var first by rememberSaveable(stateSaver = KeptRoutine) { mutableStateOf<Routine?>(null) }
    LaunchedEffect(Unit) {
        if (first != null) return@LaunchedEffect
        val draft = Drafts.routine?.takeIf { routineId == 0L }
        Drafts.routine = null
        before = if (routineId == 0L) Routine.of("", Trigger.Several(true, emptyList()), emptyList()) else app.db.routineDao().get(routineId)?.with() ?: return@LaunchedEffect onDone()
        first = draft ?: before
    }
    Editor(before ?: return, first ?: return, alarms ?: return, groups ?: return, modifier, open, onDone)
}

// What is open over the form, by its name. The two lists, or what is being set: see [Part].
private const val CONDITIONS = "conditions"
private const val STEPS = "steps"
private const val IF = "if"
private const val THEN = "then"
private val Parts = Pages.saver(setOf(CONDITIONS, STEPS, IF, THEN))

/**
 * A condition or a step that is being set: "if:TIME:2", "then:GROUP:0:17". It says its kind, and
 * which one it is, counted from 0; one more than there are is a new one. Then the alarm group, once that is picked.
 */
private class Part(name: String) {
    private val parts = name.split(':')
    val what = parts[0]
    val kind = parts.getOrNull(1)
    val at = parts.getOrNull(2)?.toIntOrNull() ?: 0
    val group = parts.getOrNull(3)?.toLongOrNull()
}

/**
 * Conditions and steps are rows of the form. Each is chosen and set on pages of its own, or on a
 * sheet, and is only in the form once that is done.
 */
@Composable
private fun Editor(was: Routine, first: Routine, alarms: List<Alarm>, groups: List<AlarmGroup>, modifier: Modifier, open: (String) -> Unit, onDone: () -> Unit) {
    val app = PlanrApp.instance
    val look = PlanrTheme.look
    val labels = rememberLabels(alarms, groups)
    var form by rememberSaveable(stateSaver = KeptRoutine) { mutableStateOf<Routine?>(first) }
    // Whether all of the conditions are needed. A routine with only one doesn't say.
    var all by rememberSaveable { mutableStateOf(first.parsedTrigger.needsAll) }
    // What was typed, by the names of the networks. It never becomes a part of the routine.
    var typed by rememberSaveable { mutableStateOf(emptyMap<String, String>()) }
    // Another number each time the form is filled in at one go: it then begins at its top again.
    var filled by rememberSaveable { mutableIntStateOf(0) }
    val pages = rememberSaveable(saver = Parts) { Pages() }
    val kept = rememberSaveableStateHolder()
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }

    val r = form ?: return
    val conditions = r.rows
    val steps = r.parsedActions
    val passwords = typed.filterKeys { name -> steps.any { it is Action.JoinWifi && it.name == name } }
    val changed = r != was || passwords.isNotEmpty()

    fun set(how: Routine.() -> Routine) { form = form?.how() }
    fun set(rows: List<Trigger>) = set { with(trigger = triggerOf(rows.distinct(), all)) }
    // By hand rules out the others, and they rule out by hand.
    fun put(t: Trigger, at: Int) = set(if (at < conditions.size) conditions.replace(at, t) else conditions - Trigger.Manual + t)
    fun put(a: Action, at: Int) = set { with(actions = if (at < steps.size) steps.replace(at, a) else steps + a) }

    fun toForm() = kept.change(pages) { leaveAll() }
    // The form's own page, not another one of PLANR.
    fun page(name: String) = kept.change(pages) { this.open(name) }
    fun sheet(name: String) { toForm(); sheet = name }
    fun choose(kind: ConditionKind, at: Int) = when (kind) {
        ConditionKind.TIME, ConditionKind.PLACE, ConditionKind.DEVICE, ConditionKind.NETWORK -> page("$IF:${kind.name}:$at")
        ConditionKind.ALARM, ConditionKind.CHARGER, ConditionKind.TAG -> sheet("$IF:${kind.name}:$at")
        ConditionKind.HAND -> { put(Trigger.Manual, at); toForm() }
    }
    fun choose(kind: StepKind, at: Int) = when (kind) {
        StepKind.JOIN, StepKind.DEVICE -> page("$THEN:${kind.name}:$at")
        StepKind.PLAN -> { put(Action.TodayBrief, at); toForm() }
        else -> sheet("$THEN:${kind.name}:$at")
    }

    // Out here it stays known while a page is open over the form.
    val needs = rememberNeeds(listOf(r.copy(name = "")), passwords.keys, if (was.enabled) was.parsedTrigger.conditions else emptyList()) ?: return
    val fix = rememberFix(needs.look, open)
    val isUnsaved = LocalUnsaved.current
    SideEffect { isUnsaved(changed || pages.top != null || sheet != null) }

    AnimatedContent(pages.top, Modifier.fillMaxSize(), transitionSpec = { turn(look) }, contentKey = { it?.visit ?: 0 }, label = "part") { page ->
        kept.SaveableStateProvider(page?.visit ?: 0) {
            // A second tap, while the page slides out, must not leave the one below it, too.
            val back = { if (pages.top == page) kept.change(pages) { leave() } }
            val part = page?.let { Part(it.name) }
            when (part?.what) {
                null -> CompositionLocalProvider(LocalUnsaved provides {}) {
                    key(filled) {
                        FormPage(
                            if (was.id == 0L) "New routine" else "Edit routine", changed, canSave = RoutineLogic.missing(r) == null,
                            onSave = { save(app, r, was, passwords) }, onLeave = onDone, modifier,
                        ) {
                            PlanrField("Name", r.name, { set { copy(name = it.take(40)) } }, Modifier.padding(top = 12.dp), placeholder = "For example, Leaving home")
                            When(
                                conditions, all, labels, { all = it; set(conditions) }, onAdd = { page(CONDITIONS) }, onChange = { choose(conditions[it].kind, it) },
                                onRemove = { set(conditions.without(it)) },
                            )
                            RoutineLogic.clash(r.parsedTrigger)?.let { FormNote(it, warn = true) }
                            Then(steps, labels, onAdd = { page(STEPS) }, onChange = { choose(steps[it].kind, it) }, onRemove = { set { with(actions = steps.without(it)) } })
                            // Not while nobody has begun: an empty form explains itself.
                            if (changed) RoutineLogic.missing(r)?.let { if (it != RoutineLogic.clash(r.parsedTrigger)) FormNote(it) }

                            val missing = needs[r.id]
                            if (missing.isNotEmpty()) {
                                MissingCard("PLANR can't do this yet", missing, Modifier.padding(top = 16.dp)) { need ->
                                    val onFix = {
                                        fix(need) { itself ->
                                            if (itself is Fix.Condition) choose(conditions[itself.index].kind, itself.index)
                                            if (itself is Fix.Step) choose(steps[itself.index].kind, itself.index)
                                        }
                                    }
                                    AllowRow(need.title, need.why, allowed = false, needed = true, onFix, mark = false, verb = need.verb)
                                }
                            }
                            val goesBack = RoutineText.putBack(steps, labels)
                            if (r.parsedTrigger.lasts && goesBack != null) {
                                SectionHead("When it ends", top = 16.dp)
                                PlanrCard(padding = PaddingValues(0.dp)) {
                                    SwitchRow(
                                        "Put everything back", r.undoOnEnd, { set { copy(undoOnEnd = it) } },
                                        detail = if (r.undoOnEnd) goesBack else "Everything stays as the routine left it",
                                    )
                                }
                            }
                            if (was.id == 0L && !changed) {
                                SectionHead("Or start with a ready-made one", top = 22.dp)
                                ReadyMadeCard { form = it; all = it.parsedTrigger.needsAll; filled++ }
                            }
                            if (was.id != 0L) {
                                PlanrButton(
                                    "Delete routine", { app.appScope.launch { Routines.deleteWithUndo(app, was.id) }; onDone() },
                                    Modifier.padding(top = 24.dp), kind = ButtonKind.DANGER, icon = Glyph.DELETE, wide = true,
                                )
                            }
                        }
                    }
                }
                CONDITIONS -> ConditionList(conditions.any { it != Trigger.Manual }, modifier, back) { choose(it, conditions.size) }
                STEPS -> StepList(modifier, back) { choose(it, steps.size) }
                IF -> ConditionPage(part.kind, remember { conditions.getOrNull(part.at) }, modifier, back) { put(it, part.at); toForm() }
                THEN -> StepPage(part.kind, remember { steps.getOrNull(part.at) }, typed, modifier, back) { step, password ->
                    put(step, part.at)
                    if (step is Action.JoinWifi) typed = if (password.isNotEmpty() || !WifiJoin.knows(app, step.name)) typed + (step.name to password) else typed - step.name
                    toForm()
                }
            }
        }
    }

    sheet?.let { name ->
        val part = Part(name)
        // One sheet may have opened the next.
        val done = { if (sheet == name) sheet = null }
        key(name) {
            if (part.what == IF) {
                ConditionSheet(part.kind, conditions.getOrNull(part.at), alarms, labels.t, { put(it, part.at) }, done)
            } else {
                StepSheet(part.kind, steps.getOrNull(part.at), r.name, groups, part.group, { sheet = "$THEN:${part.kind}:${part.at}:$it" }, { put(it, part.at) }, done)
            }
        }
    }
}

/** Keeps the routine, and the passwords apart from it. */
private suspend fun save(app: PlanrApp, r: Routine, was: Routine, passwords: Map<String, String>) {
    passwords.forEach { (name, password) -> WifiJoin.setPassword(app, name, password) }
    r.parsedActions.filterIsInstance<Action.JoinWifi>().forEach { WifiJoin.askAndroid(app, it.name) }
    // One that was run by hand had no switch, so nobody could see that it was off.
    val on = r.enabled || (r.parsedTrigger != Trigger.Manual && was.parsedTrigger == Trigger.Manual)
    Routines.save(app, r.copy(name = r.name.trim(), enabled = on))
}

@Composable
private fun When(
    conditions: List<Trigger>, all: Boolean, l: RoutineLabels, onAll: (Boolean) -> Unit, onAdd: () -> Unit, onChange: (Int) -> Unit, onRemove: (Int) -> Unit,
) {
    SectionHead("When", top = 16.dp)
    if (conditions.size > 1) {
        Segmented(listOf("All of these", "Any of these"), if (all) 0 else 1, { onAll(it == 0) }, Modifier.padding(bottom = 8.dp), role = Role.RadioButton)
    }
    PlanrCard(padding = PaddingValues(0.dp)) {
        conditions.forEachIndexed { i, t ->
            PartRow(t.kind.icon, t.kind.hue, RoutineText.row(t, l), if (t == Trigger.Manual) null else ({ onChange(i) })) { onRemove(i) }
            RowLine()
        }
        AddRow("Add a condition", onAdd)
    }
}

@Composable
private fun Then(steps: List<Action>, l: RoutineLabels, onAdd: () -> Unit, onChange: (Int) -> Unit, onRemove: (Int) -> Unit) {
    SectionHead("Then", top = 16.dp)
    PlanrCard(padding = PaddingValues(0.dp)) {
        steps.forEachIndexed { i, a ->
            PartRow(a.kind.icon, a.kind.hue, RoutineText.row(a, l), if (a == Action.TodayBrief) null else ({ onChange(i) })) { onRemove(i) }
            RowLine()
        }
        AddRow("Add a step", onAdd)
    }
}

/** Its conditions as rows. Running it by hand is one, too. */
private val Routine.rows: List<Trigger> get() = parsedTrigger.let { if (it == Trigger.Manual) listOf(it) else it.conditions }

private fun <T> List<T>.replace(at: Int, by: T): List<T> = mapIndexed { i, it -> if (i == at) by else it }
private fun <T> List<T>.without(at: Int): List<T> = filterIndexed { i, _ -> i != at }
