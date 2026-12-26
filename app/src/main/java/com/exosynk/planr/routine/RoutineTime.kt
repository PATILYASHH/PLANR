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

    /** Whether [at] is when it happens. One with an end doesn't happen, it becomes true. */
    fun happensAt(t: Trigger.Time, at: LocalDateTime): Boolean =
        !t.lasts && at.hour * 60 + at.minute == t.start && t.days and dayBit(at.dayOfWeek) != 0

    /** When PLANR must look next: one of its times begins, or one that is running ends. */
    fun nextBoundary(t: Trigger, now: LocalDateTime): LocalDateTime? =
        t.conditions.filterIsInstance<Trigger.Time>().flatMap { listOfNotNull(nextStart(it, now), if (isInWindow(it, now)) it.window.endAt(now) else null) }.minOrNull()
}
