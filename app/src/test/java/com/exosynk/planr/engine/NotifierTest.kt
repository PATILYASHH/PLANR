package com.exosynk.planr.engine

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.alarm.AlarmService
import com.exosynk.planr.alarm.DismissChallenge
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderContact
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.settle
import com.exosynk.planr.use24Hours
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime

/** Notifications say the same things as PLANR's screens: "Stop" stops, "Done" marks as done, and times are as the phone writes them. */
@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class)
class NotifierTest {

    private val app = ApplicationProvider.getApplicationContext<PlanrApp>()
    private val shown get() = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications

    @Before fun ready() {
        app.settle()
        app.use24Hours(true)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    private val Notification.title get() = extras.getCharSequence(Notification.EXTRA_TITLE).toString()
    private val Notification.text get() = extras.getCharSequence(Notification.EXTRA_TEXT).toString()
    private val Notification.buttons get() = actions.orEmpty().map { it.title.toString() }

    private val tomorrow = LocalDate.now().plusDays(1).atTime(18, 0)

    /** A routine with two messages, or two steps on a computer, says both, however quickly it goes. */
    @Test fun noMessageTakesThePlaceOfAnother() {
        repeat(40) { Notifier.routine(app, "Message $it", pastDnd = false) }
        assertEquals((0 until 40).map { "Message $it" }.toSet(), shown.map { it.text }.toSet())
    }

    @Test fun aReminder() {
        val mum = Reminder(title = "Call Mum", notes = "Sunday lunch", dueAt = ReminderTime.toMillis(tomorrow)).withContact(ReminderContact("Mum", "5550100"))
        Notifier.reminder(app, mum, early = false)
        assertEquals(listOf("Call Mum", "Sunday lunch", "Call Mum", "Done", "Snooze 10 min"), shown.single().run { listOf(title, text) + buttons })
    }

    @Test fun aReminderAheadOfTimeSaysWhenItIsDue() {
        Notifier.reminder(app, Reminder(title = "Exam", dueAt = ReminderTime.toMillis(tomorrow)), early = true)
        assertEquals("Coming up: Exam" to "Due tomorrow at 18:00", shown.single().run { title to text })
        app.use24Hours(false)
        Notifier.reminder(app, Reminder(title = "Exam", dueAt = ReminderTime.toMillis(tomorrow)), early = true)
        assertEquals("Due tomorrow at 6:00 PM", shown.single().text)
    }

    @Test fun aSnoozedAlarm() {
        Notifier.alarmSnoozed(app, 1, "Gym", ReminderTime.toMillis(LocalDate.now().atTime(7, 10)))
        assertEquals(listOf("Gym snoozed", "Rings again at 07:10", "Don't ring again"), shown.single().run { listOf(title, text) + buttons })
    }

    /** What the notification of a ringing [kind] says, read before it stops. */
    private fun ringing(kind: AlarmService.Kind, id: Long): Notification {
        val service = Robolectric.buildService(AlarmService::class.java).create()
        fun ask(action: String) = service.get().onStartCommand(Intent(app, AlarmService::class.java).setAction(action).putExtra("kind", kind.name).putExtra("id", id), 0, 1)
        try {
            ask(AlarmService.ACTION_RING)
            val until = System.currentTimeMillis() + 5_000
            while (AlarmService.ringing.value == null && System.currentTimeMillis() < until) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(10) }
            return shadowOf(service.get()).lastForegroundNotification
        } finally {
            ask(AlarmService.ACTION_DISMISS)
            AlarmService.clearBrief()
            service.destroy()
        }
    }

    @Test fun whatRings() {
        fun save(alarm: Alarm) = runBlocking { app.db.alarmDao().upsert(alarm) }
        val gym = ringing(AlarmService.Kind.ALARM, save(Alarm(label = "Gym", hour = 7, daysMask = 0b1111111)))
        assertEquals(listOf("Gym", "Snooze", "Stop"), listOf(gym.title) + gym.buttons)
        assertTrue(gym.text, Regex("""\d\d:\d\d""").matches(gym.text))
        val sums = ringing(AlarmService.Kind.ALARM, save(Alarm(label = "Work", hour = 7, daysMask = 0b1111111, dismissChallenge = DismissChallenge.MATH.name)))
        assertEquals("the sums are on the screen", listOf("Snooze"), sums.buttons)
        val milk = ringing(AlarmService.Kind.REMINDER, runBlocking { app.db.reminderDao().upsert(Reminder(title = "Buy milk", dueAt = ReminderTime.toMillis(LocalDateTime.now()))) })
        assertEquals(listOf("Buy milk", "Snooze", "Done"), listOf(milk.title) + milk.buttons)
    }
}
