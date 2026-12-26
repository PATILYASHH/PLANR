package com.exosynk.planr.alarm

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.smart.Drafts
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.ui.components.Big
import com.exosynk.planr.ui.components.Bit
import com.exosynk.planr.ui.components.ButtonKind
import com.exosynk.planr.ui.components.CardRows
import com.exosynk.planr.ui.components.ConfirmDialog
import com.exosynk.planr.ui.components.DetailLine
import com.exosynk.planr.ui.components.EmptyCard
import com.exosynk.planr.ui.components.ItemRow
import com.exosynk.planr.ui.components.MenuItem
import com.exosynk.planr.ui.components.MoreMenu
import com.exosynk.planr.ui.components.Pic
import com.exosynk.planr.ui.components.PlanrButton
import com.exosynk.planr.ui.components.PlanrCard
import com.exosynk.planr.ui.components.PlanrSwitch
import com.exosynk.planr.ui.components.SectionHead
import com.exosynk.planr.ui.components.onceRead
import com.exosynk.planr.ui.components.rememberNow
import com.exosynk.planr.ui.components.withMargins
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.PlanrTheme
import com.exosynk.planr.ui.theme.moves
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.time.LocalDateTime

private class Saved(val alarms: List<Alarm>, val groups: List<AlarmGroup>)

/** What every row needs to know. */
private class Around(val now: LocalDateTime, val t: TimeText, val open: (String) -> Unit, val onMove: (Alarm) -> Unit)

/** Every alarm: those of a group under the group's own switch, then the others. */
@Composable
fun AlarmScreen(room: PaddingValues, top: @Composable () -> Unit, open: (String) -> Unit, clock: () -> LocalDateTime = LocalDateTime::now) {
    val app = PlanrApp.instance
    val t = TimeText.of(LocalContext.current)
    val now = rememberNow(clock)
    // Null until it is read: an empty list would flash by first.
    val saved = remember {
        combine(app.db.alarmDao().observeAll(), app.db.alarmGroupDao().observeAll()) { alarms, groups -> Saved(alarms, groups) }
    }.collectAsState(null).value
    val needs = rememberAlarmNeeds()
    val missing = needs.missing
    // The alarm to move, and the groups to rename (0 for a new one) and to delete.
    var moving by rememberSaveable { mutableStateOf<Long?>(null) }
    var naming by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleting by rememberSaveable { mutableStateOf<Long?>(null) }

    val alarms = saved?.alarms.orEmpty()
    val groups = saved?.groups.orEmpty()
    val others = alarms.filter { a -> groups.none { it.id == a.groupId } }
    val around = Around(now, t, open, onMove = { moving = it.id })

    LazyColumn(Modifier.fillMaxSize(), onceRead(saved != null) { rememberLazyListState() }, contentPadding = room.withMargins()) {
        item("top") { top() }
        if (saved == null) return@LazyColumn
        if (alarms.isEmpty()) {
            item("nothing") { Box(Modifier.padding(top = 16.dp)) { EmptyCard("No alarms yet", action = "Add an alarm", onAction = { open("alarm:0") }) } }
        } else {
            item("next") { Next(alarms, groups, now, t) }
            if (missing.isNotEmpty()) item("needs") { NeedsCard(HELD_BACK, missing, needs.fix, Modifier.padding(top = 14.dp)) }
        }
        groups.forEachIndexed { i, group ->
            item("group${group.id}") {
                Column {
                    SectionHead(group.name, top = if (i == 0) 12.dp else 20.dp) {
                        Row {
                            PlanrSwitch("All ${group.name} alarms", group.enabled, { on -> app.appScope.launch { Alarms.setGroupEnabled(app, group.id, on) } })
                            MoreMenu(
                                group.name,
                                listOf(
                                    MenuItem("Rename group", Glyph.EDIT) { naming = group.id },
                                    MenuItem("Delete group", Glyph.DELETE, danger = true) { deleting = group.id },
                                ),
                            )
                        }
                    }
                    val those = alarms.filter { it.groupId == group.id }
                    if (those.isEmpty()) EmptyCard("No alarms in this group", "Move one here from its menu.") else AlarmCard(those, group, around)
                }
            }
        }
        if (others.isNotEmpty()) {
            item("others") {
                Column {
                    if (groups.isNotEmpty()) SectionHead("Other alarms")
                    AlarmCard(others, null, around, Modifier.padding(top = if (groups.isEmpty()) 14.dp else 0.dp))
                }
            }
        }
        if (alarms.isNotEmpty() || groups.isNotEmpty()) {
            item("new group") { PlanrButton("New group", { naming = 0 }, Modifier.padding(top = 10.dp), kind = ButtonKind.TEXT, icon = Glyph.ADD) }
        }
    }

    alarms.firstOrNull { it.id == moving }?.let { a ->
        GroupChoice("Move to a group", groups, a.groupId, { to -> app.appScope.launch { Alarms.moveTo(app, a, to) } }, { moving = null })
    }
    naming?.let { id ->
        val which = groups.firstOrNull { it.id == id }
        if (which != null || id == 0L) GroupSheet(which, onSaved = { }, onDismiss = { naming = null })
    }
    groups.firstOrNull { it.id == deleting }?.let { group ->
        ConfirmDialog(
            "Delete the group ${group.name}?", whatStays(alarms.count { it.groupId == group.id }, group.enabled), "Delete group",
            onConfirm = { deleting = null; app.appScope.launch { Alarms.deleteGroup(app, group.id) } },
            onDismiss = { deleting = null }, danger = true,
        )
    }
}

/** What happens to the alarms of a group that is deleted. Those it kept quiet may ring again. */
internal fun whatStays(alarms: Int, groupOn: Boolean): String = when {
    alarms == 0 -> "There are no alarms in it."
    alarms == 1 -> if (groupOn) "Its alarm stays, without a group." else "Its alarm stays, and rings again if its own switch is on."
    else -> if (groupOn) "Its $alarms alarms stay, without a group." else "Its $alarms alarms stay, and ring again if their own switch is on."
}

/** The one that rings next. */
@Composable
private fun Next(alarms: List<Alarm>, groups: List<AlarmGroup>, now: LocalDateTime, t: TimeText) {
    val look = PlanrTheme.look
    val next = Alarms.nextOf(alarms, groups, now)
    Row(Modifier.padding(start = 4.dp, end = 4.dp, top = 16.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Pic(Glyph.SCHEDULE, size = 22.dp, tint = look.link)
        Text(
            if (next == null) "All alarms are off" else "Next: " + (next.first.label.ifBlank { null }?.let { "$it, " } ?: "") + t.at(next.second, allDay = false, now, inSentence = true),
            style = look.type.item, color = look.text,
        )
    }
}

@Composable
private fun AlarmCard(alarms: List<Alarm>, group: AlarmGroup?, a: Around, modifier: Modifier = Modifier) =
    PlanrCard(modifier.animateContentSize(PlanrTheme.look.moves())) { CardRows(alarms, { it.id }) { AlarmRow(it, group, a) } }

@Composable
private fun AlarmRow(alarm: Alarm, group: AlarmGroup?, a: Around) {
    val app = PlanrApp.instance
    val said = alarm.said(a.t)
    val rings = alarm.enabled && group?.enabled != false
    ItemRow(
        alarm.name, onClick = { a.open("alarm:${alarm.id}") }, name = said,
        time = a.t.time(alarm.time), big = if (rings) Big.LOUD else Big.QUIET,
        detail = { DetailLine(Bit(alarm.about(a.t, a.now, group))) },
        trailing = { PlanrSwitch(said, alarm.enabled, { on -> app.appScope.launch { Alarms.turn(app, alarm, on) } }) },
        menu = buildList {
            if (rings && alarm.isRepeating) {
                val skipped = alarm.skips(a.now)
                add(
                    if (skipped == null) MenuItem("Skip next", Glyph.SKIP) { app.appScope.launch { Alarms.skipNextWithUndo(app, alarm) } }
                    else MenuItem("Don't skip ${a.t.day(skipped.toLocalDate(), a.now.toLocalDate(), inSentence = true)}", Glyph.UNDO) { app.appScope.launch { Alarms.undoSkip(app, alarm) } },
                )
            }
            add(MenuItem("Move to a group", Glyph.FOLDER) { a.onMove(alarm) })
            // Two of the same help nobody, so the copy opens to be changed. It is there once it is saved.
            add(MenuItem("Duplicate", Glyph.COPY) { Drafts.alarm = alarm.copy(id = 0, skippedAt = 0); a.open("alarm:0") })
            add(MenuItem("Delete", Glyph.DELETE, danger = true) { app.appScope.launch { Alarms.deleteWithUndo(app, alarm) } })
        },
    )
}
