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
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.notificationSettings
import com.exosynk.planr.connect.PlaceNews
import com.exosynk.planr.phone.PairedDevices
import com.exosynk.planr.ui.components.openSettings
import com.exosynk.planr.ui.components.rememberPermission
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// How the phone is, for the screens about routines. All of it is looked at off the main thread, and
// again whenever PLANR is back in front, as after a visit to the phone's settings or to ExoMaps.

/** What each of the routines that are shown can't do without. [look] looks again now. */
internal class Needs(private val byRoutine: Map<Long, List<RoutineNeed>>, val look: () -> Unit) {
    operator fun get(id: Long): List<RoutineNeed> = byRoutine[id].orEmpty()
}

/** @param typed networks whose password is in the form, and not saved yet. */
@Composable
internal fun rememberNeeds(routines: List<Routine>, typed: Set<String> = emptySet()): Needs {
    val app = PlanrApp.instance
    var again by remember { mutableIntStateOf(0) }
    val visit = rememberVisit()
    var asked by remember { mutableIntStateOf(-1) }
    var found by remember { mutableStateOf(emptyMap<Long, List<RoutineNeed>>()) }
    LaunchedEffect(routines, typed, visit, again) {
        val places = asked != visit && routines.any { r -> r.parsedTrigger.conditions.any { it is Trigger.Place || it is Trigger.Wifi } }
        found = withContext(Dispatchers.IO) {
            if (places) PlaceNews.refresh(app)
            val needs = RoutineNeeds(app)
            routines.associate { it.id to needs.of(it, typed) }
        }
        if (places) asked = visit
    }
    return remember(found) { Needs(found) { again++ } }
}

/** The devices paired with this phone, and which of them are connected. None as long as PLANR may not see them. */
@Composable
internal fun rememberPaired(again: Any? = null): List<PairedDevices.Paired> {
    val app = PlanrApp.instance
    return produceState(emptyList<PairedDevices.Paired>(), rememberVisit(), again) { value = withContext(Dispatchers.IO) { PairedDevices.all(app) } }.value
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
@SuppressLint("InlinedApi") // Older phones allow both without asking, so nothing is missing there.
@Composable
internal fun rememberFix(look: () -> Unit, open: (String) -> Unit): (RoutineNeed, inside: (Fix) -> Unit) -> Unit {
    val context = LocalContext.current
    val devices = rememberPermission(Manifest.permission.BLUETOOTH_CONNECT, hint = "Allow Nearby devices under Permissions.") {
        look()
        // One may be connected that a routine waits for.
        RoutineEngine.post(RoutineEvent.Evaluate)
    }
    val notifications = rememberPermission(Manifest.permission.POST_NOTIFICATIONS, page = notificationSettings(context), onYes = look)
    return { need, inside ->
        when (val fix = need.fix) {
            Fix.Places -> open("places")
            is Fix.Page -> context.openSettings(fix.intent)
            Fix.Ask.DEVICES -> devices.ask()
            Fix.Ask.NOTIFICATIONS -> notifications.ask()
            is Fix.Condition, is Fix.Step -> inside(fix)
        }
    }
}
