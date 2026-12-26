package com.exosynk.planr.ui

import android.app.NotificationManager
import android.provider.Settings
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.alarm.AlarmGroup
import com.exosynk.planr.forgetMessages
import com.exosynk.planr.hasApp
import com.exosynk.planr.nextMessage
import com.exosynk.planr.routine.Action
import com.exosynk.planr.routine.RingerMode
import com.exosynk.planr.routine.Routine
import com.exosynk.planr.routine.RoutineEditor
import com.exosynk.planr.routine.Trigger
import com.exosynk.planr.routine.readyMade
import com.exosynk.planr.settle
import com.exosynk.planr.smart.Drafts
import com.exosynk.planr.ui.theme.ClassicLight
import com.exosynk.planr.use24Hours
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class)
class RoutineFormTest {

    @get:Rule val phone = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<PlanrApp>()
    private val notifications get() = app.getSystemService(NotificationManager::class.java)
    private var left = 0

    @Before fun ready() {
        app.settle()
        app.use24Hours(true)
        shadowOf(notifications).setNotificationPolicyAccessGranted(true)
        app.hasApp("com.music", "Music")
        app.hasApp("com.radio", "Radio")
        forgetMessages()
    }

    @After fun leave() {
        Drafts.routine = null
        forgetMessages()
    }

    /** Without when they last ran: between 23:00 and 07:00 "Bedtime" starts as soon as it is saved. */
    private fun all() = runBlocking { app.db.routineDao().getAll() }.map { it.copy(lastRunAt = 0) }
    private fun save(r: Routine) = runBlocking { app.db.routineDao().upsert(r) }
    private fun group(name: String) = runBlocking { app.db.alarmGroupDao().upsert(AlarmGroup(name = name)) }
    private fun alarm(name: String) = runBlocking { app.db.alarmDao().upsert(Alarm(label = name, hour = 7)) }

    private val bedtime = Routine.of("Bedtime", Trigger.Time(23 * 60, 7 * 60), listOf(Action.Dnd(true), Action.MediaVolume(20)))

    private fun everyStep(group: Long) = listOf(
        Action.Dnd(true), Action.Ringer(RingerMode.VIBRATE), Action.MediaVolume(20), Action.AlarmGroupSwitch(group, false),
        Action.Notify("Pack your bag"), Action.TodayBrief, Action.OpenApp("com.music"),
    )

    @Composable private fun Form(id: Long = 0) = RoutineEditor(Modifier.padding(top = 28.dp), id) { left++ }

    private fun form(id: Long = 0, check: () -> Unit) = phone.show(ClassicLight, height = ALL_OF_IT, content = { Form(id) }) {
        phone.waitTillShown("Save")
        check()
    }

    private fun row(label: String, value: String) = phone.onNode(hasText(label) and hasText(value) and hasClickAction()).assertExists()
    private fun press(vararg names: String) = names.forEach { phone.press(it) }

    // ── Looking ─────────────────────────────────────────────────────────

    @Test fun readableAndReachableInEveryLook() {
        val id = save(bedtime.copy(actions = Routine.of("", Trigger.Manual, everyStep(group("Workdays"))).actions))
        shadowOf(notifications).setNotificationPolicyAccessGranted(false)
        phone.forEachLook({ Form(id) }, ALL_OF_IT) {
            phone.waitTillShown("Workdays off")
            phone.assertAccessible()
        }
    }

    @Test fun drawnInEveryLook() = phone.forEachLook({ remember { Drafts.routine = bedtime }; Form() }) { look ->
        phone.waitTillShown("Save")
        phone.assertAccessible()
        shot("RoutineForm-${look.id}")
        phone.press("Add a step")
        phone.assertAccessible()
        shot("RoutineSteps-${look.id}")
        phone.press("Media volume")
        phone.assertAccessible()
        shot("RoutineVolume-${look.id}")
    }

    @Test fun pickingAnAppInEveryLook() = phone.forEachLook({ Form() }) { look ->
        phone.waitTillShown("Save")
        phone.press("Add a step")
        phone.press("Open an app")
        phone.waitTillShown("Radio")
        phone.assertAccessible()
        shot("RoutineApps-${look.id}")
    }

    @Test fun whatIsSetIsReadOutWithItsName() = form(save(bedtime)) {
        val expected = listOf(
            "Edit routine", "When", "Starts, At a set time", "From, 23:00", "Ends at a set time", "Until, 07:00",
            "Then put things back, Do Not Disturb, sound, volume and alarm groups go back to how they were",
            "Monday", "Sunday", "Then", "Do Not Disturb, On", "Remove: Do Not Disturb", "Media volume, 20%", "Remove: Media volume",
            "Add a step", "Delete routine",
        )
        assertEquals(expected, phone.spoken().filter { it in expected }.distinct())
        phone.find("Monday").assertIsOn()
    }

    // ── Filling it in ───────────────────────────────────────────────────

    @Test fun aNewOneNeedsANameAndAStep() = form {
        phone.onNodeWithText("New routine").assertIsDisplayed()
        row("Starts", "At a set time")
        row("At", "07:00")
        phone.onNodeWithText("Every day").assertExists()
        assertTrue("nothing to delete yet", phone.gone("Delete routine"))
        phone.onNodeWithText("Save").assertIsNotEnabled()
        phone.type("Name", " Morning ")
        phone.onNodeWithText("Save").assertIsNotEnabled()
        press("Add a step", "Show today's plan")
        phone.onNodeWithText("Save").assertIsEnabled()
        press("Save")
        phone.waitTill { left == 1 }
        val made = all().single()
        assertEquals(Routine.of("Morning", Trigger.Time(7 * 60), listOf(Action.TodayBrief), id = made.id), made)
    }

    @Test fun everyStepCanBeAdded() {
        val workdays = group("Workdays")
        form {
            phone.type("Name", "Everything")
            press("Add a step", "Do Not Disturb", "On")
            press("Add a step", "Sound mode", "Vibrate only")
            press("Add a step", "Media volume")
            phone.find("Volume").performSemanticsAction(SemanticsActions.SetProgress) { it(20f) }
            press("Set 20%")
            press("Add a step", "Turn an alarm group on or off", "Workdays", "Turn off")
            press("Add a step", "Show a message")
            phone.find("Done").assertIsNotEnabled()
            phone.type("Message", "Pack your bag")
            press("Done")
            press("Add a step", "Show today's plan")
            press("Add a step", "Open an app")
            phone.waitTillShown("Radio")
            phone.type("Search apps", "mus")
            assertTrue(phone.gone("Radio"))
            press("Music", "Save")
            phone.waitTill { left == 1 }
            assertEquals(everyStep(workdays), all().single().parsedActions)
        }
    }

    @Test fun aStepCanBeChangedAndTakenOut() = form(save(bedtime)) {
        press("Do Not Disturb", "Off")
        row("Do Not Disturb", "Off")
        press("Remove: Media volume")
        assertTrue(phone.gone("Media volume"))
        press("Save")
        phone.waitTill { left == 1 }
        assertEquals(listOf(Action.Dnd(false)), all().single().parsedActions)
    }

    @Test fun aGroupOfAlarmsCanBeMadeOnTheWay() = form {
        press("Add a step", "Turn an alarm group on or off", "New group")
        phone.type("Name", "Holidays")
        press("Save group")
        phone.waitTillShown("Turn off")
        press("Turn off")
        row("Turn an alarm group on or off", "Holidays off")
    }

    @Test fun fromOneTimeToAnother() = form(save(bedtime.copy(name = "Quiet", trigger = Routine.of("", Trigger.Time(7 * 60), emptyList()).trigger))) {
        assertTrue(phone.gone("Until"))
        press("At", "Hour 21", "Minute 30", "Set 21:30", "Ends at a set time")
        row("From", "21:30")
        row("Until", "05:30")
        press("Until", "Hour 6", "Minute 0", "Set 06:00", "Then put things back", "Saturday", "Sunday", "Save")
        phone.waitTill { left == 1 }
        val r = all().single()
        assertEquals(Trigger.Time(21 * 60 + 30, 6 * 60, 0b0011111) to false, r.parsedTrigger to r.undoOnEnd)
    }

    /** Without a day it would never start, and an end at its start is no end. */
    @Test fun whatWouldNeverWorkCannotBeSet() = form(save(bedtime.copy(trigger = Routine.of("", Trigger.Time(23 * 60, 7 * 60, 1), emptyList()).trigger))) {
        press("Monday")
        phone.find("Monday").assertIsOn()
        press("Until", "Hour 23", "Set 23:00")
        row("Until", "07:00")
        phone.onNodeWithText("It can't end when it starts.").assertExists()
    }

    @Test fun afterAnAlarm() {
        val wakeUp = alarm("Wake up")
        form(save(bedtime)) {
            press("Starts", "When you stop an alarm")
            row("Alarm", "Any alarm")
            for (gone in listOf("From", "Until", "Monday", "Then put things back")) assertTrue(gone, phone.gone(gone))
            press("Alarm", "Wake up, 07:00")
            row("Alarm", "Wake up, 07:00")
            press("Save")
            phone.waitTill { left == 1 }
            assertEquals(Trigger.AlarmDismissed(wakeUp), all().single().parsedTrigger)
        }
    }

    @Test fun anAlarmThatIsDeletedMeanwhileIsNoticed() = form(save(Routine.of("Up", Trigger.AlarmDismissed(99), listOf(Action.TodayBrief)))) {
        phone.waitTillShown("The alarm it waits for is deleted, so it won't start. Pick another one.")
        press("Alarm", "Any alarm")
        assertTrue(phone.gone("The alarm it waits for is deleted, so it won't start. Pick another one."))
    }

    // ── By hand ─────────────────────────────────────────────────────────

    @Test fun byHand() = form(save(bedtime)) {
        press("Starts", "When you run it")
        phone.onNodeWithText("Run it with its button in Routines.").assertExists()
        press("Save")
        phone.waitTill { left == 1 }
        assertEquals(Trigger.Manual, all().single().parsedTrigger)
    }

    /** It had no switch, so nobody could know that it was off. */
    @Test fun oneThatWasRunByHandStartsByItselfFromNowOn() = form(save(Routine.of("Desk", Trigger.Manual, listOf(Action.TodayBrief), enabled = false))) {
        press("Starts", "At a set time", "Save")
        phone.waitTill { left == 1 }
        assertTrue(all().single().enabled)
    }

    @Test fun oneThatIsOffStaysOff() = form(save(bedtime.copy(enabled = false))) {
        phone.type("Name", "Night")
        press("Save")
        phone.waitTill { left == 1 }
        assertFalse(all().single().enabled)
    }

    // ── What the phone must allow ───────────────────────────────────────

    @Test fun silenceNeedsToBeAllowed() {
        shadowOf(notifications).setNotificationPolicyAccessGranted(false)
        form {
            press("Add a step", "Sound mode", "Vibrate only")
            assertTrue(phone.gone("Fix: Do Not Disturb"))
            press("Sound mode", "Sound off", "Fix: Do Not Disturb")
            assertEquals(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS, shadowOf(app).nextStartedActivity.action)
        }
    }

    // ── Leaving ─────────────────────────────────────────────────────────

    @Test fun aReadyMadeOneComesWithItsSteps() {
        val idea = readyMade(app).single { it.routine.name == "Bedtime" }.routine
        Drafts.routine = idea
        form {
            row("Do Not Disturb", "On")
            row("From", "23:00")
            press("Save")
            phone.waitTill { left == 1 }
            assertEquals(idea.copy(id = all().single().id), all().single())
        }
        assertNull("it is only used once", Drafts.routine)
    }

    @Test fun leavingAsksOnlyWhenSomethingWasChanged() = form {
        press("Close")
        assertEquals(1, left)
        press("Monday", "Close")
        phone.onNodeWithText("Discard your changes?").assertIsDisplayed()
        press("Discard")
        assertEquals(2, left)
        assertTrue(all().isEmpty())
    }

    @Test fun deletingItCanBeUndone() = form(save(bedtime)) {
        val before = all().single()
        press("Delete routine")
        phone.waitTill { left == 1 && all().isEmpty() }
        val message = nextMessage()
        assertEquals("Deleted: Bedtime" to "Undo", message.text to message.action)
        message.onAction!!()
        phone.waitTill { all() == listOf(before) }
    }

    @Test fun oneThatIsGoneMeanwhileLeaves() = phone.show(ClassicLight, content = { Form(99) }) { phone.waitTill { left == 1 } }
}
