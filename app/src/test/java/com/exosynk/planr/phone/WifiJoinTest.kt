package com.exosynk.planr.phone

import android.app.AppOpsManager
import android.app.Application
import android.net.wifi.WifiManager
import android.os.Process
import androidx.test.core.app.ApplicationProvider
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

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [FakeWifi::class])
class WifiJoinTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val wifi = app.getSystemService(WifiManager::class.java)

    @Before fun nothingSuggestedYet() {
        FakeWifi.given.clear()
        FakeWifi.ever.clear()
    }

    private fun suggested() = FakeWifi.given.map { Triple(it.ssid, it.passphrase, it.isEnhancedOpen) }

    /** One entry for each kind of protection: PLANR can't know which one the network has. */
    @Test fun withAPassword() {
        WifiJoin.setPassword(app, "Office", "correct horse")
        assertTrue(WifiJoin.join(app, "Office"))
        assertEquals(listOf(Triple("Office", "correct horse", false)), suggested())
        shadowOf(wifi).setWpa3SaeSupported(true)
        WifiJoin.leave(app, "Office")
        assertTrue(WifiJoin.join(app, "Office"))
        assertEquals("WPA2 and WPA3", 2, FakeWifi.given.size)
        assertTrue("again is fine", WifiJoin.join(app, "Office"))
        assertEquals(2, FakeWifi.given.size)
    }

    @Test fun withoutAPassword() {
        assertTrue(WifiJoin.join(app, "Café"))
        assertEquals("open, and open but encrypted", listOf(Triple("Café", null, false), Triple("Café", null, true)), suggested())
    }

    @Test fun leavingOneLeavesTheOthers() {
        WifiJoin.join(app, "Café")
        WifiJoin.join(app, "Library")
        WifiJoin.leave(app, "Café")
        assertEquals(setOf("Library"), FakeWifi.given.map { it.ssid }.toSet())
    }

    @Test fun aNewPasswordReplacesTheOldOne() {
        WifiJoin.setPassword(app, "Office", "first password")
        WifiJoin.join(app, "Office")
        WifiJoin.setPassword(app, "Office", "second password")
        WifiJoin.join(app, "Office")
        assertEquals(listOf("second password"), FakeWifi.given.map { it.passphrase })
    }

    /** Whoever takes the step away wants Android to forget the network too. */
    @Test fun whatNoRoutineJoinsIsForgotten() {
        listOf("Office", "Home").forEach { WifiJoin.setPassword(app, it, "a long password"); WifiJoin.join(app, it) }
        WifiJoin.tidy(app, wanted = setOf("Home"))
        assertEquals(setOf("Home"), FakeWifi.given.map { it.ssid }.toSet())
        assertFalse(WifiJoin.knows(app, "Office"))
        assertTrue(WifiJoin.knows(app, "Home"))
    }

    /** Android asks at the first suggestion, and takes it for good. So this one is taken back at once. */
    @Test fun androidsQuestionComesEarlyAndOnce() {
        WifiJoin.setPassword(app, "Office", "correct horse")
        WifiJoin.askAndroid(app, "Office")
        assertEquals(listOf("Office") to emptyList<Any>(), FakeWifi.ever.toList() to suggested())
        WifiJoin.askAndroid(app, "Office")
        assertEquals(1, FakeWifi.ever.size)
        assertFalse("nothing but passwords is there", WifiJoin.knows(app, "asked"))
    }

    /** A routine joined it, so Android has asked already. */
    @Test fun whatIsSuggestedAlreadyStays() {
        WifiJoin.join(app, "Library")
        val before = suggested()
        WifiJoin.askAndroid(app, "Library")
        assertEquals(before, suggested())
    }

    @Test fun whatIsWrongWithWhatWasTyped() {
        fun wrong(name: String, password: String) = WifiJoin.wrong(name, password)
        assertNull(wrong("Office", "correct horse"))
        assertNull("open", wrong("Café", ""))
        assertEquals("Type the network's name.", wrong(" ", "correct horse"))
        assertEquals("This name is too long for a Wi-Fi network.", wrong("é".repeat(17), ""))
        assertNull("32 letters", wrong("e".repeat(32), ""))
        assertEquals("The password needs at least 8 characters.", wrong("Office", "1234567"))
        assertEquals("The password can have 63 characters at most.", wrong("Office", "1".repeat(64)))
        assertEquals("A Wi-Fi password has only plain letters, digits and signs.", wrong("Office", "contraseña"))
    }

    /** "No thanks" to Android's question takes the right away. */
    @Test fun refused() {
        assertFalse(WifiJoin.refused(app))
        shadowOf(app.getSystemService(AppOpsManager::class.java)).setMode("android:change_wifi_state", Process.myUid(), app.packageName, AppOpsManager.MODE_IGNORED)
        assertTrue(WifiJoin.refused(app))
    }
}
