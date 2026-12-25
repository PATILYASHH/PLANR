package com.exosynk.planr.alarm

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.data.Backup
import com.exosynk.planr.smart.Drafts
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.ui.components.ButtonKind
import com.exosynk.planr.ui.components.ChoiceSheet
import com.exosynk.planr.ui.components.DateSheet
import com.exosynk.planr.ui.components.DaysRow
import com.exosynk.planr.ui.components.FormNote
import com.exosynk.planr.ui.components.FormPage
import com.exosynk.planr.ui.components.LevelRow
import com.exosynk.planr.ui.components.PickRow
import com.exosynk.planr.ui.components.PlanrButton
import com.exosynk.planr.ui.components.PlanrCard
import com.exosynk.planr.ui.components.PlanrField
import com.exosynk.planr.ui.components.RowLine
import com.exosynk.planr.ui.components.SectionHead
import com.exosynk.planr.ui.components.Snack
import com.exosynk.planr.ui.components.SwitchRow
import com.exosynk.planr.ui.components.TimeSheet
import com.exosynk.planr.ui.components.formSaver
import com.exosynk.planr.ui.components.rememberNow
import com.exosynk.planr.ui.theme.Glyph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime

private val KeptAlarm = formSaver<Alarm>(Backup::json, Backup::alarm)

/** The rows that open something to choose from. */
private enum class Choosing { TIME, DATE, PATTERN, SNOOZE, OFTEN, STOP, GROUP }

/** Makes an alarm, or changes the one with [alarmId]. */
@Composable
fun AlarmEditor(modifier: Modifier, alarmId: Long, onDone: () -> Unit, clock: () -> LocalDateTime = LocalDateTime::now) {
    val app = PlanrApp.instance
    val t = TimeText.of(LocalContext.current)
    val now = rememberNow(clock)
    val today = now.toLocalDate()
    val groups by remember { app.db.alarmGroupDao().observeAll() }.collectAsState(emptyList())
    // How it was, and how it is in the form.
    var before by rememberSaveable(stateSaver = KeptAlarm) { mutableStateOf<Alarm?>(null) }
    var form by rememberSaveable(stateSaver = KeptAlarm) { mutableStateOf<Alarm?>(null) }
    var choosing by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        // Still there after the phone was turned.
        if (form != null) return@LaunchedEffect
        val draft = Drafts.alarm
        Drafts.alarm = null
        before = if (alarmId == 0L) Alarm() else app.db.alarmDao().get(alarmId) ?: return@LaunchedEffect onDone()
        form = draft?.takeIf { alarmId == 0L } ?: before
    }
    val a = form ?: return
    fun set(how: Alarm.() -> Alarm) { form = form?.how() }
    val choose = { what: Choosing -> { choosing = what.name } }
    val group = groups.firstOrNull { it.id == a.groupId }
    val next = AlarmTime.next(a.ready(now), now)
    val silent = a.sound == Alarm.SILENT

    FormPage(
        if (alarmId == 0L) "New alarm" else "Edit alarm",
        changed = a != before, canSave = true,
        onSave = { Alarms.saveAndSay(app, a.ready(clock())) },
        onLeave = onDone, modifier,
    ) {
        if (alarmId != 0L && !a.enabled) FormNote("This alarm is off. Saving it turns it on.")
        PlanrField("Name (optional)", a.label, { set { copy(label = it.take(40)) } }, Modifier.padding(top = 12.dp), placeholder = "Wake up, Take medicine")

        SectionHead("When")
        PlanrCard(padding = PaddingValues(0.dp)) {
            PickRow("Time", t.time(a.time), choose(Choosing.TIME), big = true)
            RowLine()
            DaysRow("Days", a.daysMask) { set { copy(daysMask = it) } }
            if (!a.isRepeating && next != null) {
                RowLine()
                PickRow("Date", t.date(next.toLocalDate(), today), choose(Choosing.DATE))
            }
        }
        if (group?.enabled == false) FormNote("The group ${group.name} is off, so this alarm won't ring.", warn = true)
        else if (next != null) FormNote("Rings in ${AlarmTime.until(now, next)}")

        SectionHead("Sound")
        PlanrCard(padding = PaddingValues(0.dp)) {
            PickRow("Sound", soundName(a.sound), rememberSoundPicker(a.sound) { set { copy(sound = it) } })
            if (!silent) {
                RowLine()
                LevelRow("Volume", a.volume, { set { copy(volume = it) } }, least = 5)
                RowLine()
                SwitchRow("Start quietly", a.gradualVolume, { set { copy(gradualVolume = it) } }, detail = "Gets louder over 30 seconds")
            }
            RowLine()
            SwitchRow("Say the time and name", a.readAloud, { set { copy(readAloud = it) } })
        }

        SectionHead("Vibration")
        PlanrCard(padding = PaddingValues(0.dp)) {
            SwitchRow("Vibrate", a.vibrate, { set { copy(vibrate = it) } })
            if (a.vibrate) {
                RowLine()
                PickRow("Pattern", a.pattern.title, choose(Choosing.PATTERN))
            }
        }
        if (silent && !a.vibrate && !a.readAloud) FormNote("This alarm makes no sound and doesn't vibrate.", warn = true)

        SectionHead("Snoozing")
        PlanrCard(padding = PaddingValues(0.dp)) {
            SwitchRow("Snooze", a.snoozeEnabled, { set { copy(snoozeEnabled = it) } })
            if (a.snoozeEnabled) {
                RowLine()
                PickRow("For", minutes(a.snoozeMinutes), choose(Choosing.SNOOZE))
                RowLine()
                PickRow("How often", often(a.snoozeRepeat), choose(Choosing.OFTEN))
            }
        }

        SectionHead("Stopping")
        PlanrCard(padding = PaddingValues(0.dp)) {
            PickRow("To stop it", a.challenge.title, choose(Choosing.STOP))
            RowLine()
            SwitchRow("Show today's plan after", a.morningBrief, { set { copy(morningBrief = it) } }, detail = "Your reminders and the next alarm")
        }
        FormNote("A routine can also start when you stop this alarm. Make one in Routines, beside your alarms.")

        SectionHead("More", top = 12.dp)
        PlanrCard(padding = PaddingValues(0.dp)) { PickRow("Group", group?.name ?: "No group", choose(Choosing.GROUP)) }
        if (alarmId != 0L) {
            PlanrButton(
                "Delete alarm", { app.appScope.launch { Alarms.deleteWithUndo(app, a) }; onDone() },
                Modifier.padding(top = 24.dp), kind = ButtonKind.DANGER, icon = Glyph.DELETE, wide = true,
            )
        }
    }

    val done = { choosing = null }
    when (Choosing.entries.firstOrNull { it.name == choosing }) {
        Choosing.TIME -> TimeSheet(a.time, { set { copy(hour = it.hour, minute = it.minute) } }, done)
        Choosing.DATE -> DateSheet(next?.toLocalDate(), today, { set { copy(date = it?.toString()) } }, done, none = null, earliest = today)
        Choosing.PATTERN -> ChoiceSheet("Vibration pattern", VibrationPattern.entries.map { it.title }, a.pattern.ordinal, { set { copy(vibrationPattern = VibrationPattern.entries[it].name) } }, done)
        Choosing.SNOOZE -> Pick("Snooze for", listOf(5, 10, 15, 30), a.snoozeMinutes, ::minutes, { set { copy(snoozeMinutes = it) } }, done)
        // Without a limit comes last.
        Choosing.OFTEN -> Pick("How often you can snooze", listOf(1, 2, 3, 5, 0), a.snoozeRepeat, ::often, { set { copy(snoozeRepeat = it) } }, done)
        Choosing.STOP -> ChoiceSheet("To stop it", DismissChallenge.entries.map { it.title }, a.challenge.ordinal, { set { copy(dismissChallenge = DismissChallenge.entries[it].name) } }, done)
        Choosing.GROUP -> GroupChoice("Group", groups, a.groupId, { set { copy(groupId = it?.id) } }, done)
        null -> Unit
    }
}

/** One of [usual], or what is set now if that is something else. */
@Composable
private fun Pick(title: String, usual: List<Int>, now: Int, say: (Int) -> String, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val all = if (now in usual) usual else listOf(now) + usual
    ChoiceSheet(title, all.map(say), all.indexOf(now), { onPick(all[it]) }, onDismiss)
}

private fun minutes(n: Int) = if (n == 1) "1 minute" else "$n minutes"

private fun often(times: Int) = when (times) {
    0 -> "As often as you like"
    1 -> "Once"
    else -> "$times times"
}

// ── The sound ───────────────────────────────────────────────────────────

@Composable
private fun soundName(sound: String?): String {
    val context = LocalContext.current
    val title by produceState<String?>(null, sound) {
        value = null
        if (sound != null && sound != Alarm.SILENT) {
            value = withContext(Dispatchers.IO) { runCatching { RingtoneManager.getRingtone(context, sound.toUri())?.getTitle(context) }.getOrNull() }
        }
    }
    return when (sound) {
        null -> "The phone's alarm sound"
        Alarm.SILENT -> "None"
        else -> title ?: "Your own sound"
    }
}

/** Opens the phone's own list of sounds. */
@Composable
private fun rememberSoundPicker(sound: String?, onPick: (String?) -> Unit): () -> Unit {
    val usual = remember { RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val picked = result.data?.let { IntentCompat.getParcelableExtra(it, RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java) }
            onPick(if (picked == null) Alarm.SILENT else picked.toString().takeIf { picked != usual })
        }
    }
    return {
        val now = when (sound) {
            null -> usual
            Alarm.SILENT -> null
            else -> sound.toUri()
        }
        runCatching {
            launcher.launch(
                Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, usual)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, now)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Alarm sound"),
            )
        }.onFailure { Snack.show("This phone has no list of sounds to pick from") }
    }
}
