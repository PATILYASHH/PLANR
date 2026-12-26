package com.exosynk.planr.ui.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.exosynk.planr.alarm.AlarmService
import com.exosynk.planr.alarm.notificationSettings
import com.exosynk.planr.alarm.rememberAlarmNeeds
import com.exosynk.planr.ui.components.AllowRow
import com.exosynk.planr.ui.components.NavRow
import com.exosynk.planr.ui.components.PlanrCard
import com.exosynk.planr.ui.components.PlanrPage
import com.exosynk.planr.ui.components.RowLine
import com.exosynk.planr.ui.components.SectionHead
import com.exosynk.planr.ui.components.Snack
import com.exosynk.planr.ui.components.openSettings
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.Hue
import com.exosynk.planr.ui.theme.PlanrTheme

/** Whether reminders and alarms can reach the person, what to do if not, and a way to try it. */
@Composable
fun NotificationsPage(modifier: Modifier, onBack: () -> Unit) = PlanrPage("Notifications", onBack, modifier) {
    val context = LocalContext.current
    val look = PlanrTheme.look
    val needs = rememberAlarmNeeds()

    SectionHead("What PLANR needs", top = 8.dp)
    PlanrCard {
        needs.all.forEachIndexed { i, need ->
            if (i > 0) RowLine()
            AllowRow(need.title, need.why, need.ok, needed = !need.extra, { needs.fix(need) })
        }
    }
    if (needs.missing.isEmpty()) {
        Text("Your reminders and alarms can reach you.", Modifier.padding(start = 4.dp, end = 4.dp, top = 10.dp), style = look.type.detail, color = look.muted)
    }

    SectionHead("Sound")
    PlanrCard {
        NavRow(Glyph.ALARM, Hue.ORANGE, "Ring a test alarm", "In 10 seconds, so there is time to lock the phone", {
            AlarmService.scheduleTest(context)
            Snack.show("Test alarm in 10 seconds. Lock your phone now.")
        })
        RowLine()
        NavRow(
            Glyph.VOLUME, Hue.BLUE, "Sounds and kinds", "Change or turn off each kind in the phone's settings",
            { context.openSettings(notificationSettings(context)) }, end = Glyph.OPEN_IN_NEW,
        )
    }
}
