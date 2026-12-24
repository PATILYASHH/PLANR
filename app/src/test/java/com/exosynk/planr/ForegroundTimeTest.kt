package com.exosynk.planr

import com.exosynk.planr.engine.ForegroundTime
import com.exosynk.planr.engine.UsageEvent
import com.exosynk.planr.engine.UsageEvent.Type
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ForegroundTimeTest {

    private val min = 60_000L
    private val start = 0L
    private val end = 24 * 60 * min

    private val settings = "com.android.settings"
    private val chrome = "com.android.chrome"
    private val launcher = "com.android.launcher"

    private fun ev(type: Type, atMin: Long, pkg: String? = null, cls: String? = null) =
        UsageEvent(type, atMin * min, pkg, cls)

    private fun minutes(events: List<UsageEvent>, end: Long = this.end): Map<String, Long> =
        ForegroundTime.totals(events, start, end).mapValues { it.value / min }

    @Test fun plainOpenAndClose() {
        val t = minutes(listOf(
            ev(Type.RESUMED, 60, chrome, "Main"),
            ev(Type.PAUSED, 70, chrome, "Main"),
        ))
        assertEquals(10L, t[chrome])
    }

    @Test fun missingPauseEndsWhenAnotherAppComesToFront() {
        // Settings' PAUSED never arrives; the launcher resuming 5 min later ends it.
        val t = minutes(listOf(
            ev(Type.RESUMED, 60, settings, "SubSettings"),
            ev(Type.RESUMED, 65, launcher, "Home"),
            ev(Type.PAUSED, 66, launcher, "Home"),
        ))
        assertEquals(5L, t[settings])
    }

    @Test fun missingPauseEndsWhenScreenTurnsOff() {
        // Before the fix this ran from 9:00 to the end of the day.
        val t = minutes(listOf(
            ev(Type.RESUMED, 9 * 60, settings, "SettingsPanelActivity"),
            ev(Type.SCREEN_OFF, 9 * 60 + 2, "android"),
        ))
        assertEquals(2L, t[settings])
    }

    @Test fun lockScreenAndShutdownEndSessions() {
        val t = minutes(listOf(
            ev(Type.RESUMED, 10, chrome, "Main"),
            ev(Type.KEYGUARD_SHOWN, 13, "android"),
            ev(Type.RESUMED, 20, settings, "Main"),
            ev(Type.SHUTDOWN, 21, "android"),
        ))
        assertEquals(3L, t[chrome])
        assertEquals(1L, t[settings])
    }

    @Test fun rebootWithoutShutdownDropsTheStaleSession() {
        val t = minutes(listOf(
            ev(Type.RESUMED, 10, settings, "FallbackHome"),
            ev(Type.STARTUP, 200, "android"),
        ))
        assertNull(t[settings])
    }

    @Test fun movingBetweenScreensOfOneAppIsOneSession() {
        // A pauses, B resumes, then A's STOPPED arrives after B resumed.
        val t = minutes(listOf(
            ev(Type.RESUMED, 0, settings, "A"),
            ev(Type.PAUSED, 5, settings, "A"),
            ev(Type.RESUMED, 5, settings, "B"),
            ev(Type.STOPPED, 6, settings, "A"),
            ev(Type.PAUSED, 15, settings, "B"),
        ))
        assertEquals(15L, t[settings])
    }

    @Test fun appStillInFrontIsCountedUpToNow() {
        val t = minutes(listOf(ev(Type.RESUMED, 100, chrome, "Main")), end = 130 * min)
        assertEquals(30L, t[chrome])
    }

    @Test fun appAlreadyOpenAtMidnightCountsFromStart() {
        val t = minutes(listOf(ev(Type.PAUSED, 7, chrome, "Main")))
        assertEquals(7L, t[chrome])
    }

    @Test fun lonePauseAfterOtherActivityIsNotCountedFromStart() {
        // Settings was not in front at midnight: the screen came on and Chrome ran first.
        val t = minutes(listOf(
            ev(Type.SCREEN_ON, 60, "android"),
            ev(Type.RESUMED, 61, chrome, "Main"),
            ev(Type.PAUSED, 62, chrome, "Main"),
            ev(Type.PAUSED, 3 * 60 + 57, settings, "Main"),
        ))
        assertNull(t[settings])
        assertEquals(1L, t[chrome])
    }
}
