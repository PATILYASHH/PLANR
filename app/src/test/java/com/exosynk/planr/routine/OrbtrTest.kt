package com.exosynk.planr.routine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class OrbtrTest {

    private val now = LocalDateTime.of(2026, 12, 26, 17, 30, 0)
    private fun tag(uid: String, at: LocalDateTime?) = Orbtr.Tag(uid, null, at)

    @Test fun readsOrbtrsTimes() {
        assertEquals(LocalDateTime.of(2026, 12, 26, 17, 30, 5, 123_456_000), Orbtr.time("2026-12-26T17:30:05.123456"))
        assertEquals(LocalDateTime.of(2026, 12, 26, 17, 30, 5), Orbtr.time("2026-12-26T17:30:05"))
        assertNull(Orbtr.time("yesterday"))
        assertNull(Orbtr.time(null))
    }

    /** Only a tap ORBTR itself recorded just now counts, so another app can't make one up. */
    @Test fun aTapCountsOnlyIfOrbtrSawItJustNow() {
        val tags = listOf(tag("04:A2", now.minusSeconds(3)), tag("04:B7", now.minusMinutes(10)), tag("04:C1", null))
        assertTrue(Orbtr.tappedJustNow(tags, "04:A2", now))
        assertFalse(Orbtr.tappedJustNow(tags, "04:B7", now))
        assertFalse(Orbtr.tappedJustNow(tags, "04:C1", now))
        assertFalse(Orbtr.tappedJustNow(tags, "04:FF", now))
        assertFalse(Orbtr.tappedJustNow(emptyList(), "04:A2", now))
    }

    @Test fun whatOrbtrIsAskedToRun() {
        assertEquals("{\"url\":\"https://exosynk.com\"}", Orbtr.params(Action.OnDevice(DeviceCommand.OPEN_LINK, "https://exosynk.com")).toString())
        assertEquals("{\"name\":\"Spotify\"}", Orbtr.params(Action.OnDevice(DeviceCommand.OPEN_APP, "Spotify")).toString())
        assertEquals("{}", Orbtr.params(Action.OnDevice(DeviceCommand.LOCK)).toString())
    }

    @Test fun commandsKeepOrbtrsNames() {
        DeviceCommand.entries.forEach { assertEquals(it, DeviceCommand.of(it.id)) }
        assertNull(DeviceCommand.of("formatDisk"))
        assertEquals(
            listOf("openUrl", "launchApp", "mediaPlayPause", "mediaNext", "toggleMute", "lockPc", "sleepPc", "screenshot"),
            DeviceCommand.entries.map { it.id },
        )
    }

    @Test fun onlyWebLinks() {
        assertTrue(DeviceCommand.isLink("https://exosynk.com"))
        assertTrue(DeviceCommand.isLink(" http://192.168.1.4:8080 "))
        assertFalse(DeviceCommand.isLink("file:///etc/passwd"))
        assertFalse(DeviceCommand.isLink("https://"))
        assertFalse(DeviceCommand.isLink("https://a b"))
    }
}
