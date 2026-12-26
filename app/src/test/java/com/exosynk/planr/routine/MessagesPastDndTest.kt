package com.exosynk.planr.routine

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.NotificationManager.IMPORTANCE_HIGH
import android.app.NotificationManager.INTERRUPTION_FILTER_ALL
import android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY
import android.net.wifi.WifiManager
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.FakeChannels
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.hasApp
import com.exosynk.planr.onScreen
import com.exosynk.planr.phone.FakeBluetooth
import com.exosynk.planr.phone.FakeDevices
import com.exosynk.planr.phone.FakeSound
import com.exosynk.planr.phone.FakeWifi
import com.exosynk.planr.phone.PairedDevices
import com.exosynk.planr.settle
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDateTime

/**
 * While Do Not Disturb is on, plain Android shows no message at all that isn't allowed to disturb, not even in its list.
 * A routine that turns it on itself still has something to say: which switch needs a tap, or that the speaker didn't connect.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class, shadows = [FakeSound::class, FakeBluetooth::class, FakeWifi::class, FakeChannels::class])
@Suppress("DEPRECATION") // Switching Wi-Fi, which here stands for the person.
class MessagesPastDndTest {

    private val app = ApplicationProvider.getApplicationContext<PlanrApp>()
    private val nm = app.getSystemService(NotificationManager::class.java)
    private val wifi = app.getSystemService(WifiManager::class.java)
    private val devices = FakeDevices(app)
    private var phone = PhoneNow(LocalDateTime.of(2026, 11, 9, 12, 0))

    @Before fun ready() {
        app.settle()
        RoutineEngine.look = { phone }
        PairedDevices.patience = 300
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        shadowOf(nm).setNotificationPolicyAccessGranted(true)
        wifi.isWifiEnabled = true
        app.onScreen(false)
    }

    @After fun theRealPhoneAgain() {
        RoutineEngine.look = PhoneNow::read
        PairedDevices.patience = 8_000
    }

    private suspend fun bedtime(vararg steps: Action) {
        Routines.save(app, Routine.of("Bedtime", Trigger.Time(22 * 60, 7 * 60), steps.toList(), id = 5))
        time(22)
    }

    private suspend fun time(hour: Int) {
        phone = phone.copy(time = phone.time.withHour(hour))
        RoutineEngine.handleNow(RoutineEvent.Evaluate)
    }

    private val shown get() = shadowOf(nm).allNotifications
    private val Notification.title get() = extras.getCharSequence(Notification.EXTRA_TITLE).toString()
    private val Notification.channel get() = nm.getNotificationChannel(channelId)

    @Test fun whatItSaysGetsThroughWithoutASound() = runBlocking {
        app.hasApp("com.music", "Music")
        devices.pair("00:11:22:33:44:01", "JBL Flip", near = false)
        // What is shown already goes too once Do Not Disturb is on, so it makes no difference what comes first.
        bedtime(Action.Notify("Sleep well"), Action.Dnd(true), Action.Wifi(false), Action.OpenApp("com.music"), Action.TodayBrief, Action.ConnectDevice("00:11:22:33:44:01", "JBL Flip"))
        assertEquals(INTERRUPTION_FILTER_PRIORITY, nm.currentInterruptionFilter)
        assertEquals(setOf("PLANR routine", "Bedtime", "Open Music", "Your day", "JBL Flip didn't connect"), shown.map { it.title }.toSet())
        shown.forEach {
            assertTrue(it.title, it.channel.canBypassDnd())
            assertEquals("it shows, as the others that need a tap do", IMPORTANCE_HIGH, it.channel.importance)
            assertTrue("nobody is woken", it.channel.sound == null && !it.channel.shouldVibrate())
        }
    }

    /** Do Not Disturb is over by then, and a sound is welcome. */
    @Test fun atItsEndItSpeaksAsAnyOther() = runBlocking {
        bedtime(Action.Dnd(true), Action.Wifi(false))
        wifi.isWifiEnabled = false
        time(7)
        assertEquals(INTERRUPTION_FILTER_ALL, nm.currentInterruptionFilter)
        assertEquals(listOf("taps"), shown.map { it.channelId })
    }

    /** Whoever turned it on themselves, or with another routine, wants quiet. */
    @Test fun othersRespectIt() = runBlocking {
        nm.setInterruptionFilter(INTERRUPTION_FILTER_PRIORITY)
        bedtime(Action.Wifi(false), Action.Notify("Sleep well"))
        assertEquals(setOf("taps", "routines"), shown.map { it.channelId }.toSet())
        assertTrue(shown.none { it.channel.canBypassDnd() })
    }

    @Test fun oneThatTurnsItOffNeedsNoWayAroundIt() = runBlocking {
        bedtime(Action.Dnd(false), Action.Notify("Good morning"))
        assertEquals(listOf("routines"), shown.map { it.channelId })
    }

    /** Then it doesn't turn it on either, so its messages are as loud as ever. */
    @Test fun withoutTheRightToDoNotDisturbNothingChanges() = runBlocking {
        shadowOf(nm).setNotificationPolicyAccessGranted(false)
        bedtime(Action.Dnd(true), Action.Notify("Sleep well"))
        assertEquals(listOf("routines"), shown.map { it.channelId })
        assertFalse("nobody sees a kind of message in Android's settings that never comes", nm.notificationChannels.any { it.canBypassDnd() })
    }
}
