package com.exosynk.planr.routine

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.alarm.said
import com.exosynk.planr.connect.PlaceNews
import com.exosynk.planr.phone.PairedDevices
import com.exosynk.planr.phone.Radio
import com.exosynk.planr.phone.WifiJoin
import com.exosynk.planr.time.EVERY_DAY
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.ui.components.AllowRow
import com.exosynk.planr.ui.components.ButtonKind
import com.exosynk.planr.ui.components.CardRows
import com.exosynk.planr.ui.components.ChoiceSheet
import com.exosynk.planr.ui.components.DaysRow
import com.exosynk.planr.ui.components.EmptyCard
import com.exosynk.planr.ui.components.FormNote
import com.exosynk.planr.ui.components.NavRow
import com.exosynk.planr.ui.components.PartPage
import com.exosynk.planr.ui.components.PicNote
import com.exosynk.planr.ui.components.PickRow
import com.exosynk.planr.ui.components.PlanrButton
import com.exosynk.planr.ui.components.PlanrCard
import com.exosynk.planr.ui.components.PlanrField
import com.exosynk.planr.ui.components.RowLine
import com.exosynk.planr.ui.components.SectionHead
import com.exosynk.planr.ui.components.Segmented
import com.exosynk.planr.ui.components.SliderRow
import com.exosynk.planr.ui.components.SwitchRow
import com.exosynk.planr.ui.components.TimeSheet
import com.exosynk.planr.ui.components.openSettings
import com.exosynk.planr.ui.theme.Glyph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalTime

// Where the conditions of a routine are chosen. Each page keeps what is chosen on it to itself until
// its button is pressed, so that Back always means: as it was.

/** What there is to choose from. [others]: there are conditions already. */
@Composable
internal fun ConditionList(others: Boolean, modifier: Modifier, onClose: () -> Unit, onPick: (ConditionKind) -> Unit) = PartPage("Add a condition", onClose, modifier, first = true) {
    val t = TimeText.of(LocalContext.current)
    ConditionKind.entries.groupBy { it.about }.entries.forEachIndexed { i, (about, kinds) ->
        SectionHead(about, top = if (i == 0) 8.dp else 16.dp)
        PlanrCard(padding = PaddingValues(0.dp)) {
            CardRows(kinds, { it.name }) { kind ->
                val says = when (kind) {
                    ConditionKind.TIME -> "At ${t.time(22 * 60)}, or from ${t.time(18 * 60)} to ${t.time(23 * 60)}"
                    ConditionKind.ALARM -> "Any alarm, or one you choose"
                    ConditionKind.PLACE, ConditionKind.NETWORK -> "Uses ExoMaps and CONECTR"
                    ConditionKind.DEVICE -> "Car, headphones or watch"
                    ConditionKind.CHARGER -> "Plugged in, or not"
                    ConditionKind.TAG -> "In ORBTR, any tag or one you choose"
                    ConditionKind.HAND -> if (others) "With its button only, instead of the other conditions" else "With its button, whenever you like"
                }
                NavRow(kind.icon, kind.hue, kind.title, says, { onPick(kind) }, close = true)
            }
        }
    }
}

/** The page where a condition of this [kind] is set, as [old] has it. */
@Composable
internal fun ConditionPage(kind: String?, old: Trigger?, modifier: Modifier, onBack: () -> Unit, onDone: (Trigger) -> Unit) = when (kind) {
    ConditionKind.TIME.name -> TimePage(old as? Trigger.Time, modifier, onBack, onDone)
    ConditionKind.PLACE.name -> PlacePage(old as? Trigger.Place, modifier, onBack, onDone)
    ConditionKind.DEVICE.name -> DevicePage(old as? Trigger.Bluetooth, modifier, onBack, onDone)
    ConditionKind.NETWORK.name -> NetworkPage(old as? Trigger.Wifi, modifier, onBack, onDone)
    // From another version of PLANR.
    else -> SideEffect(onBack)
}

/** The same for the kinds with only a few choices, which come on a sheet. */
@Composable
internal fun ConditionSheet(kind: String?, old: Trigger?, alarms: List<Alarm>, t: TimeText, onPick: (Trigger) -> Unit, onDismiss: () -> Unit) = when (kind) {
    ConditionKind.ALARM.name -> {
        val ids = listOf(null) + alarms.map { it.id }
        val now = if (old is Trigger.AlarmDismissed) ids.indexOf(old.alarmId) else -1
        ChoiceSheet(ConditionKind.ALARM.title, listOf("Any alarm") + alarms.map { it.said(t) }, now, { onPick(Trigger.AlarmDismissed(ids[it])) }, onDismiss)
    }
    ConditionKind.CHARGER.name -> {
        val now = if (old is Trigger.Power) (if (old.plugged) 0 else 1) else -1
        ChoiceSheet(ConditionKind.CHARGER.title, listOf("Plugged in", "Not plugged in"), now, { onPick(Trigger.Power(it == 0)) }, onDismiss)
    }
    ConditionKind.TAG.name -> TagSheet(old as? Trigger.TagTapped, onPick, onDismiss)
    else -> SideEffect(onDismiss)
}

// ── Time and days ───────────────────────────────────────────────────────

@Composable
private fun TimePage(old: Trigger.Time?, modifier: Modifier, onBack: () -> Unit, onDone: (Trigger) -> Unit) = PartPage(ConditionKind.TIME.title, onBack, modifier) {
    val t = TimeText.of(LocalContext.current)
    val first = remember { old?.takeIf { !it.allDay } ?: Trigger.Time(7 * 60, days = old?.days ?: EVERY_DAY) }
    var start by rememberSaveable { mutableIntStateOf(first.start) }
    var end by rememberSaveable { mutableIntStateOf(first.end) }
    var days by rememberSaveable { mutableIntStateOf(first.days) }
    // The hours stay as they were, in case it is only a try.
    var allDay by rememberSaveable { mutableStateOf(old?.allDay == true) }
    var ends by rememberSaveable { mutableStateOf(first.lasts) }
    // The time that is being picked: when it starts, or when it ends.
    var picking by rememberSaveable { mutableStateOf<Boolean?>(null) }
    // Why something that was tapped didn't happen.
    var refused by rememberSaveable { mutableStateOf<String?>(null) }
    fun set(how: () -> Unit) { refused = null; how() }

    PlanrCard(Modifier.padding(top = 8.dp), padding = PaddingValues(0.dp)) {
        SwitchRow("All day", allDay, { set { allDay = it } }, detail = "Only the days count")
        RowLine()
        if (!allDay) {
            PickRow(if (ends) "From" else "At", t.time(start), { picking = true })
            RowLine()
            SwitchRow("Ends at a set time", ends, { on -> set { ends = on; if (on && (end == Trigger.NO_END || end == start)) end = (start + 8 * 60) % DAY } })
            RowLine()
            if (ends) {
                PickRow("Until", t.time(end), { picking = false })
                RowLine()
            }
        }
        DaysRow("Days", days) { if (it != 0) set { days = it } else refused = "It needs at least one day." }
    }
    val always = allDay && days == EVERY_DAY
    val warning = if (always) "That is always, so it would never start or end. Choose the days." else refused
    if (warning != null) FormNote(warning, warn = true)
    else PicNote(Glyph.SCHEDULE, if (allDay || ends) "Runs during that time, and ends after it." else "Happens at that moment, so there is nothing to end or put back.")
    AddButton(old == null, enabled = !always) {
        onDone(if (allDay) Trigger.Time(0, days = days, allDay = true) else Trigger.Time(start, if (ends) end else Trigger.NO_END, days))
    }

    picking?.let { isStart ->
        val now = if (isStart) start else end
        TimeSheet(
            LocalTime.of(now / 60, now % 60),
            { picked ->
                val minute = picked.hour * 60 + picked.minute
                if (ends && minute == (if (isStart) end else start)) refused = "It can't end when it starts." else set { if (isStart) start = minute else end = minute }
            },
            { picking = null }, if (isStart) "Time" else "Until",
        )
    }
}

private const val DAY = 24 * 60

// ── Places ──────────────────────────────────────────────────────────────

@Composable
private fun PlacePage(old: Trigger.Place?, modifier: Modifier, onBack: () -> Unit, onDone: (Trigger) -> Unit) = OnceSetUp("Choose a place", modifier, onBack) { places ->
    PartPage("Place", onBack, modifier) {
        val context = LocalContext.current
        var there by rememberSaveable { mutableStateOf(old?.there ?: true) }
        var id by rememberSaveable { mutableStateOf(old?.id.orEmpty()) }
        var metres by rememberSaveable { mutableIntStateOf(old?.metres ?: 150) }
        // One that is gone from ExoMaps can't be chosen again.
        val place = places.all.firstOrNull { it.id == id }

        Segmented(listOf("I arrive", "I leave"), if (there) 0 else 1, { there = it == 0 }, role = Role.RadioButton)
        PicNote(Glyph.SCHEDULE, if (there) "Runs while you are there, and ends when you leave." else "Runs while you are away, and ends when you come back.")
        SectionHead("Your places in ExoMaps")
        if (places.all.isEmpty()) {
            EmptyCard("No places yet", "Add one in ExoMaps, and it shows up here.")
        } else {
            PlanrCard(Modifier.selectableGroup(), padding = PaddingValues(0.dp)) {
                CardRows(places.all, { it.id }, first = maxOf(30, places.all.indexOf(place) + 1)) { p -> PickOne(p.name, null, p == place, placeTile(p.name)) { id = p.id } }
            }
        }
        val exoMaps = remember(places) { PlaceNews.openExoMaps(context) }
        if (exoMaps != null) {
            PlanrButton("Add a place in ExoMaps", { context.openSettings(exoMaps) }, Modifier.padding(top = 4.dp), kind = ButtonKind.TEXT, icon = Glyph.ADD_PLACE)
        }
        SectionHead("How close", top = 8.dp)
        PlanrCard(padding = PaddingValues(0.dp)) {
            SliderRow(if (there) "Within" else "Farther than", metres, { metres = it }, RoutineCodec.CLOSEST..RoutineCodec.FARTHEST, 50, RoutineText::distance, ends = true)
        }
        AddButton(old == null, enabled = place != null) { place?.let { onDone(Trigger.Place(it.id, it.name, there, metres)) } }
    }
}

/** What ExoMaps notices has to be set up once, and [page] is there after that. */
@Composable
private fun OnceSetUp(next: String, modifier: Modifier, onBack: () -> Unit, page: @Composable (KnownPlaces) -> Unit) {
    val places = rememberPlaces()
    // The person goes on when they have seen that all of it is done, and not at some moment in between.
    var goesOn by rememberSaveable { mutableStateOf(places.missing == null) }
    if (goesOn) page(places) else PlacesPage(places, modifier, onBack, next) { goesOn = true }
}

// ── Bluetooth devices ───────────────────────────────────────────────────

@Composable
private fun DevicePage(old: Trigger.Bluetooth?, modifier: Modifier, onBack: () -> Unit, onDone: (Trigger) -> Unit) = PartPage(ConditionKind.DEVICE.title, onBack, modifier) {
    var connected by rememberSaveable { mutableStateOf(old?.connected ?: true) }
    var address by rememberSaveable { mutableStateOf(old?.address.orEmpty()) }
    var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }
    Segmented(listOf("Connects", "Disconnects"), if (connected) 0 else 1, { connected = it == 0 }, role = Role.RadioButton)
    PicNote(Glyph.SCHEDULE, if (connected) "Runs while it is connected, and ends when it disconnects." else "Runs while it is not connected, and ends when it connects.")
    PairedList(old?.address.orEmpty(), old?.name.orEmpty(), address, { true }) { picked, called -> address = picked; name = called }
    AddButton(old == null, enabled = address.isNotEmpty()) { onDone(Trigger.Bluetooth(address, name, connected)) }
}

/**
 * The devices paired with this phone, or what keeps PLANR from knowing them. The one that was chosen
 * before, [oldAddress], can stay chosen whatever became of it.
 *
 * @param which of them can be chosen here.
 */
@Composable
internal fun PairedList(oldAddress: String, oldName: String, selected: String, which: (PairedDevices.Paired) -> Boolean, onPick: (address: String, name: String) -> Unit) {
    val context = LocalContext.current
    // Android's answer changes at once what can be seen.
    val nearby = rememberNearbyDevices()
    val bluetooth = rememberBluetooth(nearby.allowed) ?: return
    val devices = if (bluetooth.on) bluetooth.paired.filter(which) else emptyList()
    val settings = { context.openSettings(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }

    SectionHead("Devices paired with this phone")
    when {
        !bluetooth.allowed -> PlanrCard {
            AllowRow("Nearby devices", "To see your paired devices, and to connect one.", allowed = false, needed = false, nearby.ask, mark = false)
        }
        !bluetooth.on -> EmptyCard("Bluetooth is off", "Your devices show up here once it is on.", "Turn on Bluetooth", Glyph.BLUETOOTH) { context.openSwitch(Radio.BLUETOOTH, true) }
        bluetooth.paired.isEmpty() -> EmptyCard(
            "No paired devices yet", "Pair your car, headphones or watch in your phone's Bluetooth settings first.", "Open Bluetooth settings", Glyph.OPEN_IN_NEW, settings,
        )
        devices.isEmpty() -> EmptyCard(
            "None of them plays sound", "Pair a speaker, headphones or your car in your phone's Bluetooth settings first.", "Open Bluetooth settings", Glyph.OPEN_IN_NEW, settings,
        )
    }
    val isGone = oldAddress.isNotEmpty() && devices.none { it.address == oldAddress }
    if (devices.isNotEmpty() || isGone) {
        val above = if (devices.isEmpty()) 12.dp else 0.dp
        PlanrCard(Modifier.padding(top = above).selectableGroup(), padding = PaddingValues(0.dp)) {
            devices.forEachIndexed { i, d ->
                if (i > 0) RowLine()
                PickOne(d.name, if (d.connected) "Connected now" else "Not connected", d.address == selected, deviceTile(d.kind)) { onPick(d.address, d.name) }
            }
            if (isGone) {
                if (devices.isNotEmpty()) RowLine()
                PickOne(oldName, if (bluetooth.allowed && bluetooth.on) "Not paired any more" else null, oldAddress == selected, deviceTile(null)) { onPick(oldAddress, oldName) }
            }
        }
    }
    if (devices.isNotEmpty()) PicNote(Glyph.INFO, "A device is missing? Pair it in your phone's Bluetooth settings first.")
}

/** Opens Android's own switch. */
private fun Context.openSwitch(radio: Radio, on: Boolean) {
    OneTapActivity.switches(radio, on).firstOrNull { runCatching { startActivity(it) }.isSuccess }
}

// ── Wi-Fi networks ──────────────────────────────────────────────────────

@Composable
private fun NetworkPage(old: Trigger.Wifi?, modifier: Modifier, onBack: () -> Unit, onDone: (Trigger) -> Unit) = OnceSetUp("Choose a network", modifier, onBack) {
    PartPage(ConditionKind.NETWORK.title, onBack, modifier) {
        var connected by rememberSaveable { mutableStateOf(old?.connected ?: true) }
        var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }
        var tried by rememberSaveable { mutableStateOf(false) }
        val wrong = WifiJoin.wrong(name.trim(), "")
        Segmented(listOf("Connects", "Disconnects"), if (connected) 0 else 1, { connected = it == 0 }, role = Role.RadioButton)
        PicNote(Glyph.SCHEDULE, if (connected) "Runs while your phone is on this network, and ends when it isn't." else "Runs while your phone is not on this network, and ends when it is.")
        NetworkName(name, { name = it }, wrong.takeIf { tried && name.isNotBlank() })
        PicNote(Glyph.INFO, "Type the name as your phone's Wi-Fi settings show it. PLANR can't see which networks are near.")
        AddButton(old == null, enabled = name.isNotBlank()) { if (wrong == null) onDone(Trigger.Wifi(name.trim(), connected)) else tried = true }
    }
}

@Composable
internal fun NetworkName(name: String, onChange: (String) -> Unit, error: String?) = PlanrField(
    "Network name", name, onChange, Modifier.padding(top = 14.dp), error = error,
    keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
)

/** At the end of each page. */
@Composable
internal fun AddButton(isNew: Boolean, enabled: Boolean = true, what: String = "condition", onAdd: () -> Unit) =
    PlanrButton(if (isNew) "Add this $what" else "Done", onAdd, Modifier.padding(top = 20.dp), wide = true, enabled = enabled)

// ── An NFC tag in ORBTR ─────────────────────────────────────────────────

/** The tags that tell PLANR, as ORBTR lists them. Without ORBTR or its yes there are none, and the form says why. */
@Composable
private fun TagSheet(old: Trigger.TagTapped?, onPick: (Trigger) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val tags by produceState<List<Orbtr.Tag>?>(null) { value = withContext(Dispatchers.IO) { Orbtr.tags(context) } }
    val list = tags ?: return
    val picks = listOf(Trigger.TagTapped()) + list.map { Trigger.TagTapped(it.uid, it.name.orEmpty()) }
    val now = if (old == null) -1 else picks.indexOfFirst { it.uid == old.uid }
    ChoiceSheet(ConditionKind.TAG.title, listOf("Any tag that tells PLANR") + list.map { it.name ?: it.uid }, now, { onPick(picks[it]) }, onDismiss)
}
