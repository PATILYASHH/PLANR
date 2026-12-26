package com.exosynk.planr.ui.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.data.AutoBackup
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.ui.components.ButtonPair
import com.exosynk.planr.ui.components.PlanrCard
import com.exosynk.planr.ui.components.Snack
import com.exosynk.planr.ui.theme.PlanrTheme
import kotlinx.coroutines.launch
import java.time.LocalDateTime

/**
 * Another phone saved newer data to the folder both back up to. PLANR stops saving there until
 * this is answered, so neither phone's data is replaced unseen. Shows nothing when there is none.
 */
@Composable
internal fun NewerData(now: LocalDateTime, modifier: Modifier = Modifier) {
    val from = AutoBackup.remote.collectAsState().value ?: return
    val app = PlanrApp.instance
    val look = PlanrTheme.look
    val saved = TimeText.of(LocalContext.current).at(ReminderTime.toLocal(from.exportedAt), false, now, inSentence = true)
    PlanrCard(modifier, padding = PaddingValues(16.dp)) {
        Text("Newer data from ${from.deviceName}", Modifier.semantics { heading() }, style = look.type.cardTitle, color = look.text)
        Text(
            "Saved $saved." + if (from.localChangesPending) " This phone also has changes that aren't in it; using it here replaces them." else "",
            Modifier.padding(top = 2.dp, bottom = 14.dp), style = look.type.body, color = look.text,
        )
        ButtonPair(
            "Keep this phone's", { app.appScope.launch { AutoBackup.keepMine(app); Snack.show("Kept this phone's data") } },
            "Use it here", { app.appScope.launch { Snack.show(AutoBackup.acceptRemote(app) ?: "This phone now has the data from ${from.deviceName}") } },
        )
    }
}
