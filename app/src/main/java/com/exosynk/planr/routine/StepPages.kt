package com.exosynk.planr.routine

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.AlarmGroup
import com.exosynk.planr.alarm.GroupChoice
import com.exosynk.planr.data.InstalledApp
import com.exosynk.planr.phone.Radio
import com.exosynk.planr.phone.Radios
import com.exosynk.planr.phone.WifiJoin
import com.exosynk.planr.ui.components.AppIcon
import com.exosynk.planr.ui.components.CardRows
import com.exosynk.planr.ui.components.ChoiceRow
import com.exosynk.planr.ui.components.ChoiceSheet
import com.exosynk.planr.ui.components.FormNote
import com.exosynk.planr.ui.components.GivingRow
import com.exosynk.planr.ui.components.LevelRow
import com.exosynk.planr.ui.components.NavRow
import com.exosynk.planr.ui.components.PartPage
import com.exosynk.planr.ui.components.Pic
import com.exosynk.planr.ui.components.PicNote
import com.exosynk.planr.ui.components.PlanrButton
import com.exosynk.planr.ui.components.PlanrCard
import com.exosynk.planr.ui.components.PlanrField
import com.exosynk.planr.ui.components.PlanrSheet
import com.exosynk.planr.ui.components.RowLine
import com.exosynk.planr.ui.components.SectionHead
import com.exosynk.planr.ui.components.Segmented
import com.exosynk.planr.ui.components.SwitchRow
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.PlanrTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Where the steps of a routine are chosen, and set: what takes some words on a page, the rest on a sheet.

private val CONNECTIONS = listOf(StepKind.WIFI, StepKind.JOIN, StepKind.BLUETOOTH, StepKind.DEVICE)
private val PLANNING = listOf(StepKind.PLAN, StepKind.MESSAGE, StepKind.GROUP, StepKind.APP)
private val ELSEWHERE = listOf(StepKind.COMPUTER)

@Composable
internal fun StepList(modifier: Modifier, onClose: () -> Unit, onPick: (StepKind) -> Unit) = PartPage("Add a step", onClose, modifier, first = true) {
    fun switched(radio: Radio) = if (Radios.canBySelf(PlanrApp.instance, radio)) RoutineText.BY_SELF else "With one tap from you"
    Kinds("Connections", CONNECTIONS, 8.dp, onPick) { kind ->
        when (kind) {
            StepKind.WIFI -> switched(Radio.WIFI)
            StepKind.JOIN -> "By itself, once you allow it"
            StepKind.BLUETOOTH -> switched(Radio.BLUETOOTH)
            else -> "By itself, if Bluetooth is on"
        }
    }
    Kinds("Sound and screen", StepKind.entries - CONNECTIONS.toSet() - PLANNING.toSet() - ELSEWHERE.toSet(), 16.dp, onPick, plain = true)
    Kinds("Planning", PLANNING, 16.dp, onPick)
    Kinds("Other devices", ELSEWHERE, 16.dp, onPick) { "Through ORBTR: links, apps, music, lock" }
}

@Composable
private fun Kinds(about: String, kinds: List<StepKind>, top: Dp, onPick: (StepKind) -> Unit, plain: Boolean = false, says: (StepKind) -> String? = { null }) {
    SectionHead(about, top = top)
    PlanrCard(padding = PaddingValues(0.dp)) {
        CardRows(kinds, { it.name }) { NavRow(it.icon, if (plain) null else it.hue, it.title, says(it), { onPick(it) }, close = true) }
    }
}

// ── On a page ───────────────────────────────────────────────────────────

/** The page where a step of this [kind] is set, as [old] has it. [typed] are passwords of networks that aren't saved yet. */
@Composable
internal fun StepPage(kind: String?, old: Action?, typed: Map<String, String>, modifier: Modifier, onBack: () -> Unit, onDone: (Action, password: String) -> Unit) = when (kind) {
    StepKind.JOIN.name -> JoinPage(old as? Action.JoinWifi, (old as? Action.JoinWifi)?.let { typed[it.name] }, modifier, onBack, onDone)
    StepKind.DEVICE.name -> ConnectPage(old as? Action.ConnectDevice, modifier, onBack) { onDone(it, "") }
    // From another version of PLANR.
    else -> SideEffect(onBack)
}

@Composable
private fun JoinPage(old: Action.JoinWifi?, typed: String?, modifier: Modifier, onBack: () -> Unit, onDone: (Action, password: String) -> Unit) = PartPage(StepKind.JOIN.title, onBack, modifier) {
    val app = PlanrApp.instance
    var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }
    var password by rememberSaveable { mutableStateOf(typed.orEmpty()) }
    var leaves by rememberSaveable { mutableStateOf(old?.leave ?: true) }
    // Nobody is told that something is wrong while still typing it.
    var tried by rememberSaveable { mutableStateOf(false) }
    val network = name.trim()
    val wrongName = WifiJoin.wrong(network, "")
    val wrongPassword = if (wrongName == null) WifiJoin.wrong(network, password) else null

    NetworkName(name, { name = it }, wrongName.takeIf { tried && name.isNotBlank() })
    PlanrField(
        "Password", password, { password = it }, Modifier.padding(top = 8.dp),
        placeholder = if (WifiJoin.hasPassword(app, network)) "Saved on this phone" else "Empty if it has none", error = wrongPassword.takeIf { tried },
        keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
    )
    PicNote(Glyph.LOCK, "The password stays on this phone. It is left out of backups, and AI apps never see it.")

    SectionHead("When the routine ends", top = 22.dp)
    PlanrCard(padding = PaddingValues(0.dp)) { SwitchRow("Leave this network", leaves, { leaves = it }, detail = "Your phone goes back to the Wi-Fi it knows") }

    SectionHead("The first time", top = 22.dp)
    PlanrCard(padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
        GivingRow(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }, lead = { Pic(Glyph.NOTIFICATIONS, tint = PlanrTheme.look.link) }, gap = 12.dp) {
            Words("Android asks you once", "Choose Allow, and your phone joins by itself from then on, whenever the network is near.")
        }
    }
    PicNote(Glyph.INFO, "Your phone may stay on another Wi-Fi it knows, if that one is better.")
    AddButton(old == null, enabled = name.isNotBlank(), what = "step") {
        if (wrongName == null && wrongPassword == null) onDone(Action.JoinWifi(network, leaves), password) else tried = true
    }
}

/** Android connects nothing but what plays sound for an app. */
@Composable
private fun ConnectPage(old: Action.ConnectDevice?, modifier: Modifier, onBack: () -> Unit, onDone: (Action) -> Unit) = PartPage(StepKind.DEVICE.title, onBack, modifier) {
    var address by rememberSaveable { mutableStateOf(old?.address.orEmpty()) }
    var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }
    PairedList(old?.address.orEmpty(), old?.name.orEmpty(), address, { it.plays }) { picked, called -> address = picked; name = called }
    PicNote(Glyph.TOUCH, "While Bluetooth is off, a notification asks for one tap first. The device connects after that.")
    AddButton(old == null, enabled = address.isNotEmpty(), what = "step") { onDone(Action.ConnectDevice(address, name)) }
}

// ── On a sheet ──────────────────────────────────────────────────────────

/**
 * The same on a sheet, for what needs fewer words.
 *
 * @param routine its name, which a notification begins with.
 * @param group the alarm group, once it was picked here. [onGroup] says which.
 */
@Composable
internal fun StepSheet(
    name: String?, old: Action?, routine: String, groups: List<AlarmGroup>, group: Long?, onGroup: (Long) -> Unit, onPick: (Action) -> Unit, onDismiss: () -> Unit,
) {
    fun could(radio: Radio) = Radios.canBySelf(PlanrApp.instance, radio)
    when (val kind = StepKind.entries.firstOrNull { it.name == name }) {
        StepKind.WIFI -> SwitchSheet(Radio.WIFI, old, routine, could(Radio.WIFI), onPick, onDismiss)
        StepKind.BLUETOOTH -> SwitchSheet(Radio.BLUETOOTH, old, routine, could(Radio.BLUETOOTH), onPick, onDismiss)
        StepKind.DND -> OnOrOff(kind, (old as? Action.Dnd)?.on, { onPick(Action.Dnd(it)) }, onDismiss)
        StepKind.ROTATE -> OnOrOff(kind, (old as? Action.AutoRotate)?.on, { onPick(Action.AutoRotate(it)) }, onDismiss)
        StepKind.SOUND -> ChoiceSheet(
            kind.title, RingerMode.entries.map { it.title }, (old as? Action.Ringer)?.mode?.ordinal ?: -1, { onPick(Action.Ringer(RingerMode.entries[it])) }, onDismiss,
        )
        StepKind.VOLUME -> LevelSheet(kind, "Volume", (old as? Action.MediaVolume)?.percent ?: 30, { onPick(Action.MediaVolume(it)) }, onDismiss)
        StepKind.BRIGHTNESS -> LevelSheet(kind, "Brightness", (old as? Action.Brightness)?.percent ?: 50, { onPick(Action.Brightness(it)) }, onDismiss)
        StepKind.MESSAGE -> MessageSheet((old as? Action.Notify)?.text.orEmpty(), { onPick(Action.Notify(it)) }, onDismiss)
        StepKind.APP -> AppSheet((old as? Action.OpenApp)?.packageName, { onPick(Action.OpenApp(it)) }, onDismiss)
        StepKind.COMPUTER -> ComputerSheet(old as? Action.OnDevice, onPick, onDismiss)
        StepKind.GROUP -> if (group == null) {
            GroupChoice(kind.title, groups, (old as? Action.AlarmGroupSwitch)?.groupId, { if (it != null) onGroup(it.id) }, onDismiss, none = null)
        } else {
            val now = (old as? Action.AlarmGroupSwitch)?.takeIf { it.groupId == group }?.let { if (it.on) 0 else 1 } ?: -1
            ChoiceSheet("${groups.firstOrNull { it.id == group }?.name ?: "New"} alarms", listOf("Turn on", "Turn off"), now, { onPick(Action.AlarmGroupSwitch(group, it == 0)) }, onDismiss)
        }
        StepKind.JOIN, StepKind.DEVICE, StepKind.PLAN, null -> SideEffect(onDismiss)
    }
}

/**
 * Wi-Fi or Bluetooth on or off.
 *
 * @param routine its name, for the notification that is shown as an example.
 * @param couldBySelf whether there is a choice at all.
 */
@Composable
internal fun SwitchSheet(radio: Radio, now: Action?, routine: String, couldBySelf: Boolean, onPick: (Action) -> Unit, onDismiss: () -> Unit) =
    PlanrSheet((if (radio == Radio.WIFI) StepKind.WIFI else StepKind.BLUETOOTH).title, onDismiss) { close ->
        var on by rememberSaveable { mutableStateOf((now as? Action.Wifi)?.on ?: (now as? Action.Bluetooth)?.on ?: true) }
        var alone by rememberSaveable { mutableStateOf(couldBySelf && ((now as? Action.Wifi)?.bySelf ?: (now as? Action.Bluetooth)?.bySelf ?: true)) }
        val oneTap = "Works on every phone. Android opens its own ${radio.title} switch."
        Segmented(listOf("On", "Off"), if (on) 0 else 1, { on = it == 0 }, Modifier.padding(top = 4.dp), role = Role.RadioButton)
        SectionHead("How it switches", top = 18.dp)
        PlanrCard(Modifier.selectableGroup()) {
            if (couldBySelf) {
                PickOne(RoutineText.ONE_TAP, oneTap, !alone) { alone = false }
            } else {
                Column(Modifier.semantics(mergeDescendants = true) { }.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 12.dp)) { Words(RoutineText.ONE_TAP, oneTap) }
            }
            Sample(routine.ifBlank { "Your routine" }, RoutineText.tapTo(radio, on, emptyList()), Modifier.padding(start = if (couldBySelf) 54.dp else 16.dp, end = 16.dp, bottom = 14.dp))
            if (couldBySelf) {
                RowLine()
                PickOne(RoutineText.BY_SELF, "This phone lets PLANR switch it without a tap.", alone) { alone = true }
            }
        }
        if (!couldBySelf) {
            val since = if (radio == Radio.WIFI) "Android 10" else "Android 13"
            PicNote(Glyph.INFO, "$since and newer keep this switch away from normal apps, PLANR included.")
        }
        PlanrButton("Done", { close { onPick(if (radio == Radio.WIFI) Action.Wifi(on, alone) else Action.Bluetooth(on, alone)) } }, Modifier.padding(top = 18.dp), wide = true)
    }

/** What a notification that asks for a tap looks like. */
@Composable
private fun Sample(title: String, text: String, modifier: Modifier) {
    val look = PlanrTheme.look
    GivingRow(
        modifier.fillMaxWidth().background(look.track, RoundedCornerShape(16.dp)).semantics(mergeDescendants = true) { }.padding(horizontal = 12.dp, vertical = 10.dp),
        lead = { Pic(Glyph.NOTIFICATIONS, size = 22.dp, tint = look.text) }, gap = 10.dp,
    ) { Words(title, text) }
}

@Composable
private fun OnOrOff(kind: StepKind, now: Boolean?, onPick: (Boolean) -> Unit, onDismiss: () -> Unit) =
    ChoiceSheet(kind.title, listOf("On", "Off"), now?.let { if (it) 0 else 1 } ?: -1, { onPick(it == 0) }, onDismiss)

@Composable
private fun LevelSheet(kind: StepKind, label: String, percent: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) = PlanrSheet(kind.title, onDismiss) { close ->
    var now by rememberSaveable { mutableIntStateOf(percent) }
    PlanrCard(padding = PaddingValues(0.dp)) { LevelRow(label, now, { now = it }) }
    PlanrButton("Set $now%", { close { onPick(now) } }, Modifier.padding(top = 16.dp), wide = true)
}

@Composable
private fun MessageSheet(text: String, onPick: (String) -> Unit, onDismiss: () -> Unit) = PlanrSheet(StepKind.MESSAGE.title, onDismiss) { close ->
    var now by rememberSaveable { mutableStateOf(text) }
    FormNote("It comes as a notification.")
    PlanrField("Message", now, { now = it.take(200) }, placeholder = "Pack your bag")
    PlanrButton("Done", { close { onPick(now.trim()) } }, Modifier.padding(top = 16.dp), wide = true, enabled = now.isNotBlank())
}

@Composable
private fun AppSheet(selected: String?, onPick: (String) -> Unit, onDismiss: () -> Unit) = PlanrSheet(StepKind.APP.title, onDismiss) { close ->
    val apps by produceState<List<InstalledApp>?>(null) {
        value = withContext(Dispatchers.IO) { PlanrApp.instance.apps.launchableApps(forceRefresh = true) }
    }
    var query by rememberSaveable { mutableStateOf("") }
    PlanrField("Search apps", query, { query = it }, Modifier.padding(top = 4.dp))
    val found = apps?.filter { it.label.contains(query.trim(), ignoreCase = true) }
    if (found?.isEmpty() == true) FormNote("No app is called \"${query.trim()}\"")
    LazyColumn(Modifier.padding(top = 8.dp).heightIn(max = 420.dp).selectableGroup()) {
        items(found.orEmpty(), { it.packageName }) { app ->
            ChoiceRow(app.label, app.packageName == selected, pic = { AppIcon(app.packageName, 36.dp) }) { close { onPick(app.packageName) } }
        }
    }
}

/** What ORBTR does on the paired computer. A link or an app name is asked for on the same sheet. */
@Composable
private fun ComputerSheet(old: Action.OnDevice?, onPick: (Action) -> Unit, onDismiss: () -> Unit) = PlanrSheet(StepKind.COMPUTER.title, onDismiss) { close ->
    var chosen by rememberSaveable { mutableStateOf(old?.command?.takeIf { it.asks != null }?.name) }
    var value by rememberSaveable { mutableStateOf(old?.value.orEmpty()) }
    val asking = DeviceCommand.entries.firstOrNull { it.name == chosen }
    if (asking == null) {
        FormNote("ORBTR runs it on the computer paired with this phone.")
        Column(Modifier.padding(top = 4.dp).selectableGroup()) {
            DeviceCommand.entries.forEach { c ->
                ChoiceRow(c.title, c == old?.command) {
                    if (c.asks == null) close { onPick(Action.OnDevice(c)) } else { chosen = c.name; if (c != old?.command) value = "" }
                }
            }
        }
    } else {
        val link = asking == DeviceCommand.OPEN_LINK
        val ok = if (link) DeviceCommand.isLink(value) else value.isNotBlank()
        FormNote(if (link) "It opens in the computer's browser." else "As it is called on the computer, like Spotify.")
        PlanrField(
            asking.asks.orEmpty(), value, { value = it.take(500) },
            placeholder = if (link) "https://" else "Spotify",
            error = if (link && value.isNotBlank() && !ok) "Begin it with https://" else null,
            keyboard = if (link) KeyboardOptions(keyboardType = KeyboardType.Uri) else KeyboardOptions(capitalization = KeyboardCapitalization.Words),
        )
        PlanrButton("Done", { close { onPick(Action.OnDevice(asking, value.trim())) } }, Modifier.padding(top = 16.dp), wide = true, enabled = ok)
    }
}
