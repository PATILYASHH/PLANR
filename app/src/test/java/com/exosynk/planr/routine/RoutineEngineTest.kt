package com.exosynk.planr.routine

import android.app.NotificationManager
import android.app.NotificationManager.INTERRUPTION_FILTER_ALL
import android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY
import android.content.Context
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.settle
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** A routine that is running has changed the phone. However it stops, the phone must not stay that way. */
@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class)
class RoutineEngineTest {

    private val app = ApplicationProvider.getApplicationContext<PlanrApp>()
    private val notifications = app.getSystemService(NotificationManager::class.java)
    private val bedtime = Trigger.Time(23 * 60, 7 * 60)

    /** The routine turned Do Not Disturb on; before that it was off. */
    @Before fun aRoutineIsHoldingTheSilence() {
        app.settle()
        shadowOf(notifications).setNotificationPolicyAccessGranted(true)
        notifications.setInterruptionFilter(INTERRUPTION_FILTER_PRIORITY)
        app.getSharedPreferences("routine_state", Context.MODE_PRIVATE)
            .edit(commit = true) { putString("active:5", """{"dnd":$INTERRUPTION_FILTER_ALL}""") }
    }

    private fun routine(trigger: Trigger, undo: Boolean = true) =
        Routine.of("Quiet", trigger, listOf(Action.Dnd(true)), undo, id = 5)

    private suspend fun untilItIsForgotten() = withTimeout(5_000) {
        while (5L in RoutineEngine.activeIds(app)) delay(20)
    }

    @Test fun puttingBackRestoresThePhone() = runBlocking {
        RoutineEngine.putBack(app, routine(bedtime))
        assertEquals(INTERRUPTION_FILTER_ALL, notifications.currentInterruptionFilter)
        assertFalse(5L in RoutineEngine.activeIds(app))
    }

    @Test fun puttingBackLeavesThePhoneWhenUndoIsOff() = runBlocking {
        RoutineEngine.putBack(app, routine(bedtime, undo = false))
        assertEquals(INTERRUPTION_FILTER_PRIORITY, notifications.currentInterruptionFilter)
        assertFalse(5L in RoutineEngine.activeIds(app))
    }

    @Test fun aRunningWindowThatBecomesRunByHandLetsGo() = runBlocking {
        app.db.routineDao().upsert(routine(Trigger.Manual))
        RoutineEngine.post(RoutineEvent.Evaluate)
        untilItIsForgotten()
        assertEquals(INTERRUPTION_FILTER_ALL, notifications.currentInterruptionFilter)
    }

    @Test fun deletingARunningRoutineLetsGo() = runBlocking {
        app.db.routineDao().upsert(routine(bedtime))
        Routines.delete(app, 5)
        untilItIsForgotten()
        assertEquals(INTERRUPTION_FILTER_ALL, notifications.currentInterruptionFilter)
    }
}
