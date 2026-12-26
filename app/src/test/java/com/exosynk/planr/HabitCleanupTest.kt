package com.exosynk.planr

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.NotificationManager.INTERRUPTION_FILTER_ALARMS
import android.app.NotificationManager.INTERRUPTION_FILTER_ALL
import android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY
import android.content.Context
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.data.PlanrSettings
import com.exosynk.planr.data.SettingsStore
import com.exosynk.planr.data.ThemeMode
import com.exosynk.planr.routine.Action
import com.exosynk.planr.routine.Routine
import com.exosynk.planr.routine.RoutineEngine
import com.exosynk.planr.routine.RoutineEvent
import com.exosynk.planr.routine.Trigger
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalTime

/** The first start after updating from a PLANR that still had Habit. */
@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class)
class HabitCleanupTest {

    private val app = ApplicationProvider.getApplicationContext<PlanrApp>()
    private val notifications = app.getSystemService(NotificationManager::class.java)

    private fun prefs(name: String) = app.getSharedPreferences(name, Context.MODE_PRIVATE)
    private fun file(name: String) = File(app.dataDir, "shared_prefs/$name.xml")

    @Before fun asIfHabitWereStillHere() {
        app.settle()
        prefs("settings").edit(commit = true) { remove(HabitCleanup.DONE) }
        shadowOf(notifications).setNotificationPolicyAccessGranted(true)
        notifications.setInterruptionFilter(INTERRUPTION_FILTER_ALL)
    }

    private fun update() = runBlocking { HabitCleanup.run(app) }

    // ── The phone must not stay silent for good ─────────────────────────────

    private fun running(r: Routine, before: Int) {
        runBlocking { app.db.routineDao().upsert(r) }
        prefs("routine_state").edit(commit = true) { putString("active:${r.id}", """{"dnd":$before}""") }
        notifications.setInterruptionFilter(INTERRUPTION_FILTER_PRIORITY)
    }

    @Test fun aRunningRoutineThatCanNoLongerStartPutsThePhoneBack() {
        val headphones = Routine.of("Music", Trigger.Manual, listOf(Action.Dnd(true)), id = 5).copy(trigger = """{"type":"headphones"}""")
        running(headphones, before = INTERRUPTION_FILTER_ALL)
        update()
        assertEquals(INTERRUPTION_FILTER_ALL, notifications.currentInterruptionFilter)
        val kept = runBlocking { app.db.routineDao().get(5)!! }
        assertEquals("Music", kept.name)
        assertEquals(Trigger.Manual, kept.parsedTrigger)
        assertEquals(listOf(Action.Dnd(true)), kept.parsedActions)
    }

    private fun windDownTurnedItOn() {
        prefs("routines").edit(commit = true) { putBoolean("dndByUs", true) }
        notifications.setInterruptionFilter(INTERRUPTION_FILTER_PRIORITY)
    }

    @Test fun windDownsSilenceEnds() {
        windDownTurnedItOn()
        update()
        assertEquals(INTERRUPTION_FILTER_ALL, notifications.currentInterruptionFilter)
    }

    @Test fun aModeThePersonChoseSinceStays() {
        windDownTurnedItOn()
        notifications.setInterruptionFilter(INTERRUPTION_FILTER_ALARMS)
        update()
        assertEquals(INTERRUPTION_FILTER_ALARMS, notifications.currentInterruptionFilter)
    }

    @Test fun silenceThatWasNotOursStays() {
        notifications.setInterruptionFilter(INTERRUPTION_FILTER_PRIORITY)
        update()
        assertEquals(INTERRUPTION_FILTER_PRIORITY, notifications.currentInterruptionFilter)
    }

    /** Wind Down first, then a bedtime routine: the routine remembered "it was already on". */
    @Test fun aBedtimeRoutineStillRunningKeepsTheSilenceUntilItEnds() = runBlocking {
        val now = LocalTime.now().toSecondOfDay() / 60
        val bedtime = Routine.of("Bedtime", Trigger.Time((now + 1380) % 1440, (now + 60) % 1440), listOf(Action.Dnd(true)), id = 6)
        windDownTurnedItOn()
        running(bedtime, before = INTERRUPTION_FILTER_PRIORITY)
        update()
        assertEquals("still bedtime", INTERRUPTION_FILTER_PRIORITY, notifications.currentInterruptionFilter)
        RoutineEngine.putBack(app, bedtime)
        assertEquals("morning", INTERRUPTION_FILTER_ALL, notifications.currentInterruptionFilter)
    }

    // ── What Habit saved ────────────────────────────────────────────────────

    @Test fun habitsHistoryIsDeleted() {
        val gone = listOf("offgrid", "offgrid_scheduler", "focus", "progress", "daily_counters", "routines")
        gone.forEach { prefs(it).edit(commit = true) { putInt("xp", 7) } }
        assertTrue(gone.all { file(it).exists() })
        update()
        assertEquals(emptyList<String>(), gone.filter { file(it).exists() })
    }

    @Test fun settingsKeepWhatThePlannerUses() {
        prefs("settings").edit(commit = true) {
            clear()
            putString("theme", "LIGHT"); putBoolean("deviceCal", true); putString("backupFolder", "content://mine"); putBoolean("xpencDuesOn", false)
            listOf("gw", "ld", "ldSettings", "wd", "wdDnd", "eye", "dynamic").forEach { putBoolean(it, true) }
            listOf("gwPause", "gwPass", "emQuota", "emMin", "ldStart", "ldEnd", "ldDays", "wdStart", "wdEnd").forEach { putInt(it, 5) }
            putStringSet("gwList", setOf("com.a"))
        }
        update()
        assertEquals(
            PlanrSettings(themeMode = ThemeMode.LIGHT, deviceCalendar = true, autoBackupFolder = "content://mine", xpencDues = false),
            SettingsStore(app).current,
        )
        assertEquals(setOf("theme", "deviceCal", "backupFolder", "xpencDuesOn"), prefs("settings").all.keys - HabitCleanup.DONE)
    }

    @Test fun habitsNotificationTypesDisappearFromAndroidsSettings() {
        listOf("reminders", "progress").forEach {
            notifications.createNotificationChannel(NotificationChannel(it, it, NotificationManager.IMPORTANCE_LOW))
        }
        update()
        assertNull(notifications.getNotificationChannel("reminders"))
        assertNull(notifications.getNotificationChannel("progress"))
        assertEquals(setOf("alarms", "tasks", "routines", "taps", "ai"), notifications.notificationChannels.map { it.id }.toSet())
    }

    // ── Once ────────────────────────────────────────────────────────────────

    @Test fun runsOnce() {
        update()
        prefs("routines").edit(commit = true) { putBoolean("dndByUs", true) }
        notifications.setInterruptionFilter(INTERRUPTION_FILTER_PRIORITY)
        update()
        assertEquals(INTERRUPTION_FILTER_PRIORITY, notifications.currentInterruptionFilter)
        assertTrue(file("routines").exists())
    }

    /** Alarms are registered again after this, so a routine must already be what it will be. */
    @Test fun startingPlanrTidiesUpBeforeRoutinesAreChecked() = runBlocking {
        val charging = Routine.of("Desk", Trigger.Manual, listOf(Action.Dnd(true)), id = 8).copy(trigger = """{"type":"charging"}""")
        app.db.routineDao().upsert(charging)
        PlanrApp.startUp(app)
        assertEquals(Trigger.Manual, app.db.routineDao().get(8)!!.parsedTrigger)
        assertFalse(app.db.routineDao().get(8)!!.trigger.contains("charging"))
        RoutineEngine.handleNow(RoutineEvent.Evaluate)
    }
}
