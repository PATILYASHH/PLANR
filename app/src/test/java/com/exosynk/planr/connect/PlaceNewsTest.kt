package com.exosynk.planr.connect

import android.app.AlarmManager
import android.app.Application
import android.content.ContentProvider
import android.content.pm.PackageInfo
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.FakeConectr
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.connect.PlaceNews.Missing
import com.exosynk.planr.connect.PlaceNews.Place
import com.exosynk.planr.engine.WakeProvider
import com.exosynk.planr.routine.Action
import com.exosynk.planr.routine.PhoneNow
import com.exosynk.planr.routine.Routine
import com.exosynk.planr.routine.RoutineEngine
import com.exosynk.planr.routine.RoutineEvent
import com.exosynk.planr.routine.RoutineReceiver
import com.exosynk.planr.routine.Routines
import com.exosynk.planr.routine.Trigger
import com.exosynk.planr.settle
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** ExoMaps, installed. */
fun Application.hasExoMaps() = shadowOf(packageManager).installPackage(PackageInfo().apply { packageName = PlaceNews.EXOMAPS })

/** What ExoMaps says through CONECTR, looked at [minutesAgo]. */
fun news(places: Map<Pair<String, Int>, Boolean?> = emptyMap(), wifi: Map<String, Boolean?> = emptyMap(), minutesAgo: Int = 0, names: Map<String, String> = mapOf("p1" to "Home", "p2" to "Work")): String {
    val at = System.currentTimeMillis() - minutesAgo * 60_000L
    return JSONObject().put("version", 1)
        .put("places", JSONArray(names.map { (id, name) -> JSONObject().put("id", id).put("name", name) }))
        .put("news", JSONObject().put("at", at)
            .put("places", JSONArray(places.map { (k, there) -> JSONObject().put("id", k.first).put("metres", k.second).apply { if (there != null) put("there", there).put("since", at) } }))
            .put("wifi", JSONArray(wifi.map { (name, on) -> JSONObject().put("name", name).apply { if (on != null) put("on", on) } })))
        .toString()
}

@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class)
@Suppress("DEPRECATION") // Looking into Android's list of alarms.
class PlaceNewsTest {

    private val app = ApplicationProvider.getApplicationContext<PlanrApp>()
    private val home = Trigger.Place("p1", "Home")

    @Before fun ready() = app.settle()

    @After fun leave() {
        PlaceNews.forget(app)
        FakeConectr.places = null
    }

    private fun hears(json: String?) {
        FakeConectr.places = json
        PlaceNews.refresh(app)
    }

    // ── Setting it up ───────────────────────────────────────────────────

    @Test fun oneThingAfterTheOther() {
        assertEquals(Missing.CONECTR, PlaceNews.missing(app))
        FakeConectr.installApp(app)
        FakeConectr.carriesPlaces = false
        PlaceNews.refresh(app)
        assertEquals(Missing.NEWER_CONECTR, PlaceNews.missing(app))
        FakeConectr.carriesPlaces = true
        PlaceNews.refresh(app)
        assertEquals(Missing.EXOMAPS, PlaceNews.missing(app))
        app.hasExoMaps()
        assertEquals(Missing.YES, PlaceNews.missing(app))
        hears(news())
        assertNull(PlaceNews.missing(app))
        assertEquals(listOf(Place("p1", "Home"), Place("p2", "Work")), PlaceNews.places(app))
    }

    /** "Tell PLANR when I arrive or leave" is turned off in ExoMaps. */
    @Test fun aNoInExoMapsForgetsEverything() {
        FakeConectr.installApp(app)
        app.hasExoMaps()
        hears(news(mapOf("p1" to 150 to true)))
        assertEquals(true, PlaceNews.isThere(app, home))
        hears(null)
        assertEquals(Missing.YES, PlaceNews.missing(app))
        assertEquals(emptyList<Place>(), PlaceNews.places(app))
        assertNull(PlaceNews.isThere(app, home))
    }

    // ── The news ────────────────────────────────────────────────────────

    @Test fun hereAndThere() {
        FakeConectr.installApp(app)
        hears(news(mapOf("p1" to 150 to true, "p1" to 500 to true, "p2" to 150 to false, "p3" to 150 to null), mapOf("Office" to true, "Cafe" to false, "Hotel" to null)))
        assertEquals(true, PlaceNews.isThere(app, home))
        assertEquals(false, PlaceNews.isThere(app, Trigger.Place("p2", "Work")))
        assertNull("watched, but not known yet", PlaceNews.isThere(app, Trigger.Place("p3", "Gym")))
        assertNull("another distance is another question", PlaceNews.isThere(app, home.copy(metres = 300)))
        assertEquals(listOf(true, false, null, null), listOf("Office", "Cafe", "Hotel", "Library").map { PlaceNews.isOn(app, it) })
    }

    /** If ExoMaps is stopped, a routine must not run on for ever. */
    @Test fun oldNewsIsNoNews() {
        FakeConectr.installApp(app)
        hears(news(mapOf("p1" to 150 to true), minutesAgo = 110))
        assertEquals(true, PlaceNews.isThere(app, home))
        hears(news(mapOf("p1" to 150 to true), minutesAgo = 130))
        assertNull(PlaceNews.isThere(app, home))
        hears(news(mapOf("p1" to 150 to true), minutesAgo = -60))
        assertNull("the clock was changed", PlaceNews.isThere(app, home))
    }

    /** ExoMaps watches what it has heard of. Until then the card asks to open it. */
    @Test fun isItWatching() {
        FakeConectr.installApp(app)
        hears(news(mapOf("p1" to 150 to null), mapOf("Office" to false)))
        assertTrue(PlaceNews.isWatched(app, home))
        assertFalse(PlaceNews.isWatched(app, home.copy(metres = 500)))
        assertTrue(PlaceNews.isWatched(app, Trigger.Wifi("Office")))
        assertFalse(PlaceNews.isWatched(app, Trigger.Wifi("Cafe")))
        hears(news(mapOf("p1" to 150 to true), minutesAgo = 130))
        assertFalse("not any more", PlaceNews.isWatched(app, home))
    }

    @Test fun nonsenseIsNoNews() {
        FakeConectr.installApp(app)
        app.hasExoMaps()
        for (json in listOf("", "{", "[]", "{}", """{"version":2,"places":[]}""", """{"version":1}""", """{"version":1,"places":"all","news":7}""")) {
            hears(json)
            assertEquals(json, Missing.YES, PlaceNews.missing(app))
            assertNull(json, PlaceNews.isThere(app, home))
        }
        hears("""{"version":1,"places":[7,{"id":"p1"},{"id":"","name":"x"},{"id":"p1","name":" Home "},{"id":"p1","name":"Twice"},{"id":"p9","name":"${"x".repeat(500)}"}],"news":{"at":"now","places":[7,{"id":"p1"}],"wifi":{}}}""")
        assertEquals(listOf(Place("p1", "Home"), Place("p9", "x".repeat(80))), PlaceNews.places(app))
        assertNull(PlaceNews.isThere(app, home))
    }

    // ── What is asked for ───────────────────────────────────────────────

    private fun watched() = JSONObject(FakeConectr.watched.last())

    private suspend fun save(id: Long, t: Trigger, enabled: Boolean = true) {
        Routines.save(app, Routine.of("R$id", t, listOf(Action.MediaVolume(20)), id = id, enabled = enabled))
        RoutineEngine.handleNow(RoutineEvent.Evaluate)
    }

    @Test fun onlyWhatRoutinesAskForIsWatched() = runBlocking {
        FakeConectr.installApp(app)
        save(1, Trigger.Time(7 * 60))
        assertEquals("nothing to say", emptyList<String>(), FakeConectr.watched)
        save(2, Trigger.Several(true, listOf(home, Trigger.Wifi("Office"), Trigger.Time(18 * 60, 23 * 60))))
        save(3, Trigger.Several(false, listOf(home.copy(there = false), home.copy(metres = 500), Trigger.Wifi("Office"))))
        val places = watched().getJSONArray("places")
        assertEquals(listOf("p1" to 150, "p1" to 500), (0 until places.length()).map { places.getJSONObject(it).run { getString("id") to getInt("metres") } })
        assertEquals("""["Office"]""", watched().getJSONArray("wifi").toString())
        assertEquals("only ids, distances and networks", setOf("version", "places", "wifi"), watched().keys().asSequence().toSet())
        val told = FakeConectr.watched.size
        save(1, Trigger.Time(8 * 60))
        assertEquals("nothing new to say", told, FakeConectr.watched.size)
        save(2, home, enabled = false)
        save(3, home, enabled = false)
        assertEquals(0, watched().getJSONArray("places").length())
        assertEquals(0, watched().getJSONArray("wifi").length())
    }

    /** CONECTR was installed, or updated, after the routine was made. */
    @Test fun toldAgainUntilItIsHeard() = runBlocking {
        save(1, home)
        FakeConectr.installApp(app)
        FakeConectr.carriesPlaces = false
        RoutineEngine.handleNow(RoutineEvent.Evaluate)
        assertEquals(0, FakeConectr.watched.size)
        FakeConectr.carriesPlaces = true
        RoutineEngine.handleNow(RoutineEvent.Evaluate)
        RoutineEngine.handleNow(RoutineEvent.Evaluate)
        assertEquals(1, FakeConectr.watched.size)
    }

    // ── A knock ─────────────────────────────────────────────────────────

    private fun knock(from: String, what: String = "places") {
        val door: ContentProvider = Robolectric.buildContentProvider(WakeProvider::class.java).create("com.exosynk.planr.wake").get()
        shadowOf(door).setCallingPackage(from)
        door.call("wake", what, null)
    }

    private suspend fun until(so: () -> Boolean) = withTimeout(5_000) { while (!so()) { shadowOf(Looper.getMainLooper()).idle(); delay(20) } }

    @Test fun arrivingStartsTheRoutineAndLeavingEndsIt() = runBlocking {
        RoutineEngine.look = PhoneNow::read
        FakeConectr.installApp(app)
        hears(news(mapOf("p1" to 150 to false)))
        save(5, home)
        assertEquals(emptySet<Long>(), RoutineEngine.activeIds(app))
        FakeConectr.places = news(mapOf("p1" to 150 to true))
        knock(Conectr.PACKAGE)
        until { RoutineEngine.activeIds(app) == setOf(5L) }
        FakeConectr.places = news(mapOf("p1" to 150 to false))
        knock(Conectr.PACKAGE)
        until { RoutineEngine.activeIds(app).isEmpty() }
    }

    private fun nextLook() = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms
        .singleOrNull { shadowOf(it.operation).savedIntent.action == RoutineReceiver.ACTION_LOOK }

    /** ExoMaps was stopped, so nobody tells PLANR anything, and PLANR is closed. */
    @Test fun aSilentExoMapsEndsItToo() = runBlocking {
        RoutineEngine.look = PhoneNow::read
        FakeConectr.installApp(app)
        hears(news(mapOf("p1" to 150 to false, "p1" to 500 to true)))
        save(5, home)
        assertNull("it doesn't run, so nothing has to end", nextLook())
        hears(news(mapOf("p1" to 150 to true), minutesAgo = 30))
        RoutineEngine.handleNow(RoutineEvent.Evaluate)
        assertEquals(setOf(5L), RoutineEngine.activeIds(app))
        val look = nextLook()!!
        assertEquals("that never wakes the phone", AlarmManager.RTC, look.type)
        assertEquals("two hours after ExoMaps looked", 90, Math.round((look.triggerAtMs - System.currentTimeMillis()) / 60_000.0))

        // It is still there, and had nothing new to say.
        PlaceNews.makeOld(app)
        FakeConectr.places = news(mapOf("p1" to 150 to true), minutesAgo = 5)
        app.sendBroadcast(shadowOf(look.operation).savedIntent)
        until { nextLook().let { it != null && it.triggerAtMs > look.triggerAtMs } }
        assertEquals(setOf(5L), RoutineEngine.activeIds(app))

        PlaceNews.makeOld(app)
        FakeConectr.places = news(mapOf("p1" to 150 to true), minutesAgo = 121)
        app.sendBroadcast(shadowOf(nextLook()!!.operation).savedIntent)
        until { RoutineEngine.activeIds(app).isEmpty() }
        app.settle()
        assertNull(nextLook())
    }

    @Test fun nobodyElseCanKnock() = runBlocking {
        FakeConectr.installApp(app)
        PlaceNews.refresh(app)
        val before = FakeConectr.asked
        knock("com.bad.app")
        delay(300)
        app.settle()
        assertEquals(before, FakeConectr.asked)
    }

    /** Nobody told PLANR, but it looks for another reason. */
    @Test fun itAsksAgainAfterAWhile() {
        FakeConectr.installApp(app)
        hears(news(mapOf("p1" to 150 to true)))
        val before = FakeConectr.asked
        PlaceNews.isThere(app, home)
        assertEquals("not each time", before, FakeConectr.asked)
        PlaceNews.makeOld(app)
        FakeConectr.places = news(mapOf("p1" to 150 to false))
        assertEquals(false, PlaceNews.isThere(app, home))
    }
}
