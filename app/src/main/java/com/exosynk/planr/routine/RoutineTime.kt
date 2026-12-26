package com.exosynk.planr.routine

import com.exosynk.planr.time.MinuteWindow
import com.exosynk.planr.time.dayBit
import java.time.LocalDateTime

/** Pure time math for time-triggered routines (unit-tested). */
object RoutineTime {

    private val Trigger.Time.window get() = if (allDay) MinuteWindow(0, 0, days) else MinuteWindow(start, end, days)

    /** True while a time *window* is running. */
    fun isInWindow(t: Trigger.Time, now: LocalDateTime): Boolean =
        t.lasts && t.window.isActiveAt(now)

    /** Next start strictly after [now]. */
    fun nextStart(t: Trigger.Time, now: LocalDateTime): LocalDateTime? {
        for (i in 0L..8L) {
            val day = now.toLocalDate().plusDays(i)
            if (t.days and dayBit(day.dayOfWeek) == 0) continue
            val at = day.atStartOfDay().plusMinutes(if (t.allDay) 0 else t.start.toLong())
            if (at.isAfter(now)) return at
        }
        return null
    }

    /** Next moment the routine engine must wake up for this trigger (a start, or the end of a running window). */
    fun nextBoundary(t: Trigger.Time, now: LocalDateTime): LocalDateTime? {
        val start = nextStart(t, now)
        val end = if (isInWindow(t, now)) t.window.endAt(now) else null
        return listOfNotNull(start, end).minOrNull()
    }
}
