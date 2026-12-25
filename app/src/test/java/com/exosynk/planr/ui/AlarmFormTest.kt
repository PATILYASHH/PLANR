package com.exosynk.planr.ui

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.alarm.AlarmEditor
import com.exosynk.planr.alarm.AlarmGroup
import com.exosynk.planr.alarm.DismissChallenge
import com.exosynk.planr.alarm.VibrationPattern
import com.exosynk.planr.forgetMessages
import com.exosynk.planr.nextMessage
import com.exosynk.planr.settle
import com.exosynk.planr.smart.Drafts
import com.exosynk.planr.ui.theme.ClassicLight
import com.exosynk.planr.use24Hours
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class)
class AlarmFormTest {

    @get:Rule val phone = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<PlanrApp>()
    private val now = LocalDateTime.of(2026, 12, 25, 9, 41) // a Friday
    private var left = 0

    @Before fun ready() {
        app.settle()
        app.use24Hours(true)
        forgetMessages()
    }

    @After fun leave() {
        Drafts.alarm = null
        forgetMessages()
    }

    private fun all() = runBlocking { app.db.alarmDao().getAll() }
    private fun save(a: Alarm) = runBlocking { app.db.alarmDao().upsert(a) }
    private fun group(name: String, on: Boolean = true) = runBlocking { app.db.alarmGroupDao().upsert(AlarmGroup(name = name, enabled = on)) }

    private val wakeUp = Alarm(
        label = "Wake up", hour = 6, minute = 30, daysMask = 0b0011111, volume = 45, readAloud = true,
        vibrationPattern = VibrationPattern.HEARTBEAT.name, snoozeMinutes = 10, snoozeRepeat = 0,
        dismissChallenge = DismissChallenge.MATH.name, morningBrief = true,
    )

    /** The phone's own list of sounds, where this one is picked. */
    private var sound: Uri? = null
    private val asked = mutableListOf<Intent>()
    private val phonesOwn = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                asked += input as Intent
                dispatchResult(requestCode, Activity.RESULT_OK, Intent().putExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, sound))
            }
        }
    }

    @Composable private fun Form(id: Long = 0) = CompositionLocalProvider(LocalActivityResultRegistryOwner provides phonesOwn) {
        AlarmEditor(Modifier.padding(top = 28.dp), id, { left++ }, clock = { now })
    }

    private fun form(id: Long = 0, check: () -> Unit) = phone.show(ClassicLight, height = ALL_OF_IT, content = { Form(id) }) {
        phone.waitTillShown("Save")
        check()
    }

    private fun row(label: String, value: String) = phone.onNode(hasText(label) and hasText(value) and hasClickAction()).assertExists()
    private fun press(vararg names: String) = names.forEach { phone.press(it) }

    // ── Looking ─────────────────────────────────────────────────────────

    @Test fun readableAndReachableInEveryLook() {
        val id = save(wakeUp.copy(groupId = group("Workdays", on = false), enabled = false))
        phone.forEachLook({ Form(id) }, ALL_OF_IT) {
            phone.waitTillShown("Workdays")
            phone.assertAccessible()
        }
    }

    @Test fun drawnInEveryLook() {
        phone.forEachLook({ remember { Drafts.alarm = wakeUp }; Form() }) { look ->
            phone.waitTillShown("Save")
            phone.assertAccessible()
            shot("AlarmForm-${look.id}")
            phone.find("Say the time and name")
            shot("AlarmFormSound-${look.id}")
            phone.find("Group")
            shot("AlarmFormEnd-${look.id}")
        }
    }

    @Test fun whatIsSetIsReadOutWithItsName() = form(save(wakeUp.copy(groupId = group("Workdays")))) {
        phone.waitTillShown("Workdays")
        val expected = listOf(
            "Edit alarm", "When", "Time, 06:30", "Monday", "Sunday", "Rings in 2 days 20 hours 49 minutes",
            "Sound", "Volume", "Start quietly, Gets louder over 30 seconds", "Say the time and name",
            "Vibration", "Vibrate", "Pattern, Heartbeat", "Snoozing", "Snooze", "For, 10 minutes", "How often, As often as you like",
            "Stopping", "To stop it, Solve 3 sums", "More", "Group, Workdays", "Delete alarm",
        )
        assertEquals(expected, phone.spoken().filter { it in expected }.distinct())
        phone.find("Monday").assertIsOn()
        phone.find("Sunday").assertIsOff()
    }

    // ── Filling it in ───────────────────────────────────────────────────

    @Test fun aNewOneRingsTheNextTimeItIsSeven() = form {
        phone.onNodeWithText("New alarm").assertIsDisplayed()
        row("Time", "07:00")
        row("Date", "Tomorrow, 26 December")
        phone.onNodeWithText("Rings in 21 hours 19 minutes").assertExists()
        assertTrue("nothing to delete yet", phone.gone("Delete alarm"))
        press("Save")
        phone.waitTill { left == 1 }
        assertEquals(Alarm(id = all().single().id), all().single())
        assertTrue(nextMessage().text.startsWith("Alarm in "))
    }

    @Test fun everythingThatCanBeSet() {
        val workdays = group("Workdays")
        form {
            phone.type("Name (optional)", "Wake up")
            press("Time", "Hour 6", "Minute 30", "Set 06:30", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday")
            row("Time", "06:30")
            phone.onNodeWithText("Mon to Fri").assertExists()
            assertTrue("it has its days", phone.gone("Date"))
            phone.find("Volume").performSemanticsAction(SemanticsActions.SetProgress) { it(45f) }
            press("Start quietly", "Say the time and name", "Pattern", "Heartbeat", "For", "10 minutes", "How often", "As often as you like")
            press("To stop it", "Solve 3 sums", "Show today's plan after", "Group", "Workdays", "Save")
            phone.waitTill { left == 1 }
            val made = all().single()
            assertEquals(wakeUp.copy(id = made.id, gradualVolume = false, groupId = workdays), made)
        }
    }

    @Test fun whatIsOffHasNothingToSet() = form {
        press("Vibrate", "Snooze")
        for (gone in listOf("Pattern", "For", "How often")) assertTrue(gone, phone.gone(gone))
        press("Save")
        phone.waitTill { left == 1 }
        assertEquals(false to false, all().single().let { it.vibrate to it.snoozeEnabled })
    }

    @Test fun onAnotherDay() = form {
        press("Date", "Monday 28 December")
        row("Date", "Monday, 28 December")
        phone.onNodeWithText("Rings in 2 days 21 hours 19 minutes").assertExists()
        press("Save")
        phone.waitTill { left == 1 }
        assertEquals("2026-12-28", all().single().date)
    }

    /** Seven is over for today, so today can't be meant. */
    @Test fun aTimeThatIsOverForTodayIsForTomorrow() = form {
        press("Date", "Today")
        row("Date", "Tomorrow, 26 December")
        press("Time", "Hour 21", "Set 21:00")
        row("Date", "Today, 25 December")
        press("Save")
        phone.waitTill { left == 1 }
        assertEquals("2026-12-25", all().single().date)
    }

    @Test fun daysTakeThePlaceOfTheDate() = form(save(Alarm(date = "2026-12-28"))) {
        press("Monday", "Save")
        phone.waitTill { left == 1 }
        assertEquals(1 to null, all().single().let { it.daysMask to it.date })
    }

    // ── The sound ───────────────────────────────────────────────────────

    @Test fun aSoundIsPickedFromThePhonesOwn() = form {
        sound = Uri.parse("content://media/ringtone/5")
        row("Sound", "The phone's alarm sound")
        press("Sound")
        assertEquals(RingtoneManager.ACTION_RINGTONE_PICKER, asked.single().action)
        assertEquals(RingtoneManager.TYPE_ALARM, asked.single().getIntExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, 0))
        press("Save")
        phone.waitTill { left == 1 }
        assertEquals("content://media/ringtone/5", all().single().sound)
    }

    @Test fun withoutASoundItHasNoVolume() = form {
        sound = null
        press("Sound")
        row("Sound", "None")
        assertTrue(phone.gone("Volume"))
        assertTrue(phone.gone("Start quietly"))
        assertTrue(phone.gone(NOTHING))
        press("Vibrate")
        phone.onNodeWithText(NOTHING).assertExists()
    }

    // ── What to know about it ───────────────────────────────────────────

    @Test fun oneThatIsOffSaysThatSavingTurnsItOn() = form(save(wakeUp.copy(enabled = false))) {
        phone.onNodeWithText("This alarm is off. Saving it turns it on.").assertExists()
        press("Save")
        phone.waitTill { left == 1 }
        assertTrue(all().single().enabled)
    }

    @Test fun oneInAGroupThatIsOffSaysThatItWillNotRing() = form(save(wakeUp.copy(groupId = group("Holidays", on = false)))) {
        phone.waitTillShown("The group Holidays is off, so this alarm won't ring.")
        assertTrue(phone.gone("Rings in 2 days 20 hours 49 minutes"))
        press("Save")
        assertEquals("Holidays is off, so this alarm won't ring", nextMessage().text)
    }

    // ── Leaving ─────────────────────────────────────────────────────────

    @Test fun leavingAsksOnlyWhenSomethingWasChanged() = form {
        press("Close")
        assertEquals(1, left)
        press("Snooze", "Close")
        phone.onNodeWithText("Discard your changes?").assertIsDisplayed()
        press("Discard")
        assertEquals(2, left)
        assertTrue(all().isEmpty())
    }

    @Test fun whatCameFromTheAddSheetIsFilledIn() {
        Drafts.alarm = Alarm(label = "Airport", hour = 5, minute = 15, date = "2026-12-28")
        form {
            row("Time", "05:15")
            row("Date", "Monday, 28 December")
            press("Save")
            phone.waitTill { left == 1 }
            assertEquals("Airport", all().single().label)
        }
        assertNull("it is only used once", Drafts.alarm)
    }

    @Test fun deletingItCanBeUndone() = form(save(wakeUp)) {
        val before = all().single()
        press("Delete alarm")
        phone.waitTill { left == 1 && all().isEmpty() }
        val message = nextMessage()
        assertEquals("Deleted: Wake up, 06:30" to "Undo", message.text to message.action)
        message.onAction!!()
        phone.waitTill { all() == listOf(before) }
    }

    @Test fun oneThatIsGoneMeanwhileLeaves() = phone.show(ClassicLight, content = { Form(99) }) { phone.waitTill { left == 1 } }

    private companion object {
        const val NOTHING = "This alarm makes no sound and doesn't vibrate."
    }
}
