package com.exosynk.planr.routine

import android.Manifest
import android.annotation.SuppressLint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.notificationSettings
import com.exosynk.planr.connect.PlaceNews
import com.exosynk.planr.phone.PairedDevices
import com.exosynk.planr.phone.Radio
import com.exosynk.planr.phone.Radios
import com.exosynk.planr.ui.components.Permission
import com.exosynk.planr.ui.components.openSettings
import com.exosynk.planr.ui.components.rememberPermission
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// How the phone is, for the screens about routines. All of it is looked at off the main thread, and
// again whenever PLANR is back in front, as after a visit to the phone's settings or to ExoMaps.

/** What each of the routines that are shown can't do without. [look] looks again now. */
internal class Needs(private val byRoutine: Map<Long, List<RoutineNeed>>, val look: () -> Unit) {
    operator fun get(id: Long): List<RoutineNeed> = byRoutine[id].orEmpty()
}

/**
 * Null until the first look. Nothing is drawn before that: what is missing takes room of its own, and
 * coming a moment later it would push away what is below.
 *
 * @param routines null until they are read.
 * @param typed networks whose password is in the form, and not saved yet.
 * @param saved for a routine in its form: the conditions that ExoMaps can have heard of.
 */
@Composable
internal fun rememberNeeds(routines: List<Routine>?, typed: Set<String> = emptySet(), saved: List<Trigger>? = null): Needs? {
    val app = PlanrApp.instance
    var again by remember { mutableIntStateOf(0) }
    val visit = rememberVisit()
    var asked by remember { mutableIntStateOf(-1) }
    var found by remember { mutableStateOf<Map<Long, List<RoutineNeed>>?>(null) }
    LaunchedEffect(routines, typed, saved, visit, again) {
        if (routines == null) return@LaunchedEffect
        suspend fun look() = withContext(Dispatchers.IO) {
            val needs = RoutineNeeds(app)
            routines.associate { it.id to needs.of(it, typed, saved ?: it.parsedTrigger.conditions) }
        }
        val places = asked != visit && routines.any { r -> r.parsedTrigger.conditions.any { it is Trigger.Place || it is Trigger.Wifi } }
        // CONECTR may take its time, and the rest doesn't wait for it.
        if (!places || found == null || PlaceNews.isFresh(app)) found = look()
        if (places) {
            withContext(Dispatchers.IO) { PlaceNews.refresh(app) }
            asked = visit
            found = look()
        }
    }
    return remember(found) { found?.let { Needs(it) { again++ } } }
}

/** The devices paired with this phone, and which of them are connected. None as long as PLANR may not see them. */
@Composable
internal fun rememberPaired(again: Any? = null): List<PairedDevices.Paired> {
    val app = PlanrApp.instance
    return produceState(emptyList<PairedDevices.Paired>(), rememberVisit(), again) { value = withContext(Dispatchers.IO) { PairedDevices.all(app) } }.value
}

/** @param allowed whether PLANR may see what is [paired], and then only while Bluetooth is [on]. */
internal class Bluetooth(val allowed: Boolean, val on: Boolean, val paired: List<PairedDevices.Paired>)

/** Goes on looking every few seconds, since a device may connect meanwhile. Null until the first look. Another [again] looks at once. */
@Composable
internal fun rememberBluetooth(again: Any? = null): Bluetooth? {
    val app = PlanrApp.instance
    val scope = rememberCoroutineScope()
    var now by remember { mutableStateOf<Bluetooth?>(null) }
    LifecycleResumeEffect(again) {
        val looking = scope.launch {
            while (true) {
                val found = withContext(Dispatchers.IO) { Bluetooth(PairedDevices.allowed(app), Radios.isOn(app, Radio.BLUETOOTH) == true, PairedDevices.all(app)) }
                // Nothing moves away from under a finger: each keeps the place that it had first.
                val order = now?.paired.orEmpty().map { it.address }
                now = Bluetooth(found.allowed, found.on, found.paired.sortedBy { d -> order.indexOf(d.address).let { if (it < 0) order.size else it } })
                delay(2_000)
            }
        }
        onPauseOrDispose { looking.cancel() }
    }
    return now
}

/** Without "Nearby devices" none is seen, and none is connected. */
@SuppressLint("InlinedApi") // Older phones allow it without asking, so nobody asks there.
@Composable
internal fun rememberNearbyDevices(onYes: () -> Unit = {}): Permission =
    rememberPermission(Manifest.permission.BLUETOOTH_CONNECT, hint = "Allow Nearby devices under Permissions.") {
        onYes()
        // One may be connected that a routine waits for.
        RoutineEngine.post(RoutineEvent.Evaluate)
    }

/** The places in ExoMaps, as far as CONECTR passed them on. [missing] is the next thing to set up before it does. */
internal class KnownPlaces(val missing: PlaceNews.Missing?, val exoMaps: Boolean, val all: List<PlaceNews.Place>)

/** What was known last, until CONECTR has answered. */
@Composable
internal fun rememberPlaces(): KnownPlaces {
    val app = PlanrApp.instance
    fun known() = KnownPlaces(PlaceNews.missing(app), PlaceNews.hasExoMaps(app), PlaceNews.places(app))
    return produceState(remember { known() }, rememberVisit()) {
        value = withContext(Dispatchers.IO) { PlaceNews.refresh(app); known() }
    }.value
}

/** Another number each time PLANR is back in front. */
@Composable
private fun rememberVisit(): Int {
    var visit by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        visit++
        onPauseOrDispose { }
    }
    return visit
}

/** Puts right what is missing. What is missing in the routine itself is up to [inside]. */
@SuppressLint("InlinedApi") // Older phones allow it without asking, so nothing is missing there.
@Composable
internal fun rememberFix(look: () -> Unit, open: (String) -> Unit): (RoutineNeed, inside: (Fix) -> Unit) -> Unit {
    val context = LocalContext.current
    val devices = rememberNearbyDevices(look)
    val notifications = rememberPermission(Manifest.permission.POST_NOTIFICATIONS, page = notificationSettings(context), onYes = look)
    val tags = rememberPermission(Orbtr.READ_TAGS, hint = "Allow ORBTR tags under Permissions.", onYes = look)
    val computer = rememberPermission(Orbtr.RUN_ON_DEVICE, hint = "Allow ORBTR under Permissions.", onYes = look)
    return { need, inside ->
        when (val fix = need.fix) {
            Fix.Places -> open("places")
            is Fix.Page -> context.openSettings(fix.intent)
            Fix.Ask.DEVICES -> devices.ask()
            Fix.Ask.NOTIFICATIONS -> notifications.ask()
            Fix.Ask.ORBTR_TAGS -> tags.ask()
            Fix.Ask.ORBTR_RUN -> computer.ask()
            is Fix.Condition, is Fix.Step -> inside(fix)
        }
    }
}
