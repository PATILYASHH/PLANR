package com.exosynk.planr.routine

import android.Manifest
import android.app.NotificationManager
import android.app.NotificationManager.INTERRUPTION_FILTER_ALL
import android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Looper
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.AlarmGroup
import com.exosynk.planr.alarm.AlarmTime
import com.exosynk.planr.settle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDateTime

/** A routine that is running has changed the phone. However it stops, the phone must not stay that way. */
@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class)
class RoutineEngineTest {

    private val app = ApplicationProvider.getApplicationContext<PlanrApp>()
    private val notifications = app.getSystemService(NotificationManager::class.java)
    private val audio = app.getSystemService(AudioManager::class.java)
    private val memory = app.getSharedPreferences("routine_state", Context.MODE_PRIVATE)

    private val home = Trigger.Place("home", "Home")
    private val away = home.copy(there = false)
    private val evening = Trigger.Time(18 * 60, 23 * 60)
    private val bedtime = Trigger.Time(23 * 60, 7 * 60)

    /** The phone as the engine sees it. Monday evening, and nobody has said where. */
    private var phone = PhoneNow(at(20))

    private fun at(hour: Int, minute: Int = 0) = LocalDateTime.of(2026, 11, 9, hour, minute)

    @Before fun start() {
        app.settle()
        RoutineEngine.look = { phone }
        shadowOf(notifications).setNotificationPolicyAccessGranted(true)
        notifications.setInterruptionFilter(INTERRUPTION_FILTER_ALL)
        volume = 10
    }

    @After fun lookAtTheRealPhoneAgain() {
        RoutineEngine.look = PhoneNow::read
    }

    private var volume: Int
        get() = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        set(value) = audio.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0)

    private fun louder(percent: Int) = Action.MediaVolume(percent)

    private fun several(all: Boolean, vararg parts: Trigger) = Trigger.Several(all, parts.toList())

    private suspend fun save(t: Trigger, vararg steps: Action, id: Long = 5, undo: Boolean = true, enabled: Boolean = true, name: String = "Quiet") =
        Routines.save(app, Routine.of(name, t, steps.toList(), undo, id).copy(enabled = enabled)).also { look() }

    /** Time passes or something happens, and PLANR looks. */
    private suspend fun look(time: LocalDateTime = phone.time, there: Boolean? = phone.place(home)) {
        phone = PhoneNow(time, place = { there })
        RoutineEngine.handleNow(RoutineEvent.Evaluate)
    }

    private suspend fun happens(moment: Moment, routine: Long? = null) = RoutineEngine.handleNow(RoutineEvent.Happened(moment, routine))

    private fun runs(id: Long = 5) = id in RoutineEngine.activeIds(app)

    // ── Starting and ending ─────────────────────────────────────────────────

    @Test fun itRunsWhileAllOfItsConditionsAreTrue() = runBlocking {
        save(several(true, home, evening), louder(40))
        assertFalse("nobody has said where", runs())
        look(there = false)
        assertFalse(runs())
        look(there = true)
        assertTrue(runs())
        assertEquals(6, volume)
        look(there = false)
        assertFalse(runs())
        assertEquals("as it was", 10, volume)
    }

    @Test fun itSaysSinceWhen() = runBlocking {
        val before = System.currentTimeMillis()
        save(evening, louder(40))
        val since = RoutineEngine.running(app).first()[5L]
        assertTrue("$since", since in before..System.currentTimeMillis())
        look(at(23))
        assertEquals(emptyMap<Long, Long>(), RoutineEngine.running(app).first())
    }

    @Test fun whatIsOnlyOnceNeverGoesBack() = runBlocking {
        save(several(true, Trigger.Time(22 * 60), home), louder(40))
        look(at(22), there = false)
        happens(Moment.Clock(at(22)), 5)
        assertEquals("not at home", 10, volume)
        look(at(22), there = true)
        happens(Moment.Clock(at(22)), 5)
        assertEquals(6, volume)
        assertFalse(runs())
        look(at(23))
        assertEquals(6, volume)
    }

    @Test fun theClockOfOneRoutineIsNotAnothers() = runBlocking {
        save(Trigger.Time(22 * 60), louder(40), id = 5)
        save(Trigger.Time(22 * 60), louder(20), id = 6)
        happens(Moment.Clock(at(22)), 6)
        assertEquals(3, volume)
    }

    @Test fun switchedOffItLetsGo() = runBlocking {
        save(evening, louder(40))
        save(evening, louder(40), enabled = false)
        assertFalse(runs())
        assertEquals(10, volume)
    }

    @Test fun everyAlarmYouStop() = runBlocking {
        save(Trigger.AlarmDismissed(), louder(40), id = 5)
        save(Trigger.AlarmDismissed(8), Action.Dnd(true), id = 6)
        happens(Moment.AlarmStopped(7))
        assertEquals(6, volume)
        assertEquals(INTERRUPTION_FILTER_ALL, notifications.currentInterruptionFilter)
        happens(Moment.AlarmStopped(8))
        assertEquals(INTERRUPTION_FILTER_PRIORITY, notifications.currentInterruptionFilter)
    }

    /** What goes back is still from before it started. */
    @Test fun aMomentWhileItRunsDoesTheStepsAgain() = runBlocking {
        save(several(false, Trigger.AlarmDismissed(), evening), louder(40))
        volume = 2
        happens(Moment.AlarmStopped(1))
        assertEquals(6, volume)
        look(at(23))
        assertEquals(10, volume)
    }

    @Test fun aMomentThatAlsoStartsItDoesTheStepsOnce() = runBlocking {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        phone = PhoneNow(at(12))
        save(several(false, Trigger.AlarmDismissed(), evening), louder(40), Action.Notify("Hello"))
        app.settle() // Saving also asks for a look of its own, which must not find the evening.
        phone = PhoneNow(at(18))
        happens(Moment.AlarmStopped(1))
        assertTrue(runs())
        assertEquals(1, shadowOf(notifications).allNotifications.count { it.extras.getCharSequence("android.text").toString() == "Hello" })
        look(at(23))
        assertEquals(10, volume)
    }

    // ── Stop ────────────────────────────────────────────────────────────────

    @Test fun stoppedItStaysOffUntilItsConditionsWereFalseOnce() = runBlocking {
        save(several(false, evening, Trigger.AlarmDismissed()), louder(40))
        RoutineEngine.handleNow(RoutineEvent.Stop(5))
        assertFalse(runs())
        assertEquals(10, volume)
        look(at(21))
        assertFalse("still evening", runs())
        happens(Moment.AlarmStopped(1))
        assertEquals("stopped is stopped", 10, volume)
        look(at(23))
        look(at(19))
        assertTrue("the next evening", runs())
    }

    @Test fun stoppedAndSwitchedOnAgainItRuns() = runBlocking {
        save(evening, louder(40))
        RoutineEngine.handleNow(RoutineEvent.Stop(5))
        save(evening, louder(40), name = "New name")
        assertFalse("a new name is no reason", runs())
        save(evening, louder(40), enabled = false)
        save(evening, louder(40))
        assertTrue(runs())
    }

    // ── "You leave" ─────────────────────────────────────────────────────────

    @Test fun leavingWaitsUntilYouWereThere() = runBlocking {
        phone = PhoneNow(at(20), place = { false })
        save(away, louder(40))
        look(there = false)
        assertFalse("out already", runs())
        look(there = true)
        assertFalse(runs())
        look(there = false)
        assertTrue(runs())
    }

    @Test fun leavingWaitsAlsoWhenNobodySaidWhereYet() = runBlocking {
        save(away, louder(40))
        look(there = false)
        assertFalse(runs())
        look(there = true)
        look(there = false)
        assertTrue(runs())
    }

    @Test fun switchedOnWhileOutItWaitsAgain() = runBlocking {
        phone = PhoneNow(at(20), place = { true })
        save(away, louder(40))
        look(there = false)
        assertTrue(runs())
        save(away, louder(40), enabled = false)
        save(away, louder(40))
        assertFalse(runs())
    }

    @Test fun whatIsChangedWhileItRunsKeepsItRunning() = runBlocking {
        phone = PhoneNow(at(20), place = { true })
        save(away, louder(40))
        look(there = false)
        save(away, louder(20), name = "Out")
        assertTrue("a new name", runs())
        save(several(true, away, evening), louder(20))
        assertTrue("one more condition that is true", runs())
        look(there = true)
        assertEquals(10, volume)
    }

    // ── Two of them ─────────────────────────────────────────────────────────

    private suspend fun twoAtOnce() {
        save(evening, louder(40), Action.Dnd(true), id = 5)
        save(Trigger.Time(20 * 60, 22 * 60), louder(20), id = 6)
        assertEquals(3, volume)
    }

    @Test fun theLaterOneEndsFirst() = runBlocking {
        twoAtOnce()
        look(at(22))
        assertEquals("as the first one wants it", 6, volume)
        look(at(23))
        assertEquals(10, volume)
    }

    @Test fun theEarlierOneEndsFirst() = runBlocking {
        twoAtOnce()
        RoutineEngine.handleNow(RoutineEvent.Stop(5))
        assertEquals("the one still running keeps it", 3, volume)
        assertEquals("only the first one changed this", INTERRUPTION_FILTER_ALL, notifications.currentInterruptionFilter)
        look(at(22))
        assertEquals("as before both", 10, volume)
    }

    @Test fun threeOfThem() = runBlocking {
        twoAtOnce()
        save(Trigger.Time(20 * 60, 21 * 60), louder(80), id = 7)
        RoutineEngine.handleNow(RoutineEvent.Stop(5))
        assertEquals(12, volume)
        look(at(21))
        assertEquals("the second one's", 3, volume)
        look(at(22))
        assertEquals(10, volume)
    }

    @Test fun alarmGroupsOneByOne() = runBlocking {
        val gym = app.db.alarmGroupDao().upsert(AlarmGroup(name = "Gym", enabled = true))
        val work = app.db.alarmGroupDao().upsert(AlarmGroup(name = "Work", enabled = true))
        suspend fun on() = app.db.alarmGroupDao().getAll().associate { it.name to it.enabled }
        save(evening, Action.AlarmGroupSwitch(gym, false), Action.AlarmGroupSwitch(work, false), id = 5)
        save(Trigger.Time(20 * 60, 22 * 60), Action.AlarmGroupSwitch(gym, false), id = 6)
        RoutineEngine.handleNow(RoutineEvent.Stop(5))
        assertEquals(mapOf("Gym" to false, "Work" to true), on())
        look(at(22))
        assertEquals(mapOf("Gym" to true, "Work" to true), on())
    }

    /** One ends as the other begins: what the second remembers is the phone, not the first one. */
    @Test fun oneAfterTheOther() = runBlocking {
        save(Trigger.Time(20 * 60, 22 * 60), louder(20), id = 4)
        phone = PhoneNow(at(18))
        save(Trigger.Time(18 * 60, 20 * 60), louder(40), id = 5)
        look(at(20))
        assertEquals(setOf(4L), RoutineEngine.activeIds(app))
        assertEquals(3, volume)
        save(Trigger.Time(20 * 60, 22 * 60), louder(20), id = 4, enabled = false)
        assertEquals(10, volume)
    }

    // ── PLANR is stopped in the middle ──────────────────────────────────────

    /** The steps are done again, and what was there first is still known. */
    @Test fun halfWayThroughStarting() = runBlocking {
        save(evening, louder(40), Action.Dnd(true), enabled = false)
        app.db.routineDao().get(5)!!.let { app.db.routineDao().upsert(it.copy(enabled = true)) }
        memory.edit(commit = true) { putString("active:5", """{"since":1000,"half":true,"media":9}""") }
        look()
        assertEquals(6, volume)
        assertEquals(INTERRUPTION_FILTER_PRIORITY, notifications.currentInterruptionFilter)
        volume = 1
        look()
        assertEquals("done, so not again", 1, volume)
        look(at(23))
        assertEquals(9, volume)
        assertEquals(INTERRUPTION_FILTER_ALL, notifications.currentInterruptionFilter)
    }

    // ── From PLANR 0.9.0 ────────────────────────────────────────────────────

    /** It turned Do Not Disturb on; before that it was off. */
    private fun oldOneIsRunning() {
        notifications.setInterruptionFilter(INTERRUPTION_FILTER_PRIORITY)
        memory.edit(commit = true) { putString("active:5", """{"dnd":$INTERRUPTION_FILTER_ALL}""") }
    }

    private fun quiet(trigger: Trigger, undo: Boolean = true) = Routine.of("Quiet", trigger, listOf(Action.Dnd(true)), undo, id = 5)

    @Test fun puttingBackRestoresThePhone() = runBlocking {
        oldOneIsRunning()
        RoutineEngine.putBack(app, quiet(bedtime))
        assertEquals(INTERRUPTION_FILTER_ALL, notifications.currentInterruptionFilter)
        assertFalse(runs())
    }

    @Test fun puttingBackLeavesThePhoneWhenUndoIsOff() = runBlocking {
        oldOneIsRunning()
        RoutineEngine.putBack(app, quiet(bedtime, undo = false))
        assertEquals(INTERRUPTION_FILTER_PRIORITY, notifications.currentInterruptionFilter)
        assertFalse(runs())
    }

    @Test fun aRunningWindowThatBecomesRunByHandLetsGo() = runBlocking {
        oldOneIsRunning()
        app.db.routineDao().upsert(quiet(Trigger.Manual))
        look()
        assertFalse(runs())
        assertEquals(INTERRUPTION_FILTER_ALL, notifications.currentInterruptionFilter)
    }

    @Test fun theOneThatWasRunningGoesOnAndEnds() = runBlocking {
        oldOneIsRunning()
        app.db.routineDao().upsert(quiet(evening))
        look()
        assertEquals("its start isn't known", mapOf(5L to 0L), RoutineEngine.running(app).first())
        save(Trigger.Time(20 * 60, 22 * 60), Action.Dnd(true), id = 6)
        RoutineEngine.handleNow(RoutineEvent.Stop(5))
        assertEquals("the other one is later", INTERRUPTION_FILTER_PRIORITY, notifications.currentInterruptionFilter)
        look(at(22))
        assertEquals(INTERRUPTION_FILTER_ALL, notifications.currentInterruptionFilter)
    }

    // ── Deleting ────────────────────────────────────────────────────────────

    @Test fun nothingOfADeletedOneStays() = runBlocking {
        phone = PhoneNow(at(20), place = { true })
        save(several(false, evening, away), louder(40))
        assertTrue(runs())
        Routines.delete(app, 5)
        assertEquals(10, volume)
        assertEquals(emptyMap<String, Any>(), memory.all)
        save(several(false, evening, away), louder(40))
        RoutineEngine.handleNow(RoutineEvent.Stop(5))
        assertTrue(memory.all.isNotEmpty())
        Routines.delete(app, 5)
        assertEquals(emptyMap<String, Any>(), memory.all)
    }

    // ── The clock ───────────────────────────────────────────────────────────

    /** The phone may wake PLANR late. It knows when it asked to be woken. */
    @Test fun theClockWakesItLate() = runBlocking {
        val asked = LocalDateTime.now().withSecond(0).withNano(0).minusMinutes(7)
        RoutineEngine.look = PhoneNow::read
        save(Trigger.Time(asked.hour * 60 + asked.minute), louder(40))
        fun wake(at: LocalDateTime?) {
            app.sendBroadcast(
                Intent(app, RoutineReceiver::class.java).setAction(RoutineReceiver.ACTION_TIME).putExtra(RoutineReceiver.EXTRA_ID, 5L)
                    .apply { at?.let { putExtra(RoutineReceiver.EXTRA_AT, AlarmTime.toMillis(it)) } },
            )
            shadowOf(Looper.getMainLooper()).idle()
        }
        wake(asked)
        withTimeout(5_000) { while (volume != 6) delay(20) }
        assertNotNull(app.db.routineDao().get(5)?.lastRunAt)
    }

    @Test fun runNowDoesTheStepsOnceAndKeepsThem() = runBlocking {
        save(bedtime, louder(40))
        RoutineEngine.handleNow(RoutineEvent.Manual(5))
        assertEquals(6, volume)
        assertFalse(runs())
        look()
        assertEquals(6, volume)
    }
}
