package com.exosynk.planr.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.alarm.AlarmRingActivity
import com.exosynk.planr.alarm.AlarmService
import com.exosynk.planr.alarm.AlarmService.Kind
import com.exosynk.planr.alarm.AlarmService.Ring
import com.exosynk.planr.alarm.DismissChallenge
import com.exosynk.planr.alarm.MorningBrief
import com.exosynk.planr.alarm.RingScreen
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderContact
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.reminder.said
import com.exosynk.planr.settle
import com.exosynk.planr.ui.theme.ClassicDark
import com.exosynk.planr.use24Hours
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime

/** What fills the screen when an alarm or a reminder rings, and the plan of the day after it. */
@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class)
class RingScreenTest {

    @get:Rule val phone = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<PlanrApp>()
    private val now = LocalDateTime.of(2026, 12, 25, 6, 30) // a Friday
    private val happened = mutableListOf<String>()

    @Before fun ready() {
        app.settle()
        app.use24Hours(true)
    }

    private val alarm = Ring(
        Kind.ALARM, id = 1, title = "06:30", subtitle = "Morning run", canSnooze = true, snoozeMinutes = 10, snoozesLeft = 2,
        challenge = DismissChallenge.NONE, morningBrief = false,
    )
    private val sums = alarm.copy(challenge = DismissChallenge.MATH)
    private val reminder = alarm.copy(
        kind = Kind.REMINDER, title = "Plan Sunday lunch", subtitle = "Ask what to bring", snoozesLeft = null, contact = ReminderContact("Mum", "5550100"),
    )

    private fun screen(ring: Ring): @Composable () -> Unit =
        { RingScreen(ring, onSnooze = { happened += "snooze" }, onStop = { happened += "stop" }, onReach = { happened += it.said }, clock = { now }) }

    private fun ring(ring: Ring, check: () -> Unit) = phone.show(ClassicDark, content = screen(ring), check = check)

    private fun control(name: String) = phone.onNodeWithContentDescription(name)

    /** Puts a finger on it and lets go [dp] further up. */
    private fun pull(name: String, dp: Int, letGo: Boolean = true) = control(name).performTouchInput {
        down(center)
        repeat(10) { moveBy(Offset(0f, -dp.dp.toPx() / 10)) }
        if (letGo) up()
    }

    // ── Snooze and Stop ─────────────────────────────────────────────────

    @Test fun oneTapSnoozes() = ring(alarm) {
        control("Snooze, 10 minutes, 2 left").performClick()
        assertEquals(listOf("snooze"), happened)
    }

    @Test fun stopAsksForASecondTap() = ring(alarm) {
        phone.onNodeWithText("Tap twice or drag").assertIsDisplayed()
        control("Stop").performClick()
        assertEquals("a sleepy touch doesn't end it", emptyList<String>(), happened)
        phone.onNodeWithText("Tap again to stop").assertIsDisplayed()
        control("Stop").performClick()
        assertEquals(listOf("stop"), happened)
    }

    @Test fun aSleepyTouchIsForgottenAfterAWhile() = ring(alarm) {
        control("Stop").performClick()
        phone.onNodeWithText("Tap again to stop").assertIsDisplayed()
        phone.mainClock.advanceTimeBy(6_000)
        phone.onNodeWithText("Tap twice or drag").assertIsDisplayed()
        control("Stop").performClick()
        assertEquals(emptyList<String>(), happened)
    }

    @Test fun aScreenReaderOrASwitchNeedsOneAction() = ring(alarm) {
        control("Stop").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf("stop"), happened)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun aKeyIsEnough() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        ring(alarm) {
            control("Stop").requestFocus()
            control("Stop").performKeyInput { pressKey(Key.Enter) }
            assertEquals(listOf("stop"), happened)
        }
    }

    @Test fun bothCanBeDragged() = ring(alarm) {
        pull("Stop", 100, letGo = false)
        phone.onNodeWithText("Let go to stop").assertIsDisplayed()
        assertEquals(emptyList<String>(), happened)
        control("Stop").performTouchInput { up() }
        assertEquals(listOf("stop"), happened)
        pull("Snooze, 10 minutes, 2 left", 100)
        assertEquals(listOf("stop", "snooze"), happened)
    }

    @Test fun aDragThatIsTakenBackDoesNothing() = ring(alarm) {
        pull("Snooze, 10 minutes, 2 left", 50)
        control("Stop").performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, -10.dp.toPx())) }
            repeat(10) { moveBy(Offset(0f, 10.dp.toPx())) }
            up()
        }
        assertEquals(emptyList<String>(), happened)
        phone.onNodeWithText("Tap twice or drag").assertIsDisplayed()
    }

    @Test fun anUnsteadyFingerStillTaps() = ring(alarm) {
        pull("Snooze, 10 minutes, 2 left", 14)
        assertEquals(listOf("snooze"), happened)
    }

    @Test fun withNothingToSnoozeThereIsOnlyStop() = ring(alarm.copy(canSnooze = false, snoozesLeft = 0)) {
        assertEquals(emptyList<String>(), phone.spoken().filter { "nooze" in it })
        control("Stop").assertIsDisplayed()
    }

    // ── What rings ──────────────────────────────────────────────────────

    @Test fun anAlarmSaysTheTimeAndItsName() {
        ring(alarm) {
            assertEquals(listOf("Alarm", "06:30", "Friday 25 December", "Morning run", "Stop", "Snooze, 10 minutes, 2 left"), phone.spoken())
        }
        ring(alarm.copy(subtitle = "Alarm", snoozesLeft = null)) {
            assertEquals("once is enough", listOf("Alarm", "06:30", "Friday 25 December", "Stop", "Snooze, 10 minutes"), phone.spoken())
        }
        ring(alarm.copy(kind = Kind.TEST, subtitle = "Test alarm", canSnooze = false)) { assertEquals("Test alarm", phone.spoken().first()) }
        app.use24Hours(false)
        ring(alarm) { phone.onNodeWithText("6:30 AM").assertIsDisplayed() }
    }

    @Test fun aReminderIsDoneInsteadOfStopped() = ring(reminder) {
        assertEquals(
            listOf("Reminder", "06:30", "Friday 25 December", "Plan Sunday lunch", "Ask what to bring", "Call Mum", "Done", "Snooze, 10 minutes"),
            phone.spoken(),
        )
        control("Done").performClick()
        phone.onNodeWithText("Tap again to mark it done").assertIsDisplayed()
        phone.press("Call Mum")
        assertEquals(listOf("Call Mum"), happened)
    }

    // ── Sums ────────────────────────────────────────────────────────────

    /** The answer to the sum that is on the screen. */
    private fun answer(): Int {
        val (a, how, b) = Regex("""(\d+) (plus|times) (\d+)""").matchEntire(phone.spoken().single { "plus" in it || "times" in it })!!.destructured
        return if (how == "plus") a.toInt() + b.toInt() else a.toInt() * b.toInt()
    }

    @Test fun threeSumsStopIt() = ring(sums) {
        control("Stop, solve 3 sums").performClick()
        for (n in 1..3) {
            assertEquals(emptyList<String>(), happened)
            phone.onNodeWithText("Sum $n of 3").assertExists()
            phone.type("Your answer", "${answer()}")
            phone.press("Check")
        }
        assertEquals(listOf("stop"), happened)
    }

    @Test fun aWrongAnswerSaysSo() = ring(sums) {
        control("Stop, solve 3 sums").performClick()
        phone.type("Your answer", "${answer() + 1}")
        phone.press("Check")
        assertTrue(phone.spoken().toString(), phone.spoken().any { "Not quite. Try again." in it })
        phone.onNodeWithText("Sum 1 of 3").assertExists()
        phone.type("Your answer", "${answer()}")
        phone.press("Check")
        phone.onNodeWithText("Sum 2 of 3").assertExists()
        assertEquals(emptyList<String>(), happened)
    }

    @Test fun whoCannotCountYetCanStillSnooze() = ring(sums) {
        control("Stop, solve 3 sums").performClick()
        phone.press("Back")
        control("Snooze, 10 minutes, 2 left").performClick()
        assertEquals(listOf("snooze"), happened)
    }

    // ── The day after it ────────────────────────────────────────────────

    private fun save(title: String, at: LocalDateTime, allDay: Boolean = false) =
        runBlocking { app.db.reminderDao().upsert(Reminder(title = title, dueAt = ReminderTime.toMillis(at), allDay = allDay)) }

    private fun saved(id: Long) = runBlocking { app.db.reminderDao().get(id)!! }

    private val brief: @Composable () -> Unit = { MorningBrief({ happened += "start" }, clock = { now }) }

    @Test fun theDayAfterIt() {
        val rent = save("Pay the rent", now.minusDays(2))
        save("Call Mum", now.withHour(18).withMinute(0))
        save("Buy milk", now.toLocalDate().atStartOfDay(), allDay = true)
        runBlocking { app.db.alarmDao().upsert(Alarm(label = "Gym", hour = 7, daysMask = 0b1111111)) }
        phone.show(ClassicDark, content = brief) {
            phone.waitTillShown("Pay the rent")
            assertEquals(
                listOf(
                    "Good morning", "Friday 25 December", "Your reminders",
                    "Overdue, Pay the rent", "Mark Pay the rent as done", "All day, Buy milk", "Mark Buy milk as done", "18:00, Call Mum", "Mark Call Mum as done",
                    "Next alarm", "Gym, Today at 07:00", "Start my day",
                ),
                phone.spoken(),
            )
            phone.press("Mark Pay the rent as done")
            phone.waitTill { saved(rent).completed }
            phone.press("Mark Pay the rent as not done")
            phone.waitTill { !saved(rent).completed }
            phone.press("Start my day")
            assertEquals(listOf("start"), happened)
        }
    }

    @Test fun aFreeDay() = phone.show(ClassicDark, content = brief) {
        phone.waitTillShown("Nothing due today")
        assertTrue(phone.gone("Next alarm"))
    }

    // ── From the alarm to the screen ────────────────────────────────────

    @Test fun aTestAlarmFillsTheScreenUntilItIsStopped() {
        val service = Robolectric.buildService(AlarmService::class.java).create()
        fun ask(action: String) = service.get().onStartCommand(android.content.Intent(app, AlarmService::class.java).setAction(action).putExtra("kind", "TEST"), 0, 1)
        ask(AlarmService.ACTION_RING)
        phone.waitTill { AlarmService.ringing.value != null }
        ActivityScenario.launch<AlarmRingActivity>(AlarmRingActivity.intent(app)).use { screen ->
            phone.waitTillShown("Test alarm")
            phone.assertAccessible()
            ask(AlarmService.ACTION_DISMISS)
            var closing = false
            phone.waitTill { screen.onActivity { closing = it.isFinishing }; closing }
        }
        service.destroy()
    }

    // ── Every look ──────────────────────────────────────────────────────

    @Test fun readableAndReachableInEveryLook() {
        save("Pay the electricity bill", now.minusDays(2))
        save("Call Mum", now.withHour(18).withMinute(0))
        app.use24Hours(false)
        listOf(alarm.copy(subtitle = "Medicine and breakfast"), reminder.copy(title = "Physiotherapy appointment"), alarm.copy(canSnooze = false)).forEach { ring ->
            phone.forEachLook(screen(ring)) {
                phone.assertAccessible()
                phone.onNodeWithContentDescription(if (ring.kind == Kind.REMINDER) "Done" else "Stop").performClick()
                phone.assertAccessible()
            }
        }
        phone.forEachLook(screen(sums)) {
            control("Stop, solve 3 sums").performClick()
            phone.press("Check")
            phone.assertAccessible()
        }
        phone.forEachLook(brief) {
            phone.waitTillShown("Call Mum")
            phone.assertAccessible()
        }
    }

    @Test fun drawnInEveryLook() {
        save("Pay the electricity bill", now.minusDays(2))
        save("Buy milk", now.toLocalDate().atStartOfDay(), allDay = true)
        save("Call Mum", now.withHour(18).withMinute(0))
        runBlocking { app.db.alarmDao().upsert(Alarm(label = "Gym", hour = 7, daysMask = 0b1111111)) }
        phone.forEachLook(screen(alarm)) { shot("RingAlarm-${it.id}") }
        phone.forEachLook(screen(alarm.copy(canSnooze = false))) { look -> control("Stop").performClick(); phone.waitForIdle(); shot("RingAgain-${look.id}") }
        phone.forEachLook(screen(reminder)) { shot("RingReminder-${it.id}") }
        phone.forEachLook(screen(sums)) { look -> control("Stop, solve 3 sums").performClick(); phone.press("Check"); shot("RingSums-${look.id}") }
        phone.forEachLook(brief) { phone.waitTillShown("Call Mum"); shot("RingBrief-${it.id}") }
    }
}
