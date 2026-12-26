package com.exosynk.planr.ui.onboarding

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import com.exosynk.planr.alarm.rememberAlarmNeeds
import com.exosynk.planr.smart.AddForm
import com.exosynk.planr.smart.SmartAdd
import com.exosynk.planr.smart.rememberContacts
import com.exosynk.planr.today.DeviceCalendar
import com.exosynk.planr.today.rememberCalendarSwitch
import com.exosynk.planr.ui.components.AllowRow
import com.exosynk.planr.ui.components.AppIcon
import com.exosynk.planr.ui.components.ButtonKind
import com.exosynk.planr.ui.components.ButtonPair
import com.exosynk.planr.ui.components.GivingRow
import com.exosynk.planr.ui.components.HueTile
import com.exosynk.planr.ui.components.PlanrButton
import com.exosynk.planr.ui.components.PlanrCard
import com.exosynk.planr.ui.components.RowLine
import com.exosynk.planr.ui.components.SectionHead
import com.exosynk.planr.ui.components.Snack
import com.exosynk.planr.ui.components.WIDEST_CONTENT
import com.exosynk.planr.ui.settings.ThemePicker
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.Hue
import com.exosynk.planr.ui.theme.PlanrTheme

/** Whether [FirstRun] still has to be shown: once, and only on a fresh install. */
object Onboarding {
    private const val PREFS = "onboarding"
    private const val K_DONE = "done"

    fun shouldShow(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(K_DONE, false)) return false
        val info = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull() ?: return false
        // Updates from an older PLANR skip it: those people already set things up.
        val freshInstall = info.firstInstallTime == info.lastUpdateTime
        if (!freshInstall) markDone(context)
        return freshInstall
    }

    fun markDone(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean(K_DONE, true) }
}

private val STEPS = listOf("Welcome to PLANR", "Make it yours", "Allow what you want to use", "Try it")

/** What PLANR is, how it looks, what the phone has to allow, and a first thing to plan. */
@Composable
fun FirstRun(modifier: Modifier, onFinish: () -> Unit) {
    val context = LocalContext.current
    val look = PlanrTheme.look
    var step by rememberSaveable { mutableIntStateOf(0) }
    val last = step == STEPS.lastIndex
    fun finish() {
        Onboarding.markDone(context)
        onFinish()
    }
    BackHandler(enabled = step > 0) { step-- }

    val buttons = @Composable {
        val on = if (last) "Start using PLANR" else "Next"
        val go: () -> Unit = { if (last) finish() else step++ }
        Column(Modifier.padding(vertical = 12.dp)) {
            if (step == 0) PlanrButton(on, go, wide = true) else ButtonPair("Back", { step-- }, on, go)
        }
    }
    // In large text on a small screen, buttons that stay would leave little to read.
    val config = LocalConfiguration.current
    val stays = config.screenHeightDp / config.fontScale >= 480
    Column(modifier.fillMaxSize().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.weight(1f).verticalScroll(key(step) { rememberScrollState() }).widthIn(max = WIDEST_CONTENT).padding(horizontal = 16.dp)
                .semantics { paneTitle = STEPS[step] },
        ) {
            GivingRow(
                Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp),
                side = if (last) null else ({ PlanrButton("Skip", ::finish, kind = ButtonKind.TEXT) }),
            ) { Text("Step ${step + 1} of ${STEPS.size}", Modifier.padding(start = 4.dp), style = look.type.label, color = look.muted) }
            if (step == 0) Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) { AppIcon(context.packageName, 84.dp) }
            Text(
                STEPS[step], Modifier.padding(horizontal = 4.dp, vertical = 4.dp).semantics { heading() },
                style = look.type.tabTitle, color = look.text,
            )
            when (step) {
                0 -> Welcome()
                1 -> {
                    Says("You can change this any time in Settings.")
                    ThemePicker()
                }
                2 -> Allow()
                else -> TryIt(::finish)
            }
            if (!stays) buttons()
        }
        if (stays) Column(Modifier.widthIn(max = WIDEST_CONTENT).padding(horizontal = 16.dp)) { buttons() }
    }
}

@Composable
private fun Says(text: String) = Text(
    text, Modifier.padding(start = 4.dp, end = 4.dp, bottom = 16.dp), style = PlanrTheme.type.body, color = PlanrTheme.look.muted,
)

@Composable
private fun Welcome() {
    val look = PlanrTheme.look
    Says("Plan your day. Everything stays on this phone, with no internet at all.")
    PlanrCard {
        listOf(
            Triple(Glyph.TODAY to Hue.BLUE, "Today", "What is overdue, your day in order, and your calendar beside it"),
            Triple(Glyph.REMINDER to Hue.GREEN, "Reminders", "Type \"Call Mum at 9 am\" and PLANR sets it up"),
            Triple(Glyph.ALARM to Hue.ORANGE, "Alarms", "In groups, with sums to wake you up and routines that follow"),
            Triple(Glyph.NOTE to Hue.PURPLE, "Notes", "Text and checklists, linked to reminders"),
        ).forEachIndexed { i, (tile, name, what) ->
            if (i > 0) RowLine()
            GivingRow(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 6.dp),
                lead = { HueTile(tile.first, tile.second) }, gap = 14.dp,
            ) {
                Column {
                    Text(name, style = look.type.item, color = look.text)
                    Text(what, style = look.type.detail, color = look.muted)
                }
            }
        }
    }
}

@Composable
private fun Allow() {
    val needs = rememberAlarmNeeds()
    Says("You can change all of it later in Settings.")
    SectionHead("So that you don't miss anything", top = 0.dp)
    PlanrCard {
        needs.all.filter { !it.extra }.forEachIndexed { i, need ->
            if (i > 0) RowLine()
            AllowRow(need.title, need.why, need.ok, needed = false, { needs.fix(need) })
        }
    }
    SectionHead("If you like")
    PlanrCard {
        val contacts = rememberContacts()
        AllowRow("Contacts", "\"Call Mum\" then gets a button that calls her", contacts.allowed, needed = false, contacts.ask)
        RowLine()
        val calendar = rememberCalendarSwitch()
        AllowRow("Calendar", "Its events then show in Today. PLANR only reads it.", calendar.on || DeviceCalendar.hasPermission(LocalContext.current), needed = false, { calendar.turn(true) })
    }
}

@Composable
private fun TryIt(onDone: () -> Unit) {
    Says("Type what you want to plan the way you would say it.")
    AddForm(null, "Call Mum tomorrow at 9 am", onAdd = { r, contact ->
        SmartAdd.addAndSay(r, contact) { Snack.show(it) }
        onDone()
    }, onOpen = null)
    Column(Modifier.padding(top = 16.dp), Arrangement.spacedBy(2.dp)) {
        Says("More to try: \"Wake me at 6:30 on weekdays\", \"Vitamins every day at 9 pm\", \"Note: gift ideas\".")
    }
}
