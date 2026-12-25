package com.exosynk.planr.time

import android.content.Context
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class TimeTextTest {

    private val today = LocalDate.of(2026, 12, 25) // a Friday
    private val now = today.atTime(9, 41)
    private val t = TimeText(is24Hour = true, locale = Locale.US)
    private val t12 = TimeText(is24Hour = false, locale = Locale.US)

    @Test fun timesUseTheClockThePhoneUses() {
        assertEquals("18:00", t.time(LocalTime.of(18, 0)))
        assertEquals("6:00 PM", t12.time(LocalTime.of(18, 0)))
        assertEquals("07:05", t.time(7 * 60 + 5))
        assertEquals("12:05 AM", t12.time(5))
        assertEquals("00:00", t.time(24 * 60)) // a window that ends at midnight
    }

    @Test fun followsThePhonesSetting() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "24")
        assertEquals("18:00", TimeText.of(context).time(LocalTime.of(18, 0)))
        Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "12")
        assertEquals("6:00 PM", TimeText.of(context).time(LocalTime.of(18, 0)))
    }

    @Test fun nearbyDaysHaveNames() {
        assertEquals("Yesterday", t.day(today.minusDays(1), today))
        assertEquals("Today", t.day(today, today))
        assertEquals("Tomorrow", t.day(today.plusDays(1), today))
        assertEquals("Monday", t.day(today.plusDays(3), today))
        assertEquals("Thursday", t.day(today.plusDays(6), today))
    }

    @Test fun otherDaysHaveDates() {
        // A week from now is Friday again: the bare name would sound like today.
        assertEquals("Friday 1 January 2027", t.day(today.plusDays(7), today))
        assertEquals("Wednesday 23 December", t.day(today.minusDays(2), today))
    }

    @Test fun daysGoneByAreShort() {
        assertEquals("Today", t.past(today, today))
        assertEquals("Yesterday", t.past(today.minusDays(1), today))
        assertEquals("Wednesday", t.past(today.minusDays(2), today))
        assertEquals("Saturday", t.past(today.minusDays(6), today))
        assertEquals("a week ago was a Friday too", "18 December", t.past(today.minusDays(7), today))
        assertEquals("25 December 2025", t.past(today.minusYears(1), today))
    }

    @Test fun dayAndTimeTogether() {
        assertEquals("Tomorrow at 18:00", t.at(today.plusDays(1).atTime(18, 0), false, now))
        assertEquals("Today, all day", t.at(today.atStartOfDay(), true, now))
        assertEquals("Yesterday at 6:00 PM", t12.at(today.minusDays(1).atTime(18, 0), false, now))
    }

    @Test fun insideASentenceOnlyNamesOfDaysAreCapitalised() {
        assertEquals("tomorrow at 18:00", t.at(today.plusDays(1).atTime(18, 0), false, now, inSentence = true))
        assertEquals("Monday at 07:00", t.at(today.plusDays(3).atTime(7, 0), false, now, inSentence = true))
        assertEquals("tomorrow", t.day(today.plusDays(1), today, inSentence = true))
        assertEquals("Today, 25 December", t.date(today, today))
        assertEquals("Tomorrow, 26 December", t.date(today.plusDays(1), today))
        assertEquals("Monday, 28 December", t.date(today.plusDays(3), today))
        assertEquals("Friday, 8 January 2027", t.date(today.plusDays(14), today))
        assertEquals("every day", t.days(EVERY_DAY, inSentence = true))
        assertEquals("Mon to Fri", t.days(0b0011111, inSentence = true))
    }

    @Test fun repeatingDaysInWords() {
        assertEquals("Every day", t.days(EVERY_DAY))
        assertEquals("Mon to Fri", t.days(0b0011111))
        assertEquals("Sat and Sun", t.days(0b1100000))
        assertEquals("Mon, Wed", t.days(0b0000101))
        assertEquals("Once", t.days(0))
    }
}
