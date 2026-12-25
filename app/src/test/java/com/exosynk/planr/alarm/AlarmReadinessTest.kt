package com.exosynk.planr.alarm

import android.app.NotificationManager
import android.net.Uri
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.FullScreenAllowance
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.allowAlarms
import com.exosynk.planr.settle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What the phone must allow, or an alarm is late, silent or out of sight. */
@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class, shadows = [FullScreenAllowance::class])
class AlarmReadinessTest {

    private val app = ApplicationProvider.getApplicationContext<PlanrApp>()
    private val notifications = app.getSystemService(NotificationManager::class.java)
    private val me = Uri.parse("package:${app.packageName}")

    @Before fun ready() = app.settle()

    private fun missing() = alarmNeeds(app).filter { !it.ok }
    private fun missing(title: String) = missing().single { it.title == title }

    @Test fun nothingIsMissingOnceEverythingIsAllowed() {
        app.allowAlarms(true)
        assertEquals(emptyList<String>(), missing().map { it.title })
        assertEquals("but all of it is listed", 5, alarmNeeds(app).size)
    }

    @Test fun everythingThatIsMissingLeadsToWhereItIsAllowed() {
        app.allowAlarms(false)
        val expected = listOf(
            "Notifications" to null, // Android asks for this one itself.
            "Alarms on time" to Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
            "Full screen when locked" to Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
            "No battery limits" to Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            "Full screen while in use" to Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        )
        assertEquals(expected, missing().map { it.title to it.fix?.action })
        assertTrue(missing().mapNotNull { it.fix }.all { it.data == me })
        assertEquals("an alarm rings without it", listOf("Full screen while in use"), missing().filter { it.extra }.map { it.title })
    }

    @Test fun notificationsThatWereTurnedOffAreTurnedOnInTheSettings() {
        app.allowAlarms(true)
        shadowOf(notifications).setNotificationsEnabled(false)
        val fix = missing("Notifications").fix!!
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, fix.action)
        assertEquals(app.packageName, fix.getStringExtra(Settings.EXTRA_APP_PACKAGE))
    }

    @Test fun alarmsThatWereMadeQuietAreFound() {
        app.allowAlarms(true)
        notifications.getNotificationChannel("alarms").importance = NotificationManager.IMPORTANCE_LOW
        val fix = missing("Notifications").fix!!
        assertEquals(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, fix.action)
        assertEquals("alarms", fix.getStringExtra(Settings.EXTRA_CHANNEL_ID))
    }
}
