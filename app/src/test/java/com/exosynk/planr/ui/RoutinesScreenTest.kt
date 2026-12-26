package com.exosynk.planr.ui

import android.Manifest.permission.BLUETOOTH_CONNECT
import android.Manifest.permission.POST_NOTIFICATIONS
import android.app.NotificationManager
import android.app.NotificationManager.INTERRUPTION_FILTER_ALL
import android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY
import android.bluetooth.BluetoothClass.Device
import android.content.Context
import android.provider.Settings
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.Answers
import com.exosynk.planr.FakeConectr
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.AlarmTime
import com.exosynk.planr.connect.PlaceNews
import com.exosynk.planr.connect.hasExoMaps
import com.exosynk.planr.connect.news
import com.exosynk.planr.forgetMessages
import com.exosynk.planr.hasApp
import com.exosynk.planr.nextMessage
import com.exosynk.planr.phone.FakeBluetooth
import com.exosynk.planr.phone.FakeDevices
import com.exosynk.planr.phone.FakeSound
import com.exosynk.planr.phone.FakeWifi
import com.exosynk.planr.routine.Action
import com.exosynk.planr.routine.PhoneNow
import com.exosynk.planr.routine.RingerMode
import com.exosynk.planr.routine.Routine
import com.exosynk.planr.routine.RoutineEngine
import com.exosynk.planr.routine.RoutineEvent
import com.exosynk.planr.routine.RoutineText
import com.exosynk.planr.routine.RoutinesScreen
import com.exosynk.planr.routine.Running
import com.exosynk.planr.routine.Trigger
import com.exosynk.planr.routine.readyMade
import com.exosynk.planr.settle
import com.exosynk.planr.smart.Drafts
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.ui.components.Segmented
import com.exosynk.planr.ui.components.TabTop
import com.exosynk.planr.ui.theme.ClassicLight
import com.exosynk.planr.use24Hours
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class, shadows = [FakeSound::class, FakeBluetooth::class, FakeWifi::class])
class RoutinesScreenTest {

    @get:Rule val phone = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<PlanrApp>()
    private val devices = FakeDevices(app)
    private val notifications get() = app.getSystemService(NotificationManager::class.java)
    private val opened = mutableListOf<String>()
    private val running = Running(app)

    @Before fun ready() {
        app.settle()
        app.use24Hours(true)
        shadowOf(notifications).setNotificationPolicyAccessGranted(true)
        shadowOf(app).grantPermissions(POST_NOTIFICATIONS)
        ShadowSettings.setCanDrawOverlays(true)
        forgetMessages()
    }

    @After fun leave() {
        Drafts.routine = null
        RoutineEngine.look = PhoneNow::read
        PlaceNews.forget(app)
        forgetMessages()
    }

    // ── What there is ───────────────────────────────────────────────────

    private fun save(r: Routine): Long = runBlocking { app.db.routineDao().upsert(r) }
    private fun all() = runBlocking { app.db.routineDao().getAll() }
    private fun saved(name: String) = all().single { it.name == name }

    private val bedtime = Routine.of("Bedtime", Trigger.Time(23 * 60, 7 * 60), listOf(Action.Dnd(true), Action.MediaVolume(20)))
    private val home = Trigger.Place("p1", "Home")
    private val car = Trigger.Bluetooth("00:11:22:33:44:02", "Car Audio")
    private val speaker = Action.ConnectDevice("00:11:22:33:44:01", "JBL Flip")

    /** The preview's. */
    private fun everything() {
        devices.pair(speaker.address, speaker.name)
        devices.pair(car.address, car.name, Device.AUDIO_VIDEO_CAR_AUDIO)
        app.hasApp("com.maps", "Maps")
        save(Routine.of("Evening at home", Trigger.Several(true, listOf(home, Trigger.Time(18 * 60, 23 * 60))), listOf(Action.Wifi(true), speaker, Action.MediaVolume(40))))
        save(Routine.of("In the car", car, listOf(Action.Ringer(RingerMode.SOUND), Action.OpenApp("com.maps"))))
        val workdays = Trigger.Time(0, days = 0b0011111, allDay = true)
        save(Routine.of("At work", Trigger.Several(true, listOf(Trigger.Place("p2", "Work"), workdays)), listOf(Action.Ringer(RingerMode.VIBRATE), Action.TodayBrief), enabled = false))
    }

    /** CONECTR and ExoMaps are there, and ExoMaps looks out for home. */
    private fun setUpPlaces() {
        FakeConectr.installApp(app)
        app.hasExoMaps()
        FakeConectr.places = news(mapOf("p1" to 150 to true))
    }

    /** One that started by something PLANR no longer watches, and has nothing left to do. */
    private val desk = Routine.of("Desk", Trigger.Manual, emptyList())

    @Composable private fun Screen() = RoutinesScreen(
        PaddingValues(top = 28.dp, bottom = 88.dp),
        { Column { TabTop("Alarms", {}, {}); Segmented(listOf("Alarms", "Routines"), 1, {}) } },
        { opened += it },
    )

    private fun screen(check: () -> Unit) = phone.show(ClassicLight, height = ALL_OF_IT, content = { Screen() }, check = check)

    // ── Looking ─────────────────────────────────────────────────────────

    @Test fun readableAndReachableInEveryLook() {
        everything()
        save(Routine.of("Up", Trigger.AlarmDismissed(99), listOf(Action.Notify("Pack your bag"))))
        save(desk)
        running.start(saved("In the car").id)
        phone.forEachLook({ Screen() }, ALL_OF_IT) {
            phone.waitTillShown("Needs CONECTR first")
            phone.assertAccessible()
        }
    }

    @Test fun drawnInEveryLook() {
        everything()
        running.start(saved("In the car").id, System.currentTimeMillis() - 3 * 3_600_000)
        phone.forEachLook({ Screen() }) { look ->
            phone.waitTillShown("Needs CONECTR first")
            shot("Routines-${look.id}")
        }
    }

    @Test fun noneInEveryLook() = phone.forEachLook({ Screen() }) { look ->
        phone.waitTillShown("No routines yet")
        phone.assertAccessible()
        shot("NoRoutines-${look.id}")
    }

    @Test fun whenAndThenInWords() {
        everything()
        setUpPlaces()
        PlaceNews.refresh(app)
        screen {
            phone.waitTillShown("Evening at home")
            val expected = listOf(
                "At work, Off", "When, You arrive at Work, Mon to Fri", "Then, Vibrate only, then show today's plan",
                "Evening at home", "When, You are at Home, 18:00 to 23:00", "Then, Wi-Fi on, connect JBL Flip, media volume 40%",
                "In the car", "When, Car Audio connects", "Then, Sound on, then open Maps",
                "New routine",
            )
            assertEquals(expected, phone.spoken().filter { it in expected })
        }
    }

    // ── While one runs ──────────────────────────────────────────────────

    @Test fun oneThatIsRunningSaysSinceWhen() {
        val id = save(bedtime)
        val at = System.currentTimeMillis()
        running.start(id, at)
        val now = LocalDateTime.now()
        screen {
            phone.waitTill { "Bedtime, " + RoutineText.since(AlarmTime.toLocal(at), now, TimeText.of(app)) in phone.spoken() }
            assertTrue(phone.gone("Run now: Bedtime"))
            phone.find("Edit: Bedtime")
            running.forget(id)
            phone.waitTill { "Bedtime" in phone.spoken() && phone.gone("Stop: Bedtime") }
            phone.find("Run now: Bedtime")
        }
    }

    /** A card that grows a moment later would push away what someone had looked at before. */
    @Test fun aCardIsCompleteFromTheStart() {
        shadowOf(notifications).setNotificationPolicyAccessGranted(false)
        running.start(save(bedtime))
        var open by mutableStateOf(false)
        phone.show(ClassicLight, content = { if (open) Screen() }) {
            phone.mainClock.autoAdvance = false
            open = true
            for (frame in 1..1_000) {
                if (!phone.gone("Edit: Bedtime")) break
                Thread.sleep(2)
                phone.mainClock.advanceTimeByFrame()
            }
            assertFalse("that something is missing", phone.gone("Fix: Bedtime"))
            assertFalse("that it runs", phone.gone("Stop: Bedtime"))
            phone.mainClock.autoAdvance = true
        }
    }

    /** PLANR 0.9.0 didn't write down when. */
    @Test fun oneThatStartedBeforeTheUpdateIsRunningNow() {
        val id = save(bedtime)
        app.getSharedPreferences("routine_state", Context.MODE_PRIVATE).edit(commit = true) { putString("active:$id", "{}") }
        screen { phone.waitTill { "Bedtime, Running now" in phone.spoken() } }
    }

    @Test fun oneThatIsRunningCanBeStopped() {
        save(bedtime)
        RoutineEngine.look = { PhoneNow(LocalDateTime.of(2027, 1, 8, 23, 30)) }
        runBlocking { RoutineEngine.handleNow(RoutineEvent.Evaluate) }
        assertEquals(INTERRUPTION_FILTER_PRIORITY, notifications.currentInterruptionFilter)
        screen {
            phone.press("Stop: Bedtime")
            assertEquals("Stopped: Bedtime", nextMessage().text)
            phone.waitTill { !phone.gone("Run now: Bedtime") }
            assertEquals("the phone is as it was", INTERRUPTION_FILTER_ALL, notifications.currentInterruptionFilter)
            assertTrue("and it comes again tomorrow", saved("Bedtime").enabled)
        }
    }

    // ── Using them ──────────────────────────────────────────────────────

    @Test fun switchedOffAndOn() {
        save(bedtime)
        screen {
            phone.find("Bedtime routine").assertIsOn()
            phone.press("Bedtime routine")
            phone.waitTill { !saved("Bedtime").enabled }
            phone.waitTill { "Bedtime, Off" in phone.spoken() }
            phone.find("Bedtime routine").assertIsOff()
        }
    }

    @Test fun runNow() {
        save(bedtime)
        screen {
            phone.press("Run now: Bedtime")
            assertEquals("Running: Bedtime", nextMessage().text)
            phone.waitTill { notifications.currentInterruptionFilter == INTERRUPTION_FILTER_PRIORITY }
        }
    }

    @Test fun editOpensIt() {
        save(bedtime)
        screen {
            phone.press("Edit: Bedtime")
            assertEquals(listOf("routine:${saved("Bedtime").id}"), opened)
        }
    }

    /** Its switch would do nothing: it never starts by itself. */
    @Test fun oneThatIsRunByHandHasNoSwitch() {
        save(desk.with(actions = listOf(Action.TodayBrief)).copy(enabled = false))
        screen {
            phone.waitTill { "When, You run it" in phone.spoken() }
            assertTrue(phone.gone("Desk routine"))
            assertTrue("nor is it off", "Desk" in phone.spoken())
        }
    }

    @Test fun oneWithNothingToDoCannotRun() {
        save(desk)
        screen {
            phone.waitTill { "Then, Nothing yet. Edit it to add a step." in phone.spoken() }
            phone.find("Run now: Desk").assertIsNotEnabled()
        }
    }

    // ── Starting ────────────────────────────────────────────────────────

    @Test fun nothingYet() = screen {
        phone.waitTillShown("No routines yet")
        phone.press("New routine")
        assertEquals(listOf("routine:0"), opened)
        val ready = readyMade(app).map { it.routine.name + ", " + it.says }
        assertEquals(6, ready.size)
        assertEquals(ready, phone.spoken().filter { it in ready })
    }

    @Test fun aReadyMadeOneOpensFilledIn() = screen {
        phone.press("Bedtime")
        assertEquals(listOf("routine:0"), opened)
        assertEquals("Bedtime", Drafts.routine?.name)
        assertTrue("it is only there once it is saved", all().isEmpty())
    }

    /** The form offers them too, so here they are only for the first one. */
    @Test fun readyMadeOnesAreForTheFirst() {
        save(bedtime)
        screen {
            phone.find("Edit: Bedtime")
            assertTrue(phone.gone("Ready-made"))
            phone.press("New routine")
            assertEquals(listOf("routine:0"), opened)
        }
    }

    // ── What is missing ─────────────────────────────────────────────────

    /** The first thing only. The form shows all of them. */
    @Test fun whatIsMissingIsOnItsCard() {
        everything()
        shadowOf(app).denyPermissions(POST_NOTIFICATIONS)
        screen {
            phone.waitTillShown("Needs CONECTR first")
            val card = phone.spoken().dropWhile { it != "Evening at home" }.takeWhile { it != "In the car" }
            val expected = listOf(
                "Evening at home", "Evening at home routine", "When, You are at Home, 18:00 to 23:00", "Then, Wi-Fi on, connect JBL Flip, media volume 40%",
                "Needs CONECTR first", "Set up: Evening at home", "Run now: Evening at home", "Edit: Evening at home",
            )
            assertEquals(expected, card)
            phone.press("Set up: Evening at home")
            assertEquals(listOf("places"), opened)
        }
    }

    @Test fun whatIsSetUpMeanwhileIsNoticed() {
        save(Routine.of("Evening", home, listOf(Action.MediaVolume(40))))
        screen {
            phone.waitTillShown("Needs CONECTR first")
            setUpPlaces()
            phone.leaveAndReturn()
            phone.waitTill { phone.gone("Needs CONECTR first") && phone.gone("Set up: Evening") }
        }
    }

    @Test fun whatThePhoneMustAllowOpensItsPage() {
        save(bedtime)
        shadowOf(notifications).setNotificationPolicyAccessGranted(false)
        screen {
            phone.waitTillShown("Not allowed yet: Do Not Disturb")
            phone.press("Fix: Bedtime")
            assertEquals(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS, shadowOf(app).nextStartedActivity.action)
            shadowOf(notifications).setNotificationPolicyAccessGranted(true)
            phone.leaveAndReturn()
            phone.waitTill { phone.gone("Not allowed yet: Do Not Disturb") }
        }
    }

    @Test fun whatAndroidAsksIsAskedRightHere() {
        save(Routine.of("In the car", car, listOf(Action.Ringer(RingerMode.SOUND))))
        devices.pair(car.address, car.name)
        devices.allowed(false)
        val answers = Answers { devices.allowed(true); true }
        phone.show(ClassicLight, height = ALL_OF_IT, content = { CompositionLocalProvider(LocalActivityResultRegistryOwner provides answers) { Screen() } }) {
            phone.waitTillShown("Not allowed yet: Nearby devices")
            phone.press("Fix: In the car")
            assertEquals(listOf<Any?>(BLUETOOTH_CONNECT), answers.asked)
            phone.waitTill { phone.gone("Not allowed yet: Nearby devices") }
        }
    }

    @Test fun whatIsMissingInTheRoutineOpensIt() {
        save(Routine.of("Guest", Trigger.Time(7 * 60), listOf(Action.JoinWifi("Office"))))
        screen {
            phone.waitTillShown("Needs the password of Office")
            phone.press("Fix: Guest")
            assertEquals(listOf("routine:${saved("Guest").id}"), opened)
        }
    }

    /** One that is run by hand has no switch, so whether it was once off makes no difference. */
    @Test fun oneThatIsOffAsksForNothing() {
        shadowOf(notifications).setNotificationPolicyAccessGranted(false)
        save(bedtime.copy(enabled = false))
        save(Routine.of("Meeting", Trigger.Manual, listOf(Action.Dnd(true)), enabled = false))
        screen {
            phone.find("Fix: Meeting")
            assertTrue(phone.gone("Fix: Bedtime"))
        }
    }

    @Test fun nothingIsAskedForThatNoRoutineNeeds() {
        save(Routine.of("Pack", Trigger.Time(20 * 60), listOf(Action.Notify("Pack your bag"))))
        save(Routine.of("Meeting", Trigger.Manual, listOf(Action.Dnd(true))))
        shadowOf(notifications).setNotificationPolicyAccessGranted(false)
        screen {
            phone.find("Fix: Meeting")
            assertTrue(phone.gone("Fix: Pack"))
        }
    }
}
