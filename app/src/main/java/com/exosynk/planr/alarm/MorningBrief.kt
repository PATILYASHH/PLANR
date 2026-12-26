package com.exosynk.planr.alarm

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.reminder.Reminders
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.today.TodayData
import com.exosynk.planr.today.TodaySummary
import com.exosynk.planr.ui.components.Bit
import com.exosynk.planr.ui.components.CardRows
import com.exosynk.planr.ui.components.DetailLine
import com.exosynk.planr.ui.components.EmptyCard
import com.exosynk.planr.ui.components.HueTile
import com.exosynk.planr.ui.components.ItemRow
import com.exosynk.planr.ui.components.PlanrButton
import com.exosynk.planr.ui.components.PlanrCard
import com.exosynk.planr.ui.components.SectionHead
import com.exosynk.planr.ui.components.Tick
import com.exosynk.planr.ui.components.rememberNow
import com.exosynk.planr.ui.components.timeColumn
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.PlanrTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime

/** After an alarm that asks for it: what the day holds, before anything else. */
@Composable
internal fun MorningBrief(onDone: () -> Unit, clock: () -> LocalDateTime = LocalDateTime::now) {
    val look = PlanrTheme.look
    val t = TimeText.of(LocalContext.current)
    val now = rememberNow(clock)
    val day by produceState<TodayData?>(null) { value = withContext(Dispatchers.IO) { TodaySummary.load(clock()) } }
    val title = if (now.hour in 4..11) "Good morning" else "Your day"
    Column(Modifier.fillMaxSize().background(look.bg).semantics { paneTitle = title }.safeDrawingPadding().padding(horizontal = 16.dp)) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 24.dp)) {
            Text(title, Modifier.padding(horizontal = 4.dp).semantics { heading() }, look.text, style = look.type.tabTitle)
            Text(t.wholeDate(now.toLocalDate(), now.toLocalDate()), Modifier.padding(horizontal = 4.dp), look.muted, style = look.type.value)
            day?.let { d ->
                SectionHead("Your reminders")
                val overdue = d.overdue.map { it to "Overdue" }
                val today = d.dueToday.map { it to if (it.allDay) "All day" else t.time(ReminderTime.toLocal(it.dueAt!!).toLocalTime()) }
                if (overdue.isEmpty() && today.isEmpty()) EmptyCard("Nothing due today") else ToDo(overdue + today)
                d.nextAlarm?.let { (alarm, at) ->
                    SectionHead("Next alarm")
                    PlanrCard { ItemRow(alarm.name, null, lead = { HueTile(Glyph.ALARM, null) }, detail = { DetailLine(Bit(t.at(at, false, now))) }) }
                }
                if (d.activeRoutines.isNotEmpty()) {
                    SectionHead("Routines running")
                    PlanrCard { CardRows(d.activeRoutines, { it }) { ItemRow(it, null, lead = { HueTile(Glyph.ROUTINE, null) }) } }
                }
            }
        }
        PlanrButton("Start my day", onDone, Modifier.padding(vertical = 16.dp), wide = true)
    }
}

/** Reminders, each with when it is due. What is ticked stays, so that it can be taken back. */
@Composable
private fun ToDo(reminders: List<Pair<Reminder, String>>) {
    val app = PlanrApp.instance
    val done = remember { mutableStateListOf<Long>() }
    val width = timeColumn(reminders.map { it.second })
    PlanrCard {
        CardRows(reminders, { it.first.id }) { (r, time) ->
            val isDone = r.id in done
            ItemRow(
                r.title, null, time = time, timeWidth = width, done = isDone,
                lead = {
                    Tick(isDone, r.title) { yes ->
                        if (yes) done += r.id else done -= r.id
                        app.appScope.launch { if (yes) Reminders.complete(app, r.id) else Reminders.save(app, r) }
                    }
                },
                detail = if (isDone) ({ DetailLine(Bit("Done")) }) else null,
            )
        }
    }
}
