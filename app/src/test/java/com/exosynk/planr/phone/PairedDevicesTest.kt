package com.exosynk.planr.phone

import android.app.Application
import android.bluetooth.BluetoothClass.Device
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.phone.PairedDevices.Kind
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [FakeSound::class, FakeBluetooth::class])
class PairedDevicesTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val devices = FakeDevices(app)

    private val jbl = "00:11:22:33:44:01"
    private val car = "00:11:22:33:44:02"

    @Before fun quick() {
        PairedDevices.patience = 300
    }

    @After fun patient() {
        PairedDevices.patience = 8_000
    }

    @Test fun whatIsPaired() {
        devices.pair(jbl, "JBL Flip")
        devices.pair(car, "Car Audio", Device.AUDIO_VIDEO_CAR_AUDIO)
        devices.pair("00:11:22:33:44:03", "Buds", Device.AUDIO_VIDEO_HEADPHONES)
        devices.pair("00:11:22:33:44:04", "Watch", Device.WEARABLE_WRIST_WATCH, plays = false)
        devices.pair("00:11:22:33:44:05", "Keyboard", Device.Major.PERIPHERAL, plays = false)
        devices.connect(jbl, true)
        assertEquals(
            listOf("JBL Flip" to Kind.SPEAKER, "Buds" to Kind.HEADPHONES, "Car Audio" to Kind.CAR, "Keyboard" to Kind.OTHER, "Watch" to Kind.WATCH),
            PairedDevices.all(app).map { it.name to it.kind },
        )
        assertEquals(listOf("JBL Flip"), PairedDevices.all(app).filter { it.connected }.map { it.name })
        assertEquals(listOf("JBL Flip", "Buds", "Car Audio"), PairedDevices.all(app).filter { it.plays }.map { it.name })
    }

    @Test fun withoutTheRightNothingIsKnown() {
        devices.pair(jbl, "JBL Flip")
        devices.allowed(false)
        assertFalse(PairedDevices.allowed(app))
        assertEquals(emptyList<Any>(), PairedDevices.all(app))
        assertNull(PairedDevices.isConnected(app, jbl))
    }

    @Test fun whileBluetoothIsOffNothingIsConnected() {
        devices.pair(jbl, "JBL Flip")
        devices.connect(jbl, true)
        assertEquals(true, PairedDevices.isConnected(app, jbl))
        devices.on = false
        assertEquals(false, PairedDevices.isConnected(app, jbl))
    }

    @Test fun connectingAndDisconnecting() = runBlocking {
        devices.pair(jbl, "JBL Flip")
        assertTrue(PairedDevices.connect(app, jbl))
        assertTrue(devices.connected(jbl))
        assertTrue("connected already", PairedDevices.connect(app, jbl))
        assertTrue(PairedDevices.disconnect(app, jbl))
        assertFalse(devices.connected(jbl))
    }

    @Test fun oneThatIsAwayDoesNotConnect() = runBlocking {
        devices.pair(jbl, "JBL Flip", near = false)
        assertFalse(PairedDevices.connect(app, jbl))
        devices.on = false
        assertFalse(PairedDevices.connect(app, jbl))
    }

    /** For phones whose Android doesn't tell: what PLANR heard counts, until the phone restarts. */
    @Test fun whatPlanrHeard() {
        Settings.Global.putInt(app.contentResolver, Settings.Global.BOOT_COUNT, 7)
        assertNull(PairedDevices.heardOf(app, jbl))
        PairedDevices.heard(app, jbl, true)
        assertEquals(true, PairedDevices.heardOf(app, jbl))
        PairedDevices.heard(app, jbl, false)
        assertEquals(false, PairedDevices.heardOf(app, jbl))
        PairedDevices.heard(app, car, true)
        Settings.Global.putInt(app.contentResolver, Settings.Global.BOOT_COUNT, 8)
        assertNull(PairedDevices.heardOf(app, car))
    }
}
