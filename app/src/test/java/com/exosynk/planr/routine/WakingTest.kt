package com.exosynk.planr.routine

import android.app.AlarmManager
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.phone.FakeBluetooth
import com.exosynk.planr.phone.FakeDevices
import com.exosynk.planr.phone.FakeSound
import com.exosynk.planr.phone.PairedDevices
import com.exosynk.planr.settle
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDateTime

/** What wakes PLANR for a routine while nobody has it open, and that nothing does without a reason. */
@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class, shadows = [FakeSound::class, FakeBluetooth::class])
@Suppress("DEPRECATION") // Looking into Android's list of alarms, and playing the battery.
class WakingTest {

    private val app = ApplicationProvider.getApplicationContext<PlanrApp>()
    private val audio = app.getSystemService(AudioManager::class.java)
    private val devices = FakeDevices(app)
    private val car = "00:11:22:33:44:02"

    private var phone = PhoneNow(at(12))

    private fun at(hour: Int) = LocalDateTime.of(2026, 11, 9, hour, 0)

    @Before fun start() {
        app.settle()
        PairedDevices.patience = 300
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 10, 0)
    }

    @After fun theRealPhoneAgain() {
        RoutineEngine.look = PhoneNow::read
        PairedDevices.patience = 8_000
    }

    private suspend fun save(t: Trigger, enabled: Boolean = true) {
        Routines.save(app, Routine.of("Drive", t, listOf(Action.MediaVolume(80)), id = 5, enabled = enabled))
        RoutineEngine.handleNow(RoutineEvent.Evaluate)
        app.settle()
    }

    private fun runs() = 5L in RoutineEngine.activeIds(app)

    private suspend fun until(so: () -> Boolean) = withTimeout(5_000) { while (!so()) { shadowOf(Looper.getMainLooper()).idle(); delay(20) } }

    // ── Bluetooth ───────────────────────────────────────────────────────────

    private fun hearsDevices() = app.packageManager.getComponentEnabledSetting(ComponentName(app, DeviceReceiver::class.java)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED

    private fun says(address: String, connected: Boolean) {
        devices.connect(address, connected)
        val device = app.getSystemService(BluetoothManager::class.java).adapter.getRemoteDevice(address)
        app.sendBroadcast(
            Intent(app, DeviceReceiver::class.java)
                .setAction(if (connected) BluetoothDevice.ACTION_ACL_CONNECTED else BluetoothDevice.ACTION_ACL_DISCONNECTED)
                .putExtra(BluetoothDevice.EXTRA_DEVICE, device),
        )
    }

    @Test fun theCarStartsAndEndsIt() = runBlocking {
        devices.pair(car, "Car Audio", volume = 5)
        save(Trigger.Bluetooth(car, "Car Audio"))
        assertFalse(runs())
        says(car, true)
        until { runs() && audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 12 }
        says(car, false)
        until { !runs() }
        assertEquals(10, audio.getStreamVolume(AudioManager.STREAM_MUSIC))
    }

    /** Watches and headphones connect all day. They don't wake PLANR if no routine asks. */
    @Test fun nobodyListensWithoutARoutine() = runBlocking {
        assertFalse(hearsDevices())
        save(Trigger.Several(true, listOf(Trigger.Bluetooth(car, "Car Audio"), Trigger.Power())))
        assertTrue(hearsDevices())
        save(Trigger.Bluetooth(car, "Car Audio"), enabled = false)
        assertFalse(hearsDevices())
        save(Trigger.Bluetooth(car, "Car Audio"))
        Routines.delete(app, 5)
        app.settle()
        assertFalse(hearsDevices())
    }

    // ── The charger ─────────────────────────────────────────────────────────

    private fun nextLook() = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms
        .singleOrNull { shadowOf(it.operation).savedIntent.action == RoutineReceiver.ACTION_LOOK }

    @Test fun theChargerIsLookedAtNowAndThenWithoutWakingThePhone() = runBlocking {
        save(Trigger.Power())
        val look = nextLook()!!
        assertEquals(AlarmManager.ELAPSED_REALTIME, look.type)
        app.sendStickyBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_PLUGGED, BatteryManager.BATTERY_PLUGGED_USB))
        app.sendBroadcast(shadowOf(look.operation).savedIntent)
        until { runs() }
        app.sendStickyBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_PLUGGED, 0))
        app.sendBroadcast(shadowOf(nextLook()!!.operation).savedIntent)
        until { !runs() }
    }

    @Test fun nobodyLooksWithoutAReason() = runBlocking {
        RoutineEngine.look = { phone }
        assertNull(nextLook())
        save(Trigger.Bluetooth(car, "Car Audio"))
        assertNull(nextLook())
        save(Trigger.Several(true, listOf(Trigger.Power(), Trigger.Time(22 * 60, 7 * 60))))
        assertNull("not before 22:00", nextLook())
        phone = PhoneNow(at(22), plugged = false)
        RoutineEngine.handleNow(RoutineEvent.Evaluate)
        assertTrue(nextLook() != null)
        save(Trigger.Power(), enabled = false)
        assertNull(nextLook())
        save(Trigger.Power())
        assertTrue(nextLook() != null)
        Routines.delete(app, 5)
        app.settle()
        assertNull(nextLook())
    }

    /** "Unplugged" counts only after it was plugged in, so both matter. */
    @Test fun alsoWhileItWaitsForTheChargerFirst() = runBlocking {
        RoutineEngine.look = { phone }
        phone = PhoneNow(at(12), plugged = false)
        save(Trigger.Power(plugged = false))
        assertFalse(runs())
        assertTrue(nextLook() != null)
    }

    // ── The phone as it is ──────────────────────────────────────────────────

    @Test fun whatPlanrReadsFromThePhone() {
        devices.pair(car, "Car Audio")
        app.sendStickyBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_PLUGGED, BatteryManager.BATTERY_PLUGGED_WIRELESS))
        val now = PhoneNow.read(app)
        assertEquals(true, now.plugged)
        assertEquals(false, now.device(car))
        devices.connect(car, true)
        assertEquals(true, now.device(car))
        devices.allowed(false)
        assertNull(now.device(car))
    }
}
