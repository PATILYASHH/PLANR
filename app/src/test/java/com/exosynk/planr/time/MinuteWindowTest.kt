package com.exosynk.planr.time

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime

class MinuteWindowTest {

    // 2026-11-09 is a Monday
    private fun at(day: Int, h: Int, m: Int = 0) = LocalDateTime.of(2026, 11, day, h, m)

    @Test fun daytimeWindowKeepsToItsDaysAndHours() {
        val w = MinuteWindow(9 * 60, 17 * 60, days = 0b0011111)
        assertTrue(w.isActiveAt(at(9, 9)))
        assertTrue(w.isActiveAt(at(9, 16, 59)))
        assertFalse(w.isActiveAt(at(9, 8, 59)))
        assertFalse(w.isActiveAt(at(9, 17)))
        assertFalse(w.isActiveAt(at(14, 10))) // Saturday
    }

    @Test fun overnightWindowBelongsToTheDayItStarts() {
        val w = MinuteWindow(23 * 60, 7 * 60, days = dayBit(DayOfWeek.FRIDAY))
        assertTrue(w.isActiveAt(at(13, 23, 30)))  // Friday night
        assertTrue(w.isActiveAt(at(14, 6, 59)))   // Saturday morning
        assertFalse(w.isActiveAt(at(14, 7)))
        assertFalse(w.isActiveAt(at(14, 23, 30))) // Saturday night
        assertFalse(w.isActiveAt(at(13, 6)))      // Friday morning is Thursday's night
    }

    @Test fun overnightWindowEndsTheNextMorning() {
        val w = MinuteWindow(23 * 60, 7 * 60)
        assertEquals(at(10, 7), w.endAt(at(9, 23, 15)))
        // After midnight it is still the window that began the evening before.
        assertEquals(LocalDate.of(2026, 11, 9), w.startDate(at(10, 2)))
        assertEquals(at(10, 7), w.endAt(at(10, 2)))
    }

    @Test fun daytimeWindowEndsTheSameDay() {
        assertEquals(at(9, 20), MinuteWindow(17 * 60, 20 * 60).endAt(at(9, 18)))
    }

    @Test fun sameStartAndEndIsTheWholeDay() {
        val w = MinuteWindow(0, 0, days = dayBit(DayOfWeek.MONDAY))
        assertTrue(w.isActiveAt(at(9, 0)))
        assertTrue(w.isActiveAt(at(9, 23, 59)))
        assertFalse(w.isActiveAt(at(10, 0)))
        assertEquals(at(10, 0), w.endAt(at(9, 12)))
    }

    @Test fun daysCountFromMonday() {
        // Saved alarms and routines store their days this way.
        assertEquals(1, dayBit(DayOfWeek.MONDAY))
        assertEquals(64, dayBit(DayOfWeek.SUNDAY))
        assertEquals(EVERY_DAY, DayOfWeek.entries.sumOf { dayBit(it) })
    }
}
