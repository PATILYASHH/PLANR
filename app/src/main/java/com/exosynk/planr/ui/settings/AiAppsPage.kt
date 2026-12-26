package com.exosynk.planr.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.rememberAlarmNeeds
import com.exosynk.planr.connect.AiChoices
import com.exosynk.planr.connect.AiKind
import com.exosynk.planr.connect.Conectr
import com.exosynk.planr.connect.PlanrAi
import com.exosynk.planr.connect.SuggestionsSheet
import com.exosynk.planr.engine.Notifier
import com.exosynk.planr.ui.components.AllowRow
import com.exosynk.planr.ui.components.ButtonKind
import com.exosynk.planr.ui.components.ChoiceRow
import com.exosynk.planr.ui.components.FormNote
import com.exosynk.planr.ui.components.GivingRow
import com.exosynk.planr.ui.components.HueTile
import com.exosynk.planr.ui.components.PicNote
import com.exosynk.planr.ui.components.PickRow
import com.exosynk.planr.ui.components.PlanrButton
import com.exosynk.planr.ui.components.PlanrCard
import com.exosynk.planr.ui.components.PlanrPage
import com.exosynk.planr.ui.components.PlanrSheet
import com.exosynk.planr.ui.components.RowLine
import com.exosynk.planr.ui.components.SectionHead
import com.exosynk.planr.ui.components.SwitchRow
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.Hue
import com.exosynk.planr.ui.theme.PlanrTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private const val ASK = "Ask me first"
private const val WITHOUT = "Without asking"

/** Whether AI apps may use PLANR through CONECTR, what they may change without asking, and what they can see. */
@Composable
fun AiAppsPage(modifier: Modifier, onBack: () -> Unit) = PlanrPage("AI apps", onBack, modifier) {
    val app = PlanrApp.instance
    val conectr = conectrNow()
    val stored by PlanrAi.on.collectAsState()
    val on = stored ?: PlanrAi.isOn(app)
    val known by PlanrAi.choices.collectAsState()
    val chosen = known ?: PlanrAi.choices(app)
    // What is on can be turned off, also without CONECTR.
    val can = conectr == Conectr.Status.OK || on
    LaunchedEffect(on) { if (on) app.appScope.launch { runCatching { PlanrAi.onOpen(app) } } }
    fun choose(how: AiChoices.() -> AiChoices) = app.appScope.launch(Dispatchers.IO) { runCatching { PlanrAi.choose(app, how) } }

    if (!can) CompanionCard(conectr)
    PlanrCard(Modifier.padding(top = if (can) 8.dp else 12.dp)) {
        SwitchRow(
            "Let AI apps use PLANR", on, { yes -> app.appScope.launch(Dispatchers.IO) { runCatching { PlanrAi.setOn(app, yes) } } },
            detail = "Through CONECTR, with the app you sign in to", enabled = can,
        )
        if (on) Waiting()
    }
    if (can && !on) FormNote("Nothing is shared while this is off. You can set what they may change and see before you turn it on.")

    MayChange(chosen, can, remember(conectr) { !can || Conectr.isGenuine(app) }) { kind, without -> choose { copy(without = if (without) this.without + kind else this.without - kind) } }

    SectionHead("What they can see", top = 18.dp)
    PlanrCard {
        SwitchRow("Reminders and notes", chosen.reminders, { yes -> choose { copy(reminders = yes) } }, enabled = can)
        RowLine()
        SwitchRow("Alarms and routines", chosen.alarms, { yes -> choose { copy(alarms = yes) } }, enabled = can)
        RowLine()
        SwitchRow("Names of places, networks and devices", chosen.names, { yes -> choose { copy(names = yes) } }, detail = "NFC tags too, so they can use them in a routine", enabled = can)
    }
}

/** What waits for an answer, if anything does. */
@Composable
private fun Waiting() {
    val waiting by PlanrAi.suggestions.collectAsState()
    var reviewing by rememberSaveable { mutableStateOf(false) }
    if (waiting.isNotEmpty()) {
        val look = PlanrTheme.look
        RowLine()
        GivingRow(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp), gap = 10.dp,
            side = { PlanrButton("Review", { reviewing = true }, kind = ButtonKind.TONAL, name = "Review AI suggestions") },
        ) { Text(suggestionsWaiting(waiting.size), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = look.type.item, color = look.text) }
    }
    if (reviewing) SuggestionsSheet { reviewing = false }
}

internal fun suggestionsWaiting(count: Int) = when (count) {
    0 -> "No suggestions are waiting"
    1 -> "1 suggestion is waiting"
    else -> "$count suggestions are waiting"
}

/** @param genuine it is the CONECTR of ExoSynk Labs: only that one gets something done without asking. */
@Composable
private fun MayChange(chosen: AiChoices, can: Boolean, genuine: Boolean, onChoose: (AiKind, Boolean) -> Unit) {
    val context = LocalContext.current
    val without = if (genuine) chosen.without else emptySet()
    val needs = rememberAlarmNeeds()
    var choosing by rememberSaveable { mutableStateOf<AiKind?>(null) }

    SectionHead("What they may change", top = 18.dp)
    PlanrCard {
        AiKind.entries.forEachIndexed { i, kind ->
            if (i > 0) RowLine()
            val (icon, hue) = kind.look
            PickRow(kind.title, if (kind in without) WITHOUT else ASK, { choosing = kind }, enabled = can && genuine, lead = { HueTile(icon, hue) })
        }
        // Otherwise nobody would learn of it.
        if (can && without.isNotEmpty() && !Notifier.canPost(context)) {
            RowLine()
            AllowRow("Notifications", "They tell you what was changed without asking.", allowed = false, needed = false, { needs.fix(needs.notifications) }, mark = false)
        }
    }
    PicNote(
        Glyph.INFO,
        if (genuine) "Tap one to let it happen without asking. Deleting something always asks you."
        else "This CONECTR isn't the one from ExoSynk Labs, so PLANR always asks you first.",
    )
    choosing?.let { kind ->
        PlanrSheet(kind.title, { choosing = null }) { close ->
            Column(Modifier.selectableGroup()) {
                ChoiceRow(ASK, kind !in without, "You accept or reject each suggestion") { close { onChoose(kind, false) } }
                val still = if (kind == AiKind.ROUTINES) "Deleting still asks, and so does a step on your computer." else "Deleting still asks."
                ChoiceRow(WITHOUT, kind in without, "It happens by itself, and a notification tells you. $still") { close { onChoose(kind, true) } }
            }
        }
    }
}

private val AiKind.look: Pair<Glyph, Hue>
    get() = when (this) {
        AiKind.REMINDERS -> Glyph.REMINDER to Hue.BLUE
        AiKind.ALARMS -> Glyph.ALARM to Hue.ORANGE
        AiKind.ROUTINES -> Glyph.ROUTINE to Hue.GREEN
        AiKind.NOTES -> Glyph.NOTE to Hue.PURPLE
    }
