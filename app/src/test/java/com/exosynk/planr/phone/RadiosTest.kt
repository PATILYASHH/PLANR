package com.exosynk.planr.phone

import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.PlanrApp
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** How long PLANR waits for a switch to have switched. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class, shadows = [FakeSound::class, FakeBluetooth::class])
class RadiosTest {

    private val app = ApplicationProvider.getApplicationContext<PlanrApp>()
    private val devices = FakeDevices(app).apply { on = false }

    /** Android says yes at once, and on a slow phone it takes a while until it is so. Asking for a tap meanwhile would come to nothing. */
    @Test fun aSlowPhoneTakesItsTime() = runTest {
        launch { delay(15_000); devices.on = true }
        assertTrue(Radios.becomes(app, Radio.BLUETOOTH, true))
    }

    @Test fun itDoesNotWaitForever() = runTest {
        assertFalse(Radios.becomes(app, Radio.BLUETOOTH, true))
        assertTrue("Android lets a receiver work for less than 25 s: $currentTime", currentTime in 15_000..20_000)
    }
}
