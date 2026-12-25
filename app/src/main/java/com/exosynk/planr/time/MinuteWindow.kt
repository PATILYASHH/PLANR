package com.exosynk.planr.time

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime

/** Bit for one day in a saved day mask: bit 0 = Monday … bit 6 = Sunday. */
fun dayBit(day: DayOfWeek): Int = 1 shl (day.value - 1)

const val EVERY_DAY = 0b1111111

/**
 * A daily stretch of time, in minutes after midnight, on the days in [days].
 * [start] later than [end] runs past midnight and belongs to the day it starts on.
 * The same start and end is the whole day.
 */
data class MinuteWindow(val start: Int, val end: Int, val days: Int = EVERY_DAY) {

    fun isActiveAt(now: LocalDateTime): Boolean {
        val minute = now.hour * 60 + now.minute
        fun on(day: DayOfWeek) = days and dayBit(day) != 0
        val today = now.dayOfWeek
        return when {
            start == end -> on(today)
            start < end -> on(today) && minute in start until end
            else -> (on(today) && minute >= start) || (on(today.minus(1)) && minute < end)
        }
    }

    /** The day the window running at [now] began: yesterday, once an overnight one has passed midnight. */
    fun startDate(now: LocalDateTime): LocalDate {
        val minute = now.hour * 60 + now.minute
        return if (start > end && minute < end) now.toLocalDate().minusDays(1) else now.toLocalDate()
    }

    /** When the window running at [now] ends. Only meaningful while [isActiveAt] is true. */
    fun endAt(now: LocalDateTime): LocalDateTime {
        val day = startDate(now)
        return when {
            start == end -> day.plusDays(1).atStartOfDay()
            start < end -> day.atStartOfDay().plusMinutes(end.toLong())
            else -> day.plusDays(1).atStartOfDay().plusMinutes(end.toLong())
        }
    }
}
