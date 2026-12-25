package com.exosynk.planr.data

import android.app.NotificationManager
import android.app.NotificationManager.INTERRUPTION_FILTER_ALL
import android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.routine.Action
import com.exosynk.planr.routine.Routine
import com.exosynk.planr.routine.RoutineEngine
import com.exosynk.planr.routine.Trigger
import com.exosynk.planr.settle
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Restoring a backup on a phone that is in use. */
@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class)
class BackupManagerTest {

    private val app = ApplicationProvider.getApplicationContext<PlanrApp>()
    private val planned = """"reminders":[{"id":7,"title":"Call"}]"""

    @Before fun startUpIsOver() = app.settle()

    private fun restore(json: String) = runBlocking { BackupManager.restore(app, json) }

    @Test fun whatWasPlannedReplacesWhatIsHere() {
        runBlocking { app.db.reminderDao().upsert(Reminder(id = 1, title = "Old", createdAt = 1)) }
        restore("""{"format":"planr-backup","version":2,"shields":[{"packageName":"com.x"}],$planned}""")
        assertEquals(listOf("Call"), runBlocking { app.db.reminderDao().getAll().map { it.title } })
    }

    /** The folder is a permission on this phone, and dues depend on the apps installed here. */
    @Test fun theLookComesFromTheFileAndTheRestStays() {
        app.settings.edit { PlanrSettings(ThemeStyle.GLASS, ThemeMode.SYSTEM, deviceCalendar = true, autoBackupFolder = "content://mine", xpencDues = false) }
        restore("""{"format":"planr-backup","version":3,"settings":{"themeStyle":"NOIR","themeMode":"DARK"},$planned}""")
        val expected = PlanrSettings(ThemeStyle.NOIR, ThemeMode.DARK, deviceCalendar = true, autoBackupFolder = "content://mine", xpencDues = false)
        assertEquals(expected, app.settings.current)
        assertEquals("saved too", expected, SettingsStore(app).current)
    }

    @Test fun aRunningRoutineThatIsReplacedPutsThePhoneBack() {
        val nm = app.getSystemService(NotificationManager::class.java)
        shadowOf(nm).setNotificationPolicyAccessGranted(true)
        nm.setInterruptionFilter(INTERRUPTION_FILTER_PRIORITY)
        runBlocking { app.db.routineDao().upsert(Routine.of("Night", Trigger.Time(0, 0), listOf(Action.Dnd(true)), id = 4)) }
        app.getSharedPreferences("routine_state", 0).edit(commit = true) { putString("active:4", """{"dnd":$INTERRUPTION_FILTER_ALL}""") }
        restore("""{"format":"planr-backup","version":3,"routines":[],$planned}""")
        assertEquals(INTERRUPTION_FILTER_ALL, nm.currentInterruptionFilter)
        assertEquals(emptySet<Long>(), RoutineEngine.activeIds(app))
    }
}
