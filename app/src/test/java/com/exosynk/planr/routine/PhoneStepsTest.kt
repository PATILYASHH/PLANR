package com.exosynk.planr.routine

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import android.provider.Settings.System.ACCELEROMETER_ROTATION
import android.provider.Settings.System.SCREEN_BRIGHTNESS
import android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.allowChangingSettings
import com.exosynk.planr.onScreen
import com.exosynk.planr.phone.FakeBluetooth
import com.exosynk.planr.phone.FakeDevices
import com.exosynk.planr.phone.FakeSound
import com.exosynk.planr.phone.FakeWifi
import com.exosynk.planr.phone.PairedDevices
import com.exosynk.planr.phone.Radio
import com.exosynk.planr.phone.WifiJoin
import com.exosynk.planr.settle
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/** What the steps do to Wi-Fi, Bluetooth, speakers and the screen, and how it goes back. */
@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class, shadows = [FakeSound::class, FakeBluetooth::class, FakeWifi::class])
@Suppress("DEPRECATION") // Switching Wi-Fi, which here stands for the person.
class PhoneStepsTest {

    private val app = ApplicationProvider.getApplicationContext<PlanrApp>()
    private val audio = app.getSystemService(AudioManager::class.java)
    private val wifi = app.getSystemService(WifiManager::class.java)
    private val shown get() = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications
    private val devices = FakeDevices(app)

    private val jbl = "00:11:22:33:44:01"
    private val car = "00:11:22:33:44:02"
    private val connectJbl = Action.ConnectDevice(jbl, "JBL Flip")

    private val evening = Trigger.Time(18 * 60, 23 * 60)
    private var phone = PhoneNow(at(12))

    private fun at(hour: Int) = LocalDateTime.of(2026, 11, 9, hour, 0)

    @Before fun start() {
        app.settle()
        RoutineEngine.look = { phone }
        PairedDevices.patience = 300
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        app.allowChangingSettings(true)
        FakeWifi.given.clear()
        wifi.isWifiEnabled = false
        volume = 10
        app.onScreen(false)
    }

    @After fun theRealPhoneAgain() {
        RoutineEngine.look = PhoneNow::read
        PairedDevices.patience = 8_000
    }

    private var volume: Int
        get() = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        set(value) = audio.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0)

    private suspend fun evening(vararg steps: Action, id: Long = 5, name: String = "Evening at home", undo: Boolean = true) {
        Routines.save(app, Routine.of(name, evening, steps.toList(), undo, id))
        time(18)
    }

    private suspend fun time(hour: Int) {
        phone = phone.copy(time = at(hour))
        RoutineEngine.handleNow(RoutineEvent.Evaluate)
    }

    private val Notification.title get() = extras.getCharSequence(Notification.EXTRA_TITLE).toString()
    private val Notification.text get() = extras.getCharSequence(Notification.EXTRA_TEXT).toString()
    private fun asked() = shown.map { it.title to it.text }

    // ── One tap ─────────────────────────────────────────────────────────────

    @Test fun wifiNeedsOneTap() = runBlocking {
        evening(Action.Wifi(true))
        assertEquals(listOf("Evening at home" to "Tap to turn Wi-Fi on"), asked())
        assertFalse("an app can't", wifi.isWifiEnabled)
        time(23)
        assertEquals("never tapped, so there is nothing to put back", emptyList<Any>(), asked())
    }

    @Test fun oneMoreTapToPutItBack() = runBlocking {
        evening(Action.Wifi(true))
        wifi.isWifiEnabled = true
        time(19)
        time(23)
        assertEquals(listOf("Evening at home" to "Tap to turn Wi-Fi off"), asked())
    }

    @Test fun nothingIsAskedIfThePhoneIsAsWanted() = runBlocking {
        wifi.isWifiEnabled = true
        evening(Action.Wifi(true), Action.Bluetooth(true))
        assertEquals(emptyList<Any>(), asked())
        time(23)
        assertEquals(emptyList<Any>(), asked())
        assertTrue(devices.on && wifi.isWifiEnabled)
    }

    @Test fun thePersonSwitchedItBackAlready() = runBlocking {
        evening(Action.Bluetooth(false))
        assertEquals(listOf("Evening at home" to "Tap to turn Bluetooth off"), asked())
        devices.on = false
        devices.on = true
        time(23)
        assertEquals(emptyList<Any>(), asked())
    }

    @Test fun whatStaysIsNotAskedFor() = runBlocking {
        evening(Action.Wifi(true), undo = false)
        assertEquals(1, asked().size)
        time(23)
        assertEquals("too late now", emptyList<Any>(), asked())
        evening(Action.Wifi(true), undo = false)
        wifi.isWifiEnabled = true
        time(23)
        assertEquals(emptyList<Any>(), asked())
    }

    @Test fun twoRoutinesWantTheSame() = runBlocking {
        evening(Action.Wifi(true), name = "First", id = 5)
        wifi.isWifiEnabled = true
        Routines.save(app, Routine.of("Second", Trigger.Time(17 * 60, 23 * 60), listOf(Action.Wifi(true)), id = 6))
        time(18)
        RoutineEngine.handleNow(RoutineEvent.Stop(5))
        assertEquals("the second one keeps it on", emptyList<Any>(), asked())
        time(23)
        assertEquals("off, as before both", listOf("Second" to "Tap to turn Wi-Fi off"), asked())
    }

    /** With PLANR on the screen there is no need for a notification. */
    @Test fun runNowOpensTheSwitchAtOnce() = runBlocking {
        Routines.save(app, Routine.of("Evening at home", Trigger.Manual, listOf(Action.Wifi(true), Action.Bluetooth(false)), id = 5))
        app.onScreen(true)
        RoutineEngine.handleNow(RoutineEvent.Manual(5))
        assertEquals(ComponentName(app, OneTapActivity::class.java), shadowOf(app).nextStartedActivity.component)
        assertNull("one at a time", shadowOf(app).nextStartedActivity)
        assertEquals(listOf("Evening at home" to "Tap to turn Bluetooth off"), asked())
        app.onScreen(false)
        RoutineEngine.handleNow(RoutineEvent.Manual(5))
        assertNull(shadowOf(app).nextStartedActivity)
        assertEquals(setOf("Tap to turn Wi-Fi on", "Tap to turn Bluetooth off"), asked().map { it.second }.toSet())
    }

    /** Someone who types in PLANR at 18:00 is not interrupted. */
    @Test fun itsTimeNeverOpensTheSwitch() = runBlocking {
        app.onScreen(true)
        evening(Action.Wifi(true))
        assertNull(shadowOf(app).nextStartedActivity)
        assertEquals(1, asked().size)
    }

    /** Up to Android 12 an app may switch Bluetooth. */
    @Test fun bluetoothByItselfOnOlderPhones() = runBlocking {
        val newest = Build.VERSION.SDK_INT
        try {
            ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", 31)
            devices.on = false
            evening(Action.Bluetooth(true, bySelf = true), id = 5)
            assertTrue(devices.on)
            time(23)
            assertFalse("back by itself too", devices.on)
            evening(Action.Bluetooth(true, bySelf = false), id = 5)
            assertFalse("not what was chosen", devices.on)
            assertEquals(listOf("Evening at home" to "Tap to turn Bluetooth on"), asked())
        } finally {
            ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", newest)
        }
    }

    // ── A speaker ───────────────────────────────────────────────────────────

    @Test fun aSpeakerConnectsAndPlaysAsLoudAsWanted() = runBlocking {
        devices.pair(jbl, "JBL Flip", volume = 14)
        evening(connectJbl, Action.MediaVolume(40))
        assertTrue(devices.connected(jbl))
        assertEquals("40% of 15", 6, volume)
        assertEquals(10, devices.volumeOfThePhone())
        time(23)
        assertFalse(devices.connected(jbl))
        assertEquals("as before", listOf(14, 10), listOf(devices.volumeOf(jbl), volume))
    }

    @Test fun oneThatWasConnectedStaysConnected() = runBlocking {
        devices.pair(jbl, "JBL Flip")
        devices.connect(jbl, true)
        evening(connectJbl)
        time(23)
        assertTrue(devices.connected(jbl))
    }

    /** The phone itself must not play at the speaker's volume. */
    @Test fun aSpeakerThatIsOffLeavesThePhoneAlone() = runBlocking {
        devices.pair(jbl, "JBL Flip", near = false)
        evening(connectJbl, Action.MediaVolume(100), Action.AutoRotate(false))
        assertEquals(10, volume)
        assertEquals(listOf("JBL Flip didn't connect" to "Evening at home: check that it is switched on and near your phone."), asked())
        assertEquals("the next step is still done", 0, Settings.System.getInt(app.contentResolver, ACCELEROMETER_ROTATION, -1))
    }

    @Test fun bluetoothIsOffSoATapComesFirst() = runBlocking {
        devices.pair(jbl, "JBL Flip", volume = 14)
        devices.on = false
        evening(connectJbl, Action.MediaVolume(40), Action.Ringer(RingerMode.SILENT))
        assertEquals(listOf("Evening at home" to "Tap to turn Bluetooth on and connect JBL Flip"), asked())
        assertEquals(10, volume)
        volume = 9
        audio.ringerMode = AudioManager.RINGER_MODE_NORMAL
        devices.on = true
        RoutineEngine.handleNow(RoutineEvent.Tapped(5))
        assertTrue(devices.connected(jbl))
        assertEquals(6, volume)
        assertEquals("only what waited for it", AudioManager.RINGER_MODE_NORMAL, audio.ringerMode)
        assertEquals(emptyList<Any>(), asked())
        time(23)
        assertEquals(listOf(14, 9), listOf(devices.volumeOf(jbl), volume))
    }

    /** Whoever says no to Android's question keeps no other routine waiting. */
    @Test fun theOthersGoOnMeanwhile() = runBlocking {
        devices.on = false
        evening(connectJbl)
        val tapped = launch(Dispatchers.Default) { RoutineEngine.handleNow(RoutineEvent.Tapped(5)) }
        delay(100)
        withTimeout(3_000) { evening(Action.Wifi(true), id = 6, name = "Work") }
        assertTrue("it still waits for Bluetooth", tapped.isActive)
        assertTrue("Work" to "Tap to turn Wi-Fi on" in asked())
        tapped.cancel()
    }

    @Test fun oneQuestionForBluetoothAndItsDevice() = runBlocking {
        devices.pair(jbl, "JBL Flip")
        devices.on = false
        evening(Action.Bluetooth(true), connectJbl)
        assertEquals(listOf("Evening at home" to "Tap to turn Bluetooth on and connect JBL Flip"), asked())
    }

    @Test fun withoutTheRightItSaysWhatToAllow() = runBlocking {
        devices.pair(jbl, "JBL Flip")
        devices.allowed(false)
        evening(connectJbl)
        assertEquals(listOf("JBL Flip didn't connect" to "Evening at home: PLANR needs to be allowed to see nearby devices."), asked())
    }

    /** Android keeps a volume for each speaker: the car's must not go to the phone when you get out. */
    @Test fun theCarsVolumeStaysInTheCar() = runBlocking {
        devices.pair(car, "Car Audio", volume = 5)
        phone = PhoneNow(at(12), device = { it == car && devices.connected(car) })
        Routines.save(app, Routine.of("In the car", Trigger.Bluetooth(car, "Car Audio"), listOf(Action.MediaVolume(80)), id = 5))
        assertEquals(10, volume)
        devices.connect(car, true)
        time(12)
        assertEquals(12, volume)
        devices.connect(car, false)
        time(12)
        assertEquals(10, volume)
    }

    // ── A network ───────────────────────────────────────────────────────────

    @Test fun joiningAndLeavingANetwork() = runBlocking {
        wifi.isWifiEnabled = true
        WifiJoin.setPassword(app, "Office", "correct horse")
        evening(Action.JoinWifi("Office"))
        assertEquals(listOf("Office"), FakeWifi.given.map { it.ssid })
        assertEquals(emptyList<Any>(), asked())
        time(23)
        assertEquals(emptyList<Any>(), FakeWifi.given)
        assertTrue("for the next time", WifiJoin.knows(app, "Office"))
    }

    @Test fun joiningToStay() = runBlocking {
        wifi.isWifiEnabled = true
        evening(Action.JoinWifi("Café", leave = false))
        time(23)
        assertEquals(setOf("Café"), FakeWifi.given.map { it.ssid }.toSet())
    }

    /** Whether the volume and the like go back is another choice, and isn't even shown where only a network is joined. */
    @Test fun leavingDoesNotAskWhetherTheRestGoesBack() = runBlocking {
        wifi.isWifiEnabled = true
        evening(Action.JoinWifi("Office"), Action.JoinWifi("Café", leave = false), Action.MediaVolume(0), undo = false)
        assertEquals(setOf("Office", "Café"), FakeWifi.given.map { it.ssid }.toSet())
        time(23)
        assertEquals(setOf("Café"), FakeWifi.given.map { it.ssid }.toSet())
        assertEquals("this stays", 0, volume)
    }

    /** The one that started later still needs it, and leaves it when it ends. */
    @Test fun aNetworkThatAnotherOneStillUsesIsNotLeft() = runBlocking {
        wifi.isWifiEnabled = true
        evening(Action.JoinWifi("Office"), undo = false)
        Routines.save(app, Routine.of("Late", Trigger.Time(18 * 60, 60), listOf(Action.JoinWifi("Office")), id = 6))
        time(23)
        assertEquals(setOf("Office"), FakeWifi.given.map { it.ssid }.toSet())
        time(1)
        assertEquals(emptyList<Any>(), FakeWifi.given)
    }

    @Test fun wifiIsOffSoATapComesFirst() = runBlocking {
        evening(Action.JoinWifi("Office"))
        assertEquals(listOf("Evening at home" to "Tap to turn Wi-Fi on and join Office"), asked())
        assertEquals("ready for when it is on", setOf("Office"), FakeWifi.given.map { it.ssid }.toSet())
    }

    /** No routine joins it any more, so the phone shouldn't either. */
    @Test fun aNetworkGoesWithItsRoutine() = runBlocking {
        wifi.isWifiEnabled = true
        WifiJoin.setPassword(app, "Office", "correct horse")
        evening(Action.JoinWifi("Office", leave = false))
        Routines.delete(app, 5)
        assertEquals(emptyList<Any>(), FakeWifi.given)
        assertFalse(WifiJoin.knows(app, "Office"))
    }

    // ── The screen ──────────────────────────────────────────────────────────

    private operator fun get(name: String) = Settings.System.getInt(app.contentResolver, name, -1)
    private operator fun set(name: String, value: Int) = Settings.System.putInt(app.contentResolver, name, value).let { }

    @Test fun brightnessAndTurning() = runBlocking {
        this@PhoneStepsTest[SCREEN_BRIGHTNESS] = 200
        this@PhoneStepsTest[SCREEN_BRIGHTNESS_MODE] = 1
        this@PhoneStepsTest[ACCELEROMETER_ROTATION] = 1
        evening(Action.Brightness(40), Action.AutoRotate(false))
        assertEquals(listOf(15, 0, 0), listOf(get(SCREEN_BRIGHTNESS), get(SCREEN_BRIGHTNESS_MODE), get(ACCELEROMETER_ROTATION)))
        time(23)
        assertEquals(listOf(200, 1, 1), listOf(get(SCREEN_BRIGHTNESS), get(SCREEN_BRIGHTNESS_MODE), get(ACCELEROMETER_ROTATION)))
    }

    @Test fun aStepWithoutItsRightIsSkipped() = runBlocking {
        app.allowChangingSettings(false)
        this@PhoneStepsTest[SCREEN_BRIGHTNESS] = 200
        evening(Action.Brightness(40), Action.MediaVolume(40))
        assertEquals(200, get(SCREEN_BRIGHTNESS))
        assertEquals("the next one runs", 6, volume)
    }

    // ── After the tap ───────────────────────────────────────────────────────

    @Test fun theTapOpensAndroidsOwnSwitch() {
        fun opened(radio: Radio, on: Boolean): String? {
            val activity = Robolectric.buildActivity(OneTapActivity::class.java, OneTapActivity.intent(app, 5, radio, on)).create().get()
            return shadowOf(activity).nextStartedActivityForResult?.intent?.action ?: "finished".takeIf { activity.isFinishing }
        }
        assertEquals(Settings.Panel.ACTION_WIFI, opened(Radio.WIFI, true))
        assertEquals("on already", "finished", opened(Radio.BLUETOOTH, true))
        assertEquals("android.bluetooth.adapter.action.REQUEST_DISABLE", opened(Radio.BLUETOOTH, false))
        devices.on = false
        assertEquals("android.bluetooth.adapter.action.REQUEST_ENABLE", opened(Radio.BLUETOOTH, true))
    }
}
