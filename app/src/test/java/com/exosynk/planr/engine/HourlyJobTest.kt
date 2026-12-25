package com.exosynk.planr.engine

import android.app.NotificationManager
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.data.AutoBackup
import com.exosynk.planr.routine.Action
import com.exosynk.planr.routine.Routine
import com.exosynk.planr.routine.RoutineEngine
import com.exosynk.planr.routine.Trigger
import com.exosynk.planr.settle
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Backups, XPENC's dues, widgets and routine windows used to lean on Habit's service. */
@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class)
class HourlyJobTest {

    private val app = ApplicationProvider.getApplicationContext<PlanrApp>()
    private val jobs = app.getSystemService(JobScheduler::class.java)

    /** PLANR also checks its routines when it starts. */
    @Before fun startUpIsOver() = app.settle()

    private fun planned(): List<JobInfo> = jobs.allPendingJobs.filter { it.id == HourlyJob.ID }

    @Test
    fun startingPlanrPlansOneRunAnHourThatSurvivesARestart() {
        val job = planned().single()
        assertTrue(job.isPeriodic)
        assertEquals(60 * 60_000L, job.intervalMillis)
        assertTrue(job.isPersisted)
    }

    @Test
    fun needsNothingFromTheNetwork() {
        assertEquals(null, planned().single().requiredNetwork)
    }

    /** Planning it again would restart its hour, so an hour might never pass for someone who opens PLANR a lot. */
    @Test
    fun planningTwiceKeepsTheFirst() {
        val first = planned().single()
        HourlyJob.schedule(app)
        assertTrue("planned again", planned().single() === first)
    }

    @Test
    fun onlyAndroidMayStartIt() {
        val info = app.packageManager.getServiceInfo(ComponentName(app, HourlyJob::class.java), 0)
        assertEquals("android.permission.BIND_JOB_SERVICE", info.permission)
    }

    /** Runs the job the way Android does, until it says it's done. */
    private fun anHourPasses() = runBlocking {
        val job = Robolectric.setupService(HourlyJob::class.java)
        assertTrue("finished before it started", job.onStartJob(null))
        withTimeout(10_000) { while (!shadowOf(job).isJobFinished) delay(20) }
    }

    @Test
    fun backsUpOnceAFolderIsChosen() {
        anHourPasses()
        assertEquals("there's no folder to write to yet", null, AutoBackup.lastError(app))

        app.settings.update(app.settings.current.copy(autoBackupFolder = "content://nowhere/tree/backups"))
        anHourPasses()
        assertNotNull("never tried", AutoBackup.lastError(app))
    }

    /** If the alarm for a window's end is lost, the phone must not stay silent for good. */
    @Test
    fun aWindowWhoseEndWasMissedIsPutBack() = runBlocking {
        val notifications = app.getSystemService(NotificationManager::class.java)
        shadowOf(notifications).setNotificationPolicyAccessGranted(true)
        notifications.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        val now = java.time.LocalTime.now()
        val anHourAgo = Trigger.Time(now.minusHours(2).toSecondOfDay() / 60, now.minusHours(1).toSecondOfDay() / 60)
        app.db.routineDao().upsert(Routine.of("Quiet", anHourAgo, listOf(Action.Dnd(true)), true, id = 5))
        app.getSharedPreferences("routine_state", Context.MODE_PRIVATE)
            .edit(commit = true) { putString("active:5", """{"dnd":${NotificationManager.INTERRUPTION_FILTER_ALL}}""") }

        anHourPasses()

        withTimeout(5_000) { while (5L in RoutineEngine.activeIds(app)) delay(20) }
        assertEquals(NotificationManager.INTERRUPTION_FILTER_ALL, notifications.currentInterruptionFilter)
    }
}
