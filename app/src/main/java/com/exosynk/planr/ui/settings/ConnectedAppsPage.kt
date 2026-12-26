package com.exosynk.planr.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.connect.Conectr
import com.exosynk.planr.connect.PlanrAi
import com.exosynk.planr.connect.SuggestionsSheet
import com.exosynk.planr.connect.XpencDues
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.ui.components.ButtonKind
import com.exosynk.planr.ui.components.GivingRow
import com.exosynk.planr.ui.components.HueTile
import com.exosynk.planr.ui.components.PlanrButton
import com.exosynk.planr.ui.components.PlanrCard
import com.exosynk.planr.ui.components.PlanrPage
import com.exosynk.planr.ui.components.RowLine
import com.exosynk.planr.ui.components.SwitchRow
import com.exosynk.planr.ui.components.rememberNow
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.Hue
import com.exosynk.planr.ui.theme.PlanrTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDateTime

/** CONECTR, the one ExoSynk app that goes online, and what it may pass on: XPENC's dues, and what AI apps suggest. */
@Composable
fun ConnectedAppsPage(modifier: Modifier, onBack: () -> Unit, clock: () -> LocalDateTime = LocalDateTime::now) = PlanrPage("Connected apps", onBack, modifier) {
    val context = LocalContext.current
    var conectr by remember { mutableStateOf(Conectr.status(context)) }
    // It may have been installed or updated meanwhile.
    LifecycleResumeEffect(Unit) {
        conectr = Conectr.status(context)
        onPauseOrDispose { }
    }
    val ready = conectr == Conectr.Status.OK
    Companion(conectr)
    Dues(ready, rememberNow(clock))
    Ai(ready)
}

@Composable
private fun Companion(status: Conectr.Status) {
    val context = LocalContext.current
    val look = PlanrTheme.look
    val ready = status == Conectr.Status.OK
    PlanrCard(Modifier.padding(top = 8.dp), padding = PaddingValues(16.dp)) {
        GivingRow(Modifier.fillMaxWidth(), lead = { HueTile(Glyph.LINK, Hue.GREEN) }, gap = 14.dp) {
            Column {
                Text("CONECTR", Modifier.semantics { heading() }, style = look.type.cardTitle, color = look.text)
                Text(
                    when (status) {
                        Conectr.Status.OK -> "Installed and ready"
                        Conectr.Status.NOT_INSTALLED -> "Not installed on this phone"
                        else -> "Installed, but too old to share with PLANR. Update it."
                    },
                    style = look.type.detail, color = if (ready) look.muted else look.danger,
                )
            }
        }
        Text(
            "PLANR never goes online. CONECTR does that for it, and passes on what you turn on below, right here on your phone.",
            Modifier.padding(top = 12.dp, bottom = 14.dp), style = look.type.body, color = look.text,
        )
        PlanrButton(
            if (status == Conectr.Status.NOT_INSTALLED) "Get CONECTR" else "Open CONECTR", { Conectr.open(context) },
            kind = if (ready) ButtonKind.TONAL else ButtonKind.FILL, icon = Glyph.OPEN_IN_NEW,
        )
    }
}

/** What a switch lets through, and below it how that is going. */
@Composable
private fun Shared(
    name: String, what: String, on: Boolean, ready: Boolean, onChange: (Boolean) -> Unit, icon: Glyph, hue: Hue,
    more: (@Composable ColumnScope.() -> Unit)?,
) = PlanrCard(Modifier.padding(top = 12.dp)) {
    // What is on can be turned off, also without CONECTR.
    val can = ready || on
    SwitchRow(name, on, onChange, detail = if (can) what else "Needs CONECTR. $what", enabled = can, lead = { HueTile(icon, hue) })
    if (more != null) {
        RowLine()
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), content = more)
    }
}

@Composable
private fun Dues(ready: Boolean, now: LocalDateTime) {
    val app = PlanrApp.instance
    val look = PlanrTheme.look
    val settings by app.settings.state.collectAsState()
    val on = settings.xpencDues
    remember { XpencDues.current(app) }
    val dues by XpencDues.state.collectAsState()
    var syncing by remember { mutableStateOf(false) }

    fun sync() {
        if (syncing) return
        syncing = true
        app.appScope.launch {
            runCatching { XpencDues.sync(app) }
            syncing = false
        }
    }
    LaunchedEffect(ready) { if (ready && on) sync() }

    Shared(
        "XPENC dues as reminders", "Bills, card bills and money lent or borrowed come into a list called XPENC, with names, amounts and dates only",
        on, ready,
        { yes ->
            app.settings.edit { it.copy(xpencDues = yes) }
            if (yes) {
                XpencDues.watch(app)
                sync()
            } else {
                app.appScope.launch { XpencDues.clear(app) }
            }
        },
        Glyph.WALLET, Hue.TEAL,
        more = if (!on || !ready) null else ({
            Text(howDuesAre(dues, now), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = look.type.body, color = look.text)
            PlanrButton(if (syncing) "Syncing…" else "Sync now", ::sync, Modifier.padding(vertical = 10.dp), kind = ButtonKind.TONAL, icon = Glyph.SYNC, enabled = !syncing)
            Text(
                "A paid bill moves to its next date, and a cleared due goes. Ticking one off here doesn't pay it in XPENC.",
                style = look.type.detail, color = look.muted,
            )
        }),
    )
}

@Composable
private fun howDuesAre(dues: XpencDues.State, now: LocalDateTime): String {
    val t = TimeText.of(LocalContext.current)
    fun at(ms: Long) = t.at(ReminderTime.toLocal(ms), false, now, inSentence = true)
    return when {
        dues.status == Conectr.Status.REFUSED -> "CONECTR didn't recognise this PLANR, so it shared nothing."
        dues.status != null && dues.status != Conectr.Status.OK -> "Couldn't reach CONECTR. Your XPENC reminders stay as they were."
        dues.syncedAt == 0L -> "Nothing brought in yet."
        !dues.xpencSharing -> "Waiting for XPENC. In XPENC, turn on Settings → Notifications → Send dues to PLANR, then open XPENC once."
        else -> (if (dues.count == 1) "1 due" else "${dues.count} dues") + ", brought in ${at(dues.syncedAt)}." +
            // XPENC only sends while it is open.
            if (dues.sentAt > 0) " XPENC last sent them ${at(dues.sentAt)}. Opening XPENC sends them again." else ""
    }
}

@Composable
private fun Ai(ready: Boolean) {
    val app = PlanrApp.instance
    val look = PlanrTheme.look
    val stored by PlanrAi.on.collectAsState()
    val on = stored ?: PlanrAi.isOn(app)
    val waiting by PlanrAi.suggestions.collectAsState()
    var reviewing by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(on) { if (on) app.appScope.launch { runCatching { PlanrAi.onOpen(app) } } }

    Shared(
        "Share with AI through CONECTR",
        "AI apps you connect there, like Claude or ChatGPT, can read your lists, reminders and notes, and suggest new ones. Nothing changes until you accept it.",
        on, ready, { yes -> app.appScope.launch(Dispatchers.IO) { runCatching { PlanrAi.setOn(app, yes) } } },
        Glyph.SPARKLE, Hue.PURPLE,
        more = if (!on) null else ({
            GivingRow(
                Modifier.fillMaxWidth(), gap = 10.dp,
                side = if (waiting.isEmpty()) null else ({ PlanrButton("Review", { reviewing = true }, kind = ButtonKind.TONAL, name = "Review AI suggestions") }),
            ) {
                Text(
                    when (waiting.size) {
                        0 -> "No suggestions are waiting"
                        1 -> "1 suggestion is waiting"
                        else -> "${waiting.size} suggestions are waiting"
                    },
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = look.type.item, color = look.text,
                )
            }
        }),
    )
    if (reviewing) SuggestionsSheet { reviewing = false }
}
