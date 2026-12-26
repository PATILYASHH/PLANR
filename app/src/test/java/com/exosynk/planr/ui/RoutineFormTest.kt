package com.exosynk.planr.ui

import android.Manifest
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.provider.Settings
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import com.exosynk.planr.Answers
import com.exosynk.planr.FakeConectr
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.alarm.AlarmGroup
import com.exosynk.planr.allowChangingSettings
import com.exosynk.planr.connect.PlaceNews
import com.exosynk.planr.connect.news
import com.exosynk.planr.forgetMessages
import com.exosynk.planr.hasApp
import com.exosynk.planr.nextMessage
import com.exosynk.planr.phone.FakeBluetooth
import com.exosynk.planr.phone.FakeDevices
import com.exosynk.planr.phone.FakeSound
import com.exosynk.planr.phone.FakeWifi
import com.exosynk.planr.phone.Radio
import com.exosynk.planr.phone.WifiJoin
import com.exosynk.planr.routine.Action
import com.exosynk.planr.routine.RingerMode
import com.exosynk.planr.routine.Routine
import com.exosynk.planr.routine.RoutineEditor
import com.exosynk.planr.routine.SwitchSheet
import com.exosynk.planr.routine.Trigger
import com.exosynk.planr.routine.readyMade
import com.exosynk.planr.settle
import com.exosynk.planr.smart.Drafts
import com.exosynk.planr.ui.components.LocalUnsaved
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
@Config(application = PlanrApp::class, shadows = [FakeSound::class, FakeBluetooth::class, FakeWifi::class])
class RoutineFormTest {

    @get:Rule val phone = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<PlanrApp>()
    private val notifications get() = app.getSystemService(NotificationManager::class.java)
    private val devices = FakeDevices(app)
    /** Says yes to whatever Android asks. */
    private val android = Answers { devices.allowed(true); true }

    private var left = 0
    private var unsaved = false
    private val opened = mutableListOf<String>()

    private val speaker = "00:11:22:33:44:01"
    private val car = "00:11:22:33:44:02"

    @Before fun ready() {
        app.settle()
        app.use24Hours(true)
        allow(true)
        devices.pair(car, "Car Audio", BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO)
        devices.pair("00:11:22:33:44:03", "Galaxy Buds", BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET)
        devices.pair(speaker, "JBL Flip")
        devices.pair("00:11:22:33:44:04", "Watch", BluetoothClass.Device.WEARABLE_WRIST_WATCH, plays = false)
        FakeWifi.given.clear()
        FakeWifi.ever.clear()
        app.hasApp("com.music", "Music")
        app.hasApp("com.radio", "Radio")
        forgetMessages()
    }

    @After fun leave() {
        Drafts.routine = null
        PlaceNews.forget(app)
        FakeConectr.places = null
        forgetMessages()
    }

    private fun allow(yes: Boolean) {
        shadowOf(notifications).setNotificationPolicyAccessGranted(yes)
        app.allowChangingSettings(yes)
        if (yes) shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS) else shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    /** CONECTR and ExoMaps are there and pass on the places Home and Work. */
    private fun placesAreSetUp() {
        FakeConectr.installApp(app)
        app.hasApp(PlaceNews.EXOMAPS, "ExoMaps")
        FakeConectr.places = news()
        PlaceNews.refresh(app)
    }

    /** Without when they last ran: between 23:00 and 07:00 "Bedtime" starts as soon as it is saved. */
    private fun all() = runBlocking { app.db.routineDao().getAll() }.map { it.copy(lastRunAt = 0) }
    private fun save(r: Routine) = runBlocking { app.db.routineDao().upsert(r) }
    private fun group(name: String) = runBlocking { app.db.alarmGroupDao().upsert(AlarmGroup(name = name)) }
    private fun alarm(name: String) = runBlocking { app.db.alarmDao().upsert(Alarm(label = name, hour = 7)) }

    private val seven = Trigger.Time(7 * 60)
    private val home = Trigger.Place("p1", "Home")
    private val brief = listOf(Action.TodayBrief)
    private val bedtime = Routine.of("Bedtime", Trigger.Time(23 * 60, 7 * 60), listOf(Action.Dnd(true), Action.MediaVolume(20)))
    private fun together(all: Boolean, vararg conditions: Trigger) = Routine.of("Together", Trigger.Several(all, conditions.toList()), brief)

    @Composable private fun Form(id: Long = 0) =
        CompositionLocalProvider(LocalActivityResultRegistryOwner provides android, LocalUnsaved provides { unsaved = it }) {
            RoutineEditor(Modifier.padding(top = 28.dp), id, { opened += it }) { left++ }
        }

    private fun form(id: Long = 0, check: () -> Unit) = phone.show(ClassicLight, height = ALL_OF_IT, content = { Form(id) }) {
        phone.waitTillShown("Save")
        check()
    }

    private fun press(vararg names: String) = names.forEach { phone.press(it) }

    /** Each is a whole row, as it is read out. */
    private fun reads(vararg rows: String) = rows.forEach { row ->
        try {
            phone.waitTill { row in phone.spoken() }
        } catch (e: ComposeTimeoutException) {
            throw AssertionError("Nobody says \"$row\", only: " + phone.spoken().joinToString("; "), e)
        }
    }

    private fun gone(vararg names: String) = names.forEach { assertTrue(it, phone.gone(it)) }
    private fun set(slider: String, to: Int) { phone.find(slider).performSemanticsAction(SemanticsActions.SetProgress) { it(to.toFloat()) } }

    /** Presses Save and returns what was saved. */
    private fun saved(): Routine {
        press("Save")
        phone.waitTill { left == 1 }
        return all().single()
    }

    // ── Looking ─────────────────────────────────────────────────────────

    /** Everything there is, and everything missing. */
    @Test fun readableAndReachableInEveryLook() {
        val group = group("Workdays")
        val steps = everyStep(group) + listOf(Action.JoinWifi(""), Action.ConnectDevice("", ""), Action.AlarmGroupSwitch(99, true))
        val id = save(
            Routine.of(
                "Everything", Trigger.Several(true, everyCondition(99) + Trigger.Place("", "") + Trigger.AlarmDismissed()), steps,
            ),
        )
        allow(false)
        phone.forEachLook({ Form(id) }, ALL_OF_IT) {
            phone.waitTill { !phone.gone("Set up: Places") }
            phone.assertAccessible()
        }
    }

    @Test fun drawnInEveryLook() {
        placesAreSetUp()
        val id = save(
            Routine.of("Evening at home", Trigger.Several(true, listOf(home, Trigger.Time(18 * 60, 23 * 60))), listOf(Action.Wifi(true), Action.ConnectDevice(speaker, "JBL Flip"), Action.MediaVolume(40)), enabled = false),
        )
        phone.forEachLook({ Form() }) { look ->
            phone.waitTillShown("Save")
            phone.assertAccessible()
            shot("RoutineNew-${look.id}")
        }
        phone.forEachLook({ Form(id) }) { look ->
            phone.waitTillShown("Save")
            phone.assertAccessible()
            shot("RoutineForm-${look.id}")
            press("Wi-Fi on")
            phone.assertAccessible()
            shot("RoutineWifi-${look.id}")
        }
    }

    @Test fun choosingAConditionInEveryLook() {
        placesAreSetUp()
        devices.connect(car, true)
        phone.forEachLook({ Form() }) { look ->
            phone.waitTillShown("Save")
            press("Add a condition")
            phone.assertAccessible()
            shot("RoutineConditions-${look.id}")
            press("Time and days", "Ends at a set time")
            phone.assertAccessible()
            shot("RoutineTime-${look.id}")
            press("Back", "You arrive or leave", "Home")
            phone.assertAccessible()
            shot("RoutinePlace-${look.id}")
            press("Back", "Bluetooth device", "Car Audio")
            phone.assertAccessible()
            shot("RoutineDevice-${look.id}")
            press("Back", "Wi-Fi network")
            phone.type("Network name", "Office Guest")
            phone.assertAccessible()
            shot("RoutineNetwork-${look.id}")
            press("Back", "Charging")
            phone.assertAccessible()
            shot("RoutineCharger-${look.id}")
        }
    }

    @Test fun choosingAStepInEveryLook() = phone.forEachLook({ Form() }) { look ->
        phone.waitTillShown("Save")
        press("Add a step")
        phone.assertAccessible()
        shot("RoutineSteps-${look.id}")
        press("Join a Wi-Fi network")
        phone.type("Network name", "Office Guest")
        phone.type("Password", "sunny")
        press("Add this step")
        phone.assertAccessible()
        phone.type("Password", "sunny-day-42")
        phone.assertAccessible()
        shot("RoutineJoin-${look.id}")
        press("Back", "Connect a Bluetooth device", "JBL Flip")
        phone.assertAccessible()
        shot("RoutineConnect-${look.id}")
        press("Back", "Brightness")
        phone.assertAccessible()
        shot("RoutineBrightness-${look.id}")
        press("Close", "Add a step", "Media volume")
        phone.assertAccessible()
        shot("RoutineVolume-${look.id}")
        press("Close", "Add a step", "Open an app")
        phone.waitTillShown("Radio")
        phone.assertAccessible()
        shot("RoutineApps-${look.id}")
    }

    @Test fun whatIsSetIsReadOutWithItsName() = form(save(together(true, Trigger.Time(18 * 60, 23 * 60), Trigger.Power()).with(actions = bedtime.parsedActions))) {
        val expected = listOf(
            "Edit routine", "When", "All of these", "Any of these", "18:00 to 23:00, Every day", "Remove: 18:00 to 23:00",
            "The charger is plugged in", "Remove: The charger is plugged in", "Add a condition",
            "Then", "Do Not Disturb on, By itself", "Remove: Do Not Disturb on", "Media volume 20%, By itself", "Remove: Media volume 20%", "Add a step",
            "When it ends", "Put everything back, Do Not Disturb and volume go back by themselves", "Delete routine",
        )
        assertEquals(expected, phone.spoken().filter { it in expected }.distinct())
        phone.find("All of these").assertIsSelected()
        phone.find("Put everything back").assertIsOn()
        gone("Or start with a ready-made one")
    }

    // ── Filling it in ───────────────────────────────────────────────────

    /** The way a person goes: a device PLANR may not see yet, a time, and two steps. */
    @Test fun fromNothingToARoutine() {
        devices.allowed(false)
        form {
            phone.onNodeWithText("New routine").assertIsDisplayed()
            gone("Delete routine")
            phone.type("Name", " In the car ")
            press("Add a condition", "Bluetooth device")
            gone("Car Audio")
            press("Allow: Nearby devices")
            assertEquals(listOf<Any?>(Manifest.permission.BLUETOOTH_CONNECT), android.asked)
            phone.find("Car Audio")
            phone.find("Add this condition").assertIsNotEnabled()
            press("Car Audio", "Add this condition")
            reads("Car Audio is connected, Bluetooth device")
            gone("All of these", "Any of these")

            press("Add a condition", "Time and days", "At", "Hour 18", "Minute 0", "Set 18:00", "Ends at a set time", "Until", "Hour 23", "Set 23:00", "Add this condition")
            reads("18:00 to 23:00, Every day")
            phone.find("All of these").assertIsSelected()

            press("Add a step", "Wi-Fi on or off", "Done")
            press("Add a step", "Media volume")
            set("Volume", 40)
            press("Set 40%")
            reads("Wi-Fi on, One tap from you", "Media volume 40%, By itself", "Put everything back, Volume goes back by itself, Wi-Fi with one more tap")
            val r = saved()
            val both = Trigger.Several(true, listOf(Trigger.Bluetooth(car, "Car Audio"), Trigger.Time(18 * 60, 23 * 60)))
            assertEquals(Routine.of("In the car", both, listOf(Action.Wifi(true), Action.MediaVolume(40)), id = r.id), r)
        }
    }

    /** Save is off until nothing is missing, and the form says what is next. */
    @Test fun aNewOneNeedsANameAConditionAndAStep() = form {
        fun next(what: String) {
            reads(what)
            phone.onNodeWithText("Save").assertIsNotEnabled()
        }
        phone.onNodeWithText("Save").assertIsNotEnabled()
        gone("Give it a name.")
        press("Add a step", "Show today's plan")
        next("Give it a name.")
        phone.type("Name", "Morning")
        next("Add a condition: when should it run?")
        press("Add a condition", "Time and days", "Add this condition")
        phone.onNodeWithText("Save").assertIsEnabled()
        press("Remove: Show today's plan")
        next("Add a step: what should happen?")
        press("Add a step", "Show today's plan")
        assertEquals(Routine.of("Morning", seven, brief), saved().copy(id = 0))
    }

    private fun everyCondition(alarm: Long) = listOf(
        Trigger.Time(0, days = 0b0011111, allDay = true), Trigger.AlarmDismissed(alarm), home,
        Trigger.Bluetooth(car, "Car Audio", connected = false), Trigger.Wifi("Office"), Trigger.Power(),
    )

    @Test fun everyConditionCanBeAdded() {
        val wakeUp = alarm("Wake up")
        placesAreSetUp()
        form {
            phone.type("Name", "Everything")
            press("Add a step", "Show today's plan")
            press("Add a condition", "Time and days", "All day", "Saturday", "Sunday", "Add this condition")
            press("Add a condition", "You stop an alarm", "Wake up, 07:00")
            press("Add a condition", "You arrive or leave", "Home", "Add this condition")
            press("Add a condition", "Bluetooth device", "Disconnects", "Car Audio", "Add this condition")
            press("Add a condition", "Wi-Fi network")
            phone.type("Network name", " Office ")
            press("Add this condition")
            press("Add a condition", "Charging", "Plugged in")
            reads(
                "All day, Mon to Fri", "You stop an alarm, Wake up, 07:00", "You are at Home, Within 150 m",
                "Car Audio is not connected, Bluetooth device", "Office is connected, Wi-Fi network", "The charger is plugged in",
            )
            press("Any of these")
            assertEquals(Trigger.Several(false, everyCondition(wakeUp)), saved().parsedTrigger)
        }
    }

    private fun everyStep(group: Long) = listOf(
        Action.Wifi(false), Action.JoinWifi("Office"), Action.Bluetooth(true), Action.ConnectDevice(speaker, "JBL Flip"),
        Action.Dnd(true), Action.Ringer(RingerMode.VIBRATE), Action.MediaVolume(20), Action.Brightness(40), Action.AutoRotate(false),
        Action.TodayBrief, Action.Notify("Pack your bag"), Action.AlarmGroupSwitch(group, false), Action.OpenApp("com.music"),
    )

    @Test fun everyStepCanBeAdded() {
        val workdays = group("Workdays")
        form(save(Routine.of("Everything", seven, emptyList()))) {
            press("Add a step", "Wi-Fi on or off", "Off", "Done")
            press("Add a step", "Join a Wi-Fi network")
            phone.type("Network name", "Office")
            phone.type("Password", "correct horse")
            press("Add this step")
            press("Add a step", "Bluetooth on or off", "Done")
            press("Add a step", "Connect a Bluetooth device", "JBL Flip", "Add this step")
            press("Add a step", "Do Not Disturb", "On")
            press("Add a step", "Sound mode", "Vibrate only")
            press("Add a step", "Media volume")
            set("Volume", 20)
            press("Set 20%", "Add a step", "Brightness")
            set("Brightness", 40)
            press("Set 40%")
            press("Add a step", "Auto-rotate", "Off")
            press("Add a step", "Show today's plan")
            press("Add a step", "Show a message")
            phone.find("Done").assertIsNotEnabled()
            phone.type("Message", "Pack your bag")
            press("Done")
            press("Add a step", "Turn an alarm group on or off", "Workdays", "Turn off")
            press("Add a step", "Open an app")
            phone.waitTillShown("Radio")
            phone.type("Search apps", "mus")
            gone("Radio")
            press("Music")
            reads("Open Music, One tap from you")
            assertEquals(everyStep(workdays), saved().parsedActions)
        }
    }

    // ── Changing it ─────────────────────────────────────────────────────

    @Test fun aConditionCanBeChangedAndTakenOut() = form(save(together(true, Trigger.Time(18 * 60, 23 * 60), Trigger.Power(), Trigger.Bluetooth(car, "Car Audio")))) {
        press("18:00 to 23:00", "Until", "Hour 22", "Set 22:00", "Done")
        reads("18:00 to 22:00, Every day")
        press("The charger is plugged in", "Not plugged in")
        reads("The charger is not plugged in")
        press("Car Audio is connected", "Galaxy Buds", "Done")
        reads("Galaxy Buds is connected, Bluetooth device")
        press("Remove: The charger is not plugged in")
        gone("The charger is not plugged in")
        assertEquals(Trigger.Several(true, listOf(Trigger.Time(18 * 60, 22 * 60), Trigger.Bluetooth("00:11:22:33:44:03", "Galaxy Buds"))), saved().parsedTrigger)
    }

    @Test fun aStepCanBeChangedAndTakenOut() = form(save(bedtime)) {
        press("Do Not Disturb on", "Off")
        reads("Do Not Disturb off, By itself")
        press("Remove: Media volume 20%")
        gone("Media volume 20%")
        assertEquals(listOf(Action.Dnd(false)), saved().parsedActions)
    }

    /** The same thing twice says nothing new. */
    @Test fun aConditionThatIsThereAlreadyIsNotAddedAgain() = form(save(Routine.of("Charge", Trigger.Power(), brief))) {
        press("Add a condition", "Charging", "Plugged in")
        gone("All of these")
        press("Close")
        assertEquals("nothing has changed", 1, left)
    }

    @Test fun aGroupOfAlarmsCanBeMadeOnTheWay() = form {
        press("Add a step", "Turn an alarm group on or off", "New group")
        phone.type("Name", "Holidays")
        press("Save group")
        phone.waitTillShown("Turn off")
        press("Turn off")
        reads("All Holidays alarms off, By itself")
    }

    // ── Time and days ───────────────────────────────────────────────────

    @Test fun fromOneTimeToAnother() = form(save(bedtime.with(trigger = seven))) {
        press("At 07:00")
        gone("Until")
        press("At", "Hour 21", "Minute 30", "Set 21:30", "Ends at a set time")
        reads("From, 21:30", "Until, 05:30")
        press("Until", "Hour 6", "Minute 0", "Set 06:00", "Saturday", "Sunday", "Done")
        reads("21:30 to 06:00, Mon to Fri")
        press("21:30 to 06:00", "Ends at a set time", "Done")
        assertEquals(Trigger.Time(21 * 60 + 30, days = 0b0011111), saved().parsedTrigger)
    }

    /** Without a day it would never start, an end at its start is no end, and always is no condition. */
    @Test fun whatWouldNeverWorkCannotBeSet() = form(save(bedtime.with(trigger = Trigger.Time(23 * 60, 7 * 60, 1)))) {
        press("23:00 to 07:00", "Monday")
        phone.find("Monday").assertIsOn()
        phone.waitTillShown("It needs at least one day.")
        press("Until", "Hour 23", "Set 23:00")
        reads("Until, 07:00", "It can't end when it starts.")
        press("All day")
        gone("From", "Until", "Ends at a set time")
        phone.find("Done").assertIsEnabled()
        press("Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
        reads("That is always, so it would never start or end. Choose the days.")
        phone.find("Done").assertIsNotEnabled()
        press("Sunday", "All day")
        reads("From, 23:00", "Until, 07:00")
    }

    // ── Alarms ──────────────────────────────────────────────────────────

    @Test fun afterAnAlarm() {
        val wakeUp = alarm("Wake up")
        form(save(bedtime.with(trigger = Trigger.AlarmDismissed()))) {
            reads("You stop an alarm, Any alarm")
            gone("When it ends")
            press("You stop an alarm", "Wake up, 07:00")
            reads("You stop an alarm, Wake up, 07:00")
            assertEquals(Trigger.AlarmDismissed(wakeUp), saved().parsedTrigger)
        }
    }

    @Test fun anAlarmThatIsDeletedMeanwhileIsNoticed() = form(save(Routine.of("Up", Trigger.AlarmDismissed(99), brief))) {
        reads("You stop an alarm that is deleted, Choose another one")
        press("You stop an alarm that is deleted", "Any alarm")
        reads("You stop an alarm, Any alarm")
    }

    // ── Several conditions ──────────────────────────────────────────────

    @Test fun twoMomentsNeverHappenTogether() = form(save(together(true, seven, Trigger.AlarmDismissed()))) {
        val never = "Two moments can't happen together. Choose Any of these, or give the time an end."
        reads(never)
        phone.onNodeWithText("Save").assertIsNotEnabled()
        press("Any of these")
        gone(never)
        assertEquals(Trigger.Several(false, listOf(seven, Trigger.AlarmDismissed())), saved().parsedTrigger)
    }

    /** Also while there is only one, or none, to say it for. */
    @Test fun anyOfTheseIsRemembered() = form(save(together(false, seven, Trigger.Power()))) {
        press("Remove: The charger is plugged in")
        gone("All of these", "Any of these")
        press("Remove: At 07:00", "Add a condition", "Charging", "Plugged in", "Add a condition", "Time and days", "Add this condition")
        phone.find("Any of these").assertIsSelected()
        assertEquals(Trigger.Several(false, listOf(Trigger.Power(), seven)), saved().parsedTrigger)
    }

    // ── By hand ─────────────────────────────────────────────────────────

    @Test fun byHandTakesThePlaceOfTheOthers() = form(save(bedtime)) {
        press("Add a condition")
        reads("You run it, With its button only, instead of the other conditions")
        press("You run it")
        reads("You run it, With its button in Routines")
        gone("23:00 to 07:00", "When it ends")
        assertEquals(Trigger.Manual, saved().parsedTrigger)
    }

    /** It had no switch, so nobody could know that it was off. */
    @Test fun oneThatWasRunByHandStartsByItselfFromNowOn() = form(save(Routine.of("Desk", Trigger.Manual, brief, enabled = false))) {
        press("Add a condition")
        reads("You run it, With its button, whenever you like")
        press("Time and days", "Add this condition")
        gone("You run it")
        assertTrue(saved().enabled)
    }

    @Test fun oneThatIsOffStaysOff() = form(save(bedtime.copy(enabled = false))) {
        phone.type("Name", "Night")
        assertFalse(saved().enabled)
    }

    // ── Places ──────────────────────────────────────────────────────────

    /** Nobody has to know beforehand that places need two more apps. */
    @Test fun placesAreSetUpOnTheWay() = form {
        press("Add a condition", "You arrive or leave", "Get CONECTR")
        placesAreSetUp()
        phone.leaveAndReturn()
        press("Choose a place")
        phone.find("Add this condition").assertIsNotEnabled()
        press("Work", "Add this condition")
        reads("You are at Work, Within 150 m")
        press("Remove: You are at Work", "Add a condition", "You arrive or leave")
        gone("Choose a place")
        phone.find("Work")
    }

    @Test fun leavingAPlaceAndHowFarIsFar() {
        placesAreSetUp()
        form {
            press("Add a condition", "You arrive or leave")
            reads("Runs while you are there, and ends when you leave.")
            set("Within", 412)
            press("I leave", "Home")
            reads("Runs while you are away, and ends when you come back.")
            press("Add this condition")
            reads("You are away from Home, Farther than 400 m")
            press("You are away from Home")
            phone.find("I leave").assertIsSelected()
            phone.find("Home").assertIsSelected()
            set("Farther than", 5000)
            press("Done")
            reads("You are away from Home, Farther than 1 km")
        }
    }

    @Test fun aPlaceThatIsMissingIsAddedInExoMaps() {
        placesAreSetUp()
        form {
            press("Add a condition", "You arrive or leave", "Add a place in ExoMaps")
            assertEquals(PlaceNews.EXOMAPS, shadowOf(app).nextStartedActivity.component?.packageName)
            FakeConectr.places = news(names = mapOf("p1" to "Home", "p3" to "Gym"))
            phone.leaveAndReturn()
            phone.waitTill { !phone.gone("Gym") }
            gone("Work")
            FakeConectr.places = news(names = emptyMap())
            phone.leaveAndReturn()
            reads("No places yet, Add one in ExoMaps, and it shows up here.")
        }
    }

    @Test fun aPlaceThatIsGoneHasToBeChosenAgain() {
        placesAreSetUp()
        form(save(Routine.of("Sport", Trigger.Place("p7", "Gym", metres = 300), brief))) {
            press("Fix: Gym")
            phone.find("Done").assertIsNotEnabled()
            press("Home", "Done")
            reads("You are at Home, Within 300 m")
            phone.waitTill { phone.gone("Fix: Gym") }
        }
    }

    /** ExoMaps only hears of a place once the routine is saved. */
    @Test fun aPlaceNobodyWatchesYetIsOnlyMissingOnceItIsSaved() {
        placesAreSetUp()
        val needed = "ExoMaps, It isn't looking out for this yet. Open it once, and it goes on by itself."
        form(save(Routine.of("Home", home, brief))) {
            reads(needed)
            press("Fix: ExoMaps")
            assertEquals(PlaceNews.EXOMAPS, shadowOf(app).nextStartedActivity.component?.packageName)
            press("You are at Home", "Work", "Done")
            phone.waitTill { phone.gone("PLANR can't do this yet") }
        }
    }

    /** From a backup of another phone. */
    @Test fun whatPlacesNeedCanBeSetUpFromTheForm() = form(save(Routine.of("Home", home, brief))) {
        press("Set up: Places")
        assertEquals(listOf("places"), opened)
    }

    // ── Bluetooth devices ───────────────────────────────────────────────

    @Test fun whichDeviceIsConnectedNow() {
        devices.connect(speaker, true)
        form {
            press("Add a condition", "Bluetooth device")
            reads("Runs while it is connected, and ends when it disconnects.", "JBL Flip, Connected now", "Car Audio, Not connected")
            assertEquals(listOf("JBL Flip", "Car Audio", "Galaxy Buds", "Watch"), phone.spoken().filter { it.endsWith("onnected") || it.endsWith("onnected now") }.map { it.substringBefore(",") })
            // It says so while it is open, too.
            devices.connect(speaker, false)
            devices.connect(car, true)
            phone.mainClock.advanceTimeBy(5_000)
            reads("JBL Flip, Not connected", "Car Audio, Connected now")
            press("Disconnects")
            reads("Runs while it is not connected, and ends when it connects.")
        }
    }

    @Test fun withBluetoothOffItCanBeTurnedOn() {
        devices.on = false
        form {
            press("Add a condition", "Bluetooth device", "Turn on Bluetooth")
            assertEquals(BluetoothAdapter.ACTION_REQUEST_ENABLE, shadowOf(app).nextStartedActivity.action)
            devices.on = true
            phone.mainClock.advanceTimeBy(5_000)
            reads("Car Audio, Not connected")
            gone("Turn on Bluetooth")
        }
    }

    @Test fun aPhoneWithoutPairedDevices() {
        shadowOf(app.getSystemService(BluetoothManager::class.java).adapter).setBondedDevices(emptySet())
        form {
            press("Add a condition", "Bluetooth device")
            reads("No paired devices yet, Pair your car, headphones or watch in your phone's Bluetooth settings first.")
            press("Open Bluetooth settings")
            assertEquals(Settings.ACTION_BLUETOOTH_SETTINGS, shadowOf(app).nextStartedActivity.action)
        }
    }

    /** Android connects nothing else for an app. */
    @Test fun onlyWhatPlaysSoundCanBeConnected() = form {
        press("Add a step", "Connect a Bluetooth device")
        reads("JBL Flip, Not connected")
        gone("Watch")
        phone.find("Add this step").assertIsNotEnabled()
        press("Galaxy Buds", "Add this step")
        reads("Connect Galaxy Buds, By itself")
    }

    /** The device itself stays chosen, whatever else is changed. */
    @Test fun aDeviceThatIsNotPairedAnyMore() {
        val old = Routine.of("Old car", Trigger.Bluetooth("00:11:22:33:44:99", "Old Car"), listOf(Action.ConnectDevice("00:11:22:33:44:98", "Old Speaker")))
        form(save(old)) {
            reads("Old Car, It isn't paired with this phone any more. Pair it again, or choose another device.")
            press("Fix: Old Car")
            reads("Old Car, Not paired any more")
            press("Disconnects", "Done")
            reads("Old Car is not connected, Bluetooth device")
            press("Fix: Old Speaker")
            phone.find("Old Speaker").assertIsSelected()
            press("JBL Flip", "Done")
            phone.waitTill { phone.gone("Fix: Old Speaker") }
            assertEquals(Trigger.Bluetooth("00:11:22:33:44:99", "Old Car", connected = false) to listOf(Action.ConnectDevice(speaker, "JBL Flip")), saved().let { it.parsedTrigger to it.parsedActions })
        }
    }

    // ── Wi-Fi networks ──────────────────────────────────────────────────

    /** Its password never becomes a part of the routine. */
    @Test fun joiningANetwork() = form(save(Routine.of("Office", seven, emptyList()))) {
        press("Add a step", "Join a Wi-Fi network")
        phone.find("Add this step").assertIsNotEnabled()
        phone.type("Network name", " Office Guest ")
        phone.type("Password", "sunny")
        gone("The password needs at least 8 characters.")
        press("Add this step")
        phone.waitTillShown("The password needs at least 8 characters.")
        phone.type("Password", "sunny-day-42")
        gone("The password needs at least 8 characters.")
        phone.find("Leave this network").assertIsOn()
        press("Leave this network", "Add this step")
        reads("Join Office Guest, By itself")
        gone("The password of Office Guest")
        val r = saved()
        assertEquals(listOf(Action.JoinWifi("Office Guest", leave = false)), r.parsedActions)
        assertFalse("sunny" in r.toString())
        assertTrue(WifiJoin.knows(app, "Office Guest"))
    }

    /** Which network the phone is on is up to Android in the end. */
    @Test fun nobodyIsPromisedMoreThanAndroidDoes() = form {
        press("Add a step", "Join a Wi-Fi network")
        reads("Your phone may stay on another Wi-Fi it knows, if that one is better.")
    }

    /** With PLANR on screen, Android asks with a question that can't be missed. Not at some hour, with a notification. */
    @Test fun androidAsksWhenTheRoutineIsSaved() {
        WifiJoin.setPassword(app, "Office", "correct horse")
        form(save(Routine.of("Office", seven, listOf(Action.JoinWifi("Office"))))) {
            phone.type("Name", "At the office")
            assertEquals(emptyList<String>(), FakeWifi.ever.toList())
            saved()
            assertEquals("Office", FakeWifi.ever.distinct().single())
            assertEquals("it isn't seven yet", 0, FakeWifi.given.size)
        }
    }

    @Test fun aKnownPasswordStaysUnlessAnotherIsTyped() {
        WifiJoin.setPassword(app, "Office", "correct horse")
        form(save(Routine.of("Office", seven, listOf(Action.JoinWifi("Office"))))) {
            press("Join Office")
            phone.waitTillShown("Saved on this phone")
            press("Leave this network", "Done")
            press("Join Office")
            phone.find("Leave this network").assertIsOff()
            press("Done")
            saved()
        }
        WifiJoin.join(app, "Office")
        assertEquals(listOf("correct horse"), FakeWifi.given.map { it.passphrase })
        WifiJoin.leave(app, "Office")
        left = 0
        form(all().single().id) {
            press("Join Office")
            phone.type("Password", "battery staple")
            press("Done", "Join Office")
            // Still there to be looked at, until it is saved.
            phone.waitTillShown("battery staple")
            press("Done")
            saved()
        }
        WifiJoin.join(app, "Office")
        assertEquals(listOf("battery staple"), FakeWifi.given.map { it.passphrase })
    }

    /** It isn't in a backup, so after a new phone it has to be typed once. */
    @Test fun aPasswordThatIsNotOnThisPhone() = form(save(Routine.of("Office", seven, listOf(Action.JoinWifi("Office"))))) {
        press("Fix: The password of Office")
        phone.type("Password", "correct horse")
        press("Done")
        phone.waitTill { phone.gone("Fix: The password of Office") }
        saved()
        assertTrue(WifiJoin.knows(app, "Office"))
    }

    // ── Switches Android keeps to itself ────────────────────────────────

    @Test fun oneTapIsExplained() = form {
        phone.type("Name", "Evening")
        press("Add a step", "Wi-Fi on or off")
        phone.find("On").assertIsSelected()
        reads("One tap from you, Works on every phone. Android opens its own Wi-Fi switch.", "Evening, Tap to turn Wi-Fi on")
        press("Off")
        reads("Evening, Tap to turn Wi-Fi off")
        gone("By itself")
        press("Done", "Wi-Fi off")
        phone.find("Off").assertIsSelected()
    }

    /** Below Android 13, Bluetooth still listens to apps. */
    @Test fun whereItCanSwitchByItselfThereIsAChoice() {
        val picked = mutableListOf<Action>()
        phone.forEachLook({ SwitchSheet(Radio.BLUETOOTH, null, "Evening", couldBySelf = true, { picked += it }, {}) }) {
            phone.assertAccessible()
            phone.find("By itself").assertIsSelected()
            press("Done")
        }
        assertEquals(Action.Bluetooth(true, bySelf = true), picked.distinct().single())
        picked.clear()
        phone.show(ClassicLight, content = { SwitchSheet(Radio.BLUETOOTH, Action.Bluetooth(false, bySelf = true), "Evening", couldBySelf = true, { picked += it }, {}) }) {
            phone.find("Off").assertIsSelected()
            press("One tap from you", "Done")
        }
        assertEquals(listOf<Action>(Action.Bluetooth(false, bySelf = false)), picked)
    }

    // ── What the phone must allow ───────────────────────────────────────

    @Test fun whatAStepNeedsCanBeAllowedRightThere() {
        allow(false)
        form {
            press("Add a step", "Sound mode", "Vibrate only")
            gone("Fix: Do Not Disturb")
            press("Vibrate only", "Sound off", "Fix: Do Not Disturb")
            assertEquals(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS, shadowOf(app).nextStartedActivity.action)
            press("Add a step", "Auto-rotate", "On", "Fix: Modify system settings")
            assertEquals(Settings.ACTION_MANAGE_WRITE_SETTINGS, shadowOf(app).nextStartedActivity.action)
            allow(true)
            phone.leaveAndReturn()
            phone.waitTill { phone.gone("PLANR can't do this yet") }
        }
    }

    /** Coming back from a page doesn't look it all up again, or what is below would jump. */
    @Test fun whatIsMissingStaysInSight() {
        allow(false)
        form(save(bedtime)) {
            phone.waitTillShown("PLANR can't do this yet")
            press("Add a step")
            phone.mainClock.autoAdvance = false
            press("Close")
            repeat(2) { phone.mainClock.advanceTimeByFrame() }
            assertFalse(phone.gone("Fix: Do Not Disturb"))
            phone.mainClock.autoAdvance = true
        }
    }

    // ── When it ends ────────────────────────────────────────────────────

    @Test fun whatEndsCanLeaveThingsAsTheyAre() = form(save(bedtime)) {
        press("Put everything back")
        reads("Put everything back, Everything stays as the routine left it")
        assertFalse(saved().undoOnEnd)
    }

    @Test fun nothingIsPutBackWhereNothingEndsOrWasChanged() {
        form(save(bedtime.with(trigger = seven))) {
            gone("When it ends", "Put everything back")
            press("At 07:00", "Ends at a set time", "Done")
            reads("When it ends")
            press("Remove: Do Not Disturb on", "Remove: Media volume 20%", "Add a step", "Show today's plan")
            gone("When it ends", "Put everything back")
        }
    }

    // ── Ready-made ones ─────────────────────────────────────────────────

    /** What only the person knows is asked for. */
    @Test fun aReadyMadeOneFillsTheForm() = form {
        reads("Or start with a ready-made one")
        press("Evening at home")
        reads(
            "Choose the place, You are there", "18:00 to 23:00, Every day", "Wi-Fi on, One tap from you", "Choose the device, Connect a Bluetooth device",
            "Media volume 40%, By itself", "Choose the place.",
        )
        gone("Or start with a ready-made one")
        phone.onNodeWithText("Save").assertIsNotEnabled()
        press("Choose the device", "JBL Flip", "Done")
        reads("Connect JBL Flip, By itself")
        press("Close")
        phone.onNodeWithText("Discard your changes?").assertIsDisplayed()
    }

    @Test fun oneThatWasPickedInTheListIsFilledIn() {
        val idea = readyMade(app).single { it.routine.name == "Bedtime" }.routine
        Drafts.routine = idea
        form {
            reads("23:00 to 07:00, Every day", "Do Not Disturb on, By itself")
            gone("Or start with a ready-made one")
            assertEquals(idea, saved().copy(id = 0))
        }
        assertNull("it is only used once", Drafts.routine)
    }

    // ── Leaving ─────────────────────────────────────────────────────────

    @Test fun backLeadsWhereItCameFrom() = form {
        press("Add a condition", "Time and days", "Back")
        phone.find("Charging")
        press("Close")
        phone.find("Add a step")
        press("Add a condition", "Time and days")
        Espresso.pressBack()
        phone.find("Charging")
        Espresso.pressBack()
        press("Add a condition", "Time and days", "Add this condition", "At 07:00")
        Espresso.pressBack()
        phone.find("Remove: At 07:00")
        press("Add a step", "Join a Wi-Fi network", "Back")
        phone.find("Brightness")
        press("Close")
        assertEquals("the form is still there", 0, left)
    }

    /** A tapped notification must not throw away what is typed on a page of the form. */
    @Test fun aPageBeingFilledInIsUnsavedToo() = form {
        assertFalse(unsaved)
        press("Add a step", "Join a Wi-Fi network")
        assertTrue(unsaved)
        press("Back")
        assertTrue(unsaved)
        press("Close")
        assertFalse(unsaved)
    }

    @Test fun leavingAsksOnlyWhenSomethingWasChanged() = form {
        press("Close")
        assertEquals(1, left)
        press("Add a condition", "Charging", "Plugged in", "Close")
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
