package com.exosynk.planr.routine

import android.Manifest.permission.POST_NOTIFICATIONS
import android.app.AppOpsManager
import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.os.Process
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.FakeConectr
import com.exosynk.planr.FakeOrbtr
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.allowChangingSettings
import com.exosynk.planr.connect.PlaceNews
import com.exosynk.planr.connect.hasExoMaps
import com.exosynk.planr.connect.news
import com.exosynk.planr.phone.FakeBluetooth
import com.exosynk.planr.phone.FakeDevices
import com.exosynk.planr.phone.FakeSound
import com.exosynk.planr.phone.FakeWifi
import com.exosynk.planr.phone.WifiJoin
import com.exosynk.planr.settle
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings

/** What a routine still needs, so that no step stays silent without a word. */
@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class, shadows = [FakeSound::class, FakeBluetooth::class, FakeWifi::class])
class RoutineNeedsTest {

    private val app = ApplicationProvider.getApplicationContext<PlanrApp>()
    private val devices = FakeDevices(app)
    private val car = Trigger.Bluetooth("00:11:22:33:44:02", "Car Audio")
    private val speaker = Action.ConnectDevice("00:11:22:33:44:01", "JBL Flip")
    private val home = Trigger.Place("p1", "Home")
    private val seven = Trigger.Time(7 * 60)

    @Before fun ready() {
        app.settle()
        devices.pair(car.address, car.name)
        devices.pair(speaker.address, speaker.name)
    }

    @After fun leave() = PlaceNews.forget(app)

    private fun allow(yes: Boolean) {
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationPolicyAccessGranted(yes)
        devices.allowed(yes)
        app.allowChangingSettings(yes)
        if (yes) shadowOf(app).grantPermissions(POST_NOTIFICATIONS) else shadowOf(app).denyPermissions(POST_NOTIFICATIONS)
        ShadowSettings.setCanDrawOverlays(yes)
    }

    private fun needs(t: Trigger, vararg steps: Action, typed: Set<String> = emptySet()) =
        RoutineNeeds(app).of(Routine.of("Evening", t, steps.toList()), typed)

    private fun short(t: Trigger, vararg steps: Action) = needs(t, *steps).map { it.short }

    @Test fun nothingForWhatIsNotUsed() {
        allow(false)
        val steps = arrayOf(Action.MediaVolume(20), Action.Ringer(RingerMode.VIBRATE), Action.AlarmGroupSwitch(1, true))
        assertEquals(emptyList<String>(), short(seven, *steps))
        assertEquals(emptyList<String>(), short(Trigger.Power(), *steps))
        assertEquals(emptyList<String>(), short(Trigger.AlarmDismissed(), *steps))
    }

    private val everything = arrayOf(
        Action.JoinWifi("Office"), Action.Wifi(true), Action.Notify("Hello"), Action.AutoRotate(false), Action.Brightness(40), speaker, Action.Bluetooth(true),
        Action.Ringer(RingerMode.SILENT), Action.Dnd(true), Action.JoinWifi("Office"),
    )

    @Test fun eachOnceAndTheMostImportantFirst() {
        allow(false)
        assertEquals(
            listOf(
                "Needs CONECTR first", "Not allowed yet: Do Not Disturb", "Not allowed yet: Nearby devices", "Not allowed yet: Modify system settings",
                "Not allowed yet: Notifications", "Needs the password of Office",
            ),
            short(Trigger.Several(true, listOf(home, car, Trigger.Wifi("Office"))), *everything),
        )
    }

    @Test fun nothingOnceEverythingIsThere() {
        allow(true)
        FakeConectr.installApp(app)
        app.hasExoMaps()
        FakeConectr.places = news(mapOf("p1" to 150 to true), mapOf("Office" to false))
        PlaceNews.refresh(app)
        WifiJoin.setPassword(app, "Office", "correct horse")
        assertEquals(emptyList<String>(), short(Trigger.Several(true, listOf(home, car, Trigger.Wifi("Office"))), *everything))
    }

    // ── Notifications ───────────────────────────────────────────────────

    /** For what asks for a tap, and for what is one. */
    @Test fun whatComesAsANotification() {
        allow(true)
        shadowOf(app).denyPermissions(POST_NOTIFICATIONS)
        val needed = listOf("Not allowed yet: Notifications")
        for (step in listOf(Action.Wifi(false), Action.Bluetooth(false), Action.Notify("Hello"), Action.TodayBrief, speaker)) assertEquals("$step", needed, short(seven, step))
        for (step in listOf(Action.Dnd(true), Action.Brightness(40), Action.OpenApp("com.music"))) assertEquals("$step", emptyList<String>(), short(seven, step))
        ShadowSettings.setCanDrawOverlays(false)
        assertEquals("Android opens no app from the background without it", needed, short(seven, Action.OpenApp("com.music")))
    }

    // ── Networks and devices ────────────────────────────────────────────

    /** After a restore, or when an AI app made it. One without a password is known too. */
    @Test fun thePasswordOfEachNetwork() {
        val steps = arrayOf(Action.JoinWifi("Office"), Action.JoinWifi("Cafe"), Action.JoinWifi(""))
        assertEquals(listOf("Needs the password of Office", "Needs the password of Cafe"), short(seven, *steps))
        WifiJoin.setPassword(app, "Office", "correct horse")
        WifiJoin.setPassword(app, "Cafe", "")
        assertEquals(emptyList<String>(), short(seven, *steps))
        assertEquals("typed just now, and not saved yet", emptyList<RoutineNeed>(), needs(seven, Action.JoinWifi("Hotel"), typed = setOf("Hotel")))
    }

    @Test fun aNoToAndroidsQuestionAboutNetworks() {
        WifiJoin.setPassword(app, "Office", "correct horse")
        shadowOf(app.getSystemService(AppOpsManager::class.java)).setMode("android:change_wifi_state", Process.myUid(), app.packageName, AppOpsManager.MODE_IGNORED)
        assertEquals(listOf("Not allowed any more: Wi-Fi control"), short(seven, Action.JoinWifi("Office")))
        assertEquals(emptyList<String>(), short(seven, Action.MediaVolume(20)))
    }

    @Test fun aDeviceThatIsNotPairedAnyMore() {
        allow(true)
        val old = Trigger.Bluetooth("00:11:22:33:44:99", "Old Car")
        assertEquals(listOf("Old Car isn't paired any more"), short(Trigger.Several(false, listOf(old, car)), speaker))
        app.getSystemService(BluetoothManager::class.java).adapter.let { shadowOf(it).setEnabled(false) }
        assertEquals("with Bluetooth off nobody can tell", emptyList<String>(), short(old))
    }

    // ── ORBTR ───────────────────────────────────────────────────────────

    @Test fun tagsAndTheComputerNeedOrbtr() {
        allow(true)
        val tapped = Trigger.TagTapped("04:A2", "Desk")
        val lock = Action.OnDevice(DeviceCommand.LOCK)
        assertEquals("once for both", listOf("Needs ORBTR first"), short(tapped, lock))
        FakeOrbtr.install(app, allowed = emptyList())
        assertEquals(listOf("Not allowed yet: ORBTR tags", "Not allowed yet: ORBTR on your computer"), short(tapped, lock))
        FakeOrbtr.install(app, Orbtr.Tag("04:B7", "Kitchen", null))
        assertEquals(listOf("Desk doesn't tell PLANR any more"), short(tapped, lock))
        assertEquals("any will do", emptyList<String>(), short(Trigger.TagTapped(), lock))
        FakeOrbtr.tags = listOf(Orbtr.Tag("04:A2", "Desk", null))
        assertEquals(emptyList<String>(), short(tapped, lock))
    }

    // ── Without names ───────────────────────────────────────────────────

    /** An AI app that isn't told what they are called doesn't read it here either. */
    @Test fun whatIsMissingWithoutItsName() {
        allow(true)
        FakeConectr.installApp(app)
        app.hasExoMaps()
        FakeConectr.places = news()
        PlaceNews.refresh(app)
        FakeOrbtr.install(app)
        val all = needs(
            Trigger.Several(false, listOf(Trigger.Place("p7", "Secret Gym"), Trigger.Bluetooth("00:11:22:33:44:99", "Secret Car"), Trigger.TagTapped("04:A2", "Secret Desk"), Trigger.TagTapped("04:SECRET"))),
            Action.JoinWifi("Secret Office"), Action.ConnectDevice("00:11:22:33:44:98", "Secret Speaker"),
        )
        assertEquals(6, all.count { "secret" in it.short.lowercase() })
        assertEquals(emptyList<String>(), all.map { it.unnamed }.filter { "secret" in it.lowercase() })
        assertEquals(2, all.count { it.unnamed == "Its tag doesn't tell PLANR any more" })
    }

    // ── Places ──────────────────────────────────────────────────────────

    @Test fun placesAndNetworksNeedTwoOtherApps() {
        allow(true)
        fun need() = short(home).single()
        assertEquals("Needs CONECTR first", need())
        assertEquals("a network too", "Needs CONECTR first", short(Trigger.Wifi("Office")).single())
        FakeConectr.installApp(app)
        FakeConectr.carriesPlaces = false
        PlaceNews.refresh(app)
        assertEquals("Needs a newer CONECTR", need())
        FakeConectr.carriesPlaces = true
        PlaceNews.refresh(app)
        assertEquals("Needs ExoMaps first", need())
        app.hasExoMaps()
        assertEquals("Needs your yes in ExoMaps", need())
        FakeConectr.places = news()
        PlaceNews.refresh(app)
        assertEquals("Open ExoMaps once", need())
        FakeConectr.places = news(mapOf("p1" to 150 to null))
        PlaceNews.refresh(app)
        assertEquals("it looks, even if it doesn't know yet", emptyList<String>(), short(home))
        assertEquals("Gym isn't in ExoMaps any more", short(Trigger.Place("p7", "Gym")).single())
    }

    /** In a form: ExoMaps can only look out for what it was asked, and that is what is saved. */
    @Test fun whatIsNotSavedYetIsNotMissingYet() {
        allow(true)
        FakeConectr.installApp(app)
        app.hasExoMaps()
        FakeConectr.places = news()
        PlaceNews.refresh(app)
        fun needs(saved: List<Trigger>) = RoutineNeeds(app).of(Routine.of("Home", Trigger.Several(true, listOf(home, Trigger.Wifi("Office"))), emptyList()), saved = saved).map { it.short }
        assertEquals(emptyList<String>(), needs(saved = emptyList()))
        assertEquals("another place", emptyList<String>(), needs(saved = listOf(home.copy(id = "p2", name = "Work"))))
        assertEquals("farther away", emptyList<String>(), needs(saved = listOf(home.copy(metres = 300))))
        assertEquals(listOf("Open ExoMaps once"), needs(saved = listOf(home)))
        assertEquals(listOf("Open ExoMaps once"), needs(saved = listOf(Trigger.Wifi("Office"))))
    }

    /** What PLANR heard last may be from yesterday. Until it asks again, nobody has to put anything right. */
    @Test fun oldNewsIsNoReasonToWorry() {
        allow(true)
        assertEquals("an app that isn't there needs no asking", "Needs CONECTR first", short(home).single())
        FakeConectr.installApp(app)
        assertEquals("Needs ExoMaps first", short(home).single())
        app.hasExoMaps()
        assertEquals("never asked so far", emptyList<String>(), short(home))
        FakeConectr.places = news()
        PlaceNews.refresh(app)
        assertEquals("Open ExoMaps once", short(home).single())
        PlaceNews.makeOld(app)
        val before = FakeConectr.asked
        assertEquals(emptyList<String>(), short(home))
        assertEquals("CONECTR may take its time", before, FakeConectr.asked)
    }

    // ── Putting it right ────────────────────────────────────────────────

    @Test fun whereEachIsPutRight() {
        allow(false)
        val fixes = needs(home, *everything).associate { it.title to it.fix }
        assertEquals(Fix.Places, fixes["Places"])
        assertEquals(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS, (fixes["Do Not Disturb"] as Fix.Page).intent.action)
        assertEquals(Fix.Ask.DEVICES, fixes["Nearby devices"])
        val system = (fixes["Modify system settings"] as Fix.Page).intent
        assertEquals(Settings.ACTION_MANAGE_WRITE_SETTINGS to "package:${app.packageName}", system.action to system.dataString)
        assertEquals(Fix.Ask.NOTIFICATIONS, fixes["Notifications"])
        assertEquals(Fix.Step(0), fixes["The password of Office"])
    }
}
