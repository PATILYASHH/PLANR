package com.exosynk.planr.alarm

import com.exosynk.planr.time.TimeText
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

class AlarmTextTest {

    private val t = TimeText(is24Hour = true, Locale.UK)
    private val today = LocalDate.of(2026, 12, 25) // a Friday
    private val now = today.atTime(9, 41)
    private val workdays = Alarm(label = "Wake up", daysMask = 0b0011111)
    private val once = Alarm(label = "Airport", hour = 5, minute = 30)

    private fun says(a: Alarm, group: AlarmGroup? = null) = a.about(t, now, group)

    @Test fun named() {
        assertEquals("Wake up, 07:00", workdays.said(t))
        assertEquals("Alarm, 05:30", once.copy(label = " ").said(t))
    }

    @Test fun whenItRings() {
        assertEquals("Mon to Fri", says(workdays))
        assertEquals("Every day", says(workdays.copy(daysMask = 0b1111111)))
        assertEquals("Tomorrow", says(once))
        assertEquals("Today", says(once.copy(hour = 21)))
        assertEquals("Monday", says(once.copy(date = "2026-12-28")))
        assertEquals("Friday 8 January 2027", says(once.copy(date = "2027-01-08")))
    }

    @Test fun offIsSaidFirst() {
        assertEquals("Off, Mon to Fri", says(workdays.copy(enabled = false)))
        assertEquals("Off, every day", says(workdays.copy(enabled = false, daysMask = 0b1111111)))
        assertEquals("Off, once", says(once.copy(enabled = false)))
        assertEquals("it has rung", "Off, once", says(once.copy(enabled = false, date = "2026-12-24")))
        assertEquals("Off, tomorrow", says(once.copy(enabled = false, date = "2026-12-26")))
    }

    @Test fun soIsAGroupThatIsOff() {
        val off = AlarmGroup(1, "Workdays", enabled = false)
        assertEquals("Group is off, Mon to Fri", says(workdays, off))
        assertEquals("Off, Mon to Fri", says(workdays.copy(enabled = false), off))
        assertEquals("Group is off, once", says(once, off))
        assertEquals("Mon to Fri", says(workdays, off.copy(enabled = true)))
    }

    @Test fun aSkippedDayIsNamedUntilItIsOver() {
        fun skips(day: Int) = says(workdays.copy(skippedAt = AlarmTime.toMillis(LocalDate.of(2026, 12, day).atTime(7, 0))))
        assertEquals("Mon to Fri, skips Monday", skips(28))
        assertEquals("Mon to Fri", skips(25))
        val daily = workdays.copy(daysMask = 0b1111111, skippedAt = AlarmTime.toMillis(today.plusDays(1).atTime(7, 0)))
        assertEquals("Every day, skips tomorrow", says(daily))
    }

    @Test fun howItStopsIsSaidWhenATapIsNotEnough() {
        assertEquals("Mon to Fri, solve 3 sums to stop", says(workdays.copy(dismissChallenge = DismissChallenge.MATH.name)))
    }

    /** Whatever the form shows, only a day that is still to come is saved. */
    @Test fun readyToBeSaved() {
        val a = once.copy(enabled = false, skippedAt = 7)
        assertEquals(once, a.ready(now))
        assertEquals(once, a.copy(date = "2026-12-24").ready(now))
        assertEquals("05:30 is over for today", once, a.copy(date = "2026-12-25").ready(now))
        assertEquals("2026-12-25", a.copy(hour = 21, date = "2026-12-25").ready(now).date)
        assertEquals("2026-12-28", a.copy(date = "2026-12-28").ready(now).date)
        assertEquals("it rings on its days", null, a.copy(date = "2026-12-28", daysMask = 1).ready(now).date)
    }
}
