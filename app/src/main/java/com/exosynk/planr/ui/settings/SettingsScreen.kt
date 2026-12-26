package com.exosynk.planr.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.HELD_BACK
import com.exosynk.planr.alarm.rememberAlarmNeeds
import com.exosynk.planr.data.AutoBackup
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.today.rememberCalendarSwitch
import com.exosynk.planr.ui.components.HueTile
import com.exosynk.planr.ui.components.NavRow
import com.exosynk.planr.ui.components.PlanrCard
import com.exosynk.planr.ui.components.PlanrPage
import com.exosynk.planr.ui.components.RowLine
import com.exosynk.planr.ui.components.SectionHead
import com.exosynk.planr.ui.components.SwitchRow
import com.exosynk.planr.ui.components.rememberNow
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.Hue
import java.time.LocalDateTime

/** The theme, and a row for everything else that says how it is set. */
@Composable
fun SettingsScreen(modifier: Modifier, open: (String) -> Unit, onBack: () -> Unit, clock: () -> LocalDateTime = LocalDateTime::now) =
    PlanrPage("Settings", onBack, modifier) {
        SectionHead("Theme", top = 8.dp)
        ThemePicker()

        SectionHead("Planning")
        PlanrCard {
            NavRow(Glyph.NOTIFICATIONS, Hue.ORANGE, "Notifications", notificationsNow(), { open("notifications") })
            RowLine()
            val calendar = rememberCalendarSwitch(refused = "PLANR isn't allowed to read your calendar")
            SwitchRow(
                "Phone calendar", calendar.on, calendar.turn, detail = "Show its events in Today",
                lead = { HueTile(Glyph.EVENT, Hue.PURPLE) },
            )
        }

        SectionHead("Your data")
        PlanrCard {
            NavRow(Glyph.BACKUP, Hue.BLUE, "Backup & sync", backupNow(rememberNow(clock)), { open("backup") })
            RowLine()
            NavRow(Glyph.LINK, Hue.GREEN, "Connected apps", "AI suggestions and dues", { open("connected") })
            RowLine()
            NavRow(Glyph.INFO, null, "About PLANR", "Version, licences, contact", { open("about") })
        }
    }

@Composable
private fun notificationsNow(): String {
    val needs = rememberAlarmNeeds()
    return when {
        needs.missing.isEmpty() -> "Allowed"
        !needs.notifications.ok -> "Off, so reminders and alarms stay out of sight"
        else -> HELD_BACK
    }
}

@Composable
private fun backupNow(now: LocalDateTime): String {
    val settings by PlanrApp.instance.settings.state.collectAsState()
    val past = rememberBackups()
    return when {
        settings.autoBackupFolder == null -> "Keep a copy of everything you plan"
        past.error != null -> "The last backup didn't work"
        else -> lastSaved(past, now)
    }
}

/** Follows the backups while it is on screen: PLANR makes them in the background. */
@Composable
internal fun rememberBackups(): AutoBackup.Past {
    val context = LocalContext.current
    val past by remember { AutoBackup.follow(context) }.collectAsState(remember { AutoBackup.past(context) })
    return past
}

@Composable
internal fun lastSaved(past: AutoBackup.Past, now: LocalDateTime): String =
    if (past.lastWriteAt == 0L) "Nothing saved yet"
    else "Last saved " + TimeText.of(LocalContext.current).at(ReminderTime.toLocal(past.lastWriteAt), false, now, inSentence = true)
