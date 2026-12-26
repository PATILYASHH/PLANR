package com.exosynk.planr.time

import android.content.Context
import android.text.format.DateFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Times and days in words, the same everywhere in PLANR, on the 12 or 24-hour clock the phone uses. */
class TimeText(val is24Hour: Boolean, val locale: Locale = Locale.getDefault()) {

    private val clock = DateTimeFormatter.ofPattern(if (is24Hour) "HH:mm" else "h:mm a", locale)

    fun time(t: LocalTime): String = t.format(clock)

    fun time(minuteOfDay: Int): String = time(LocalTime.MIN.plusMinutes(minuteOfDay.toLong()))

    /** "Today", "Monday" within the coming week, otherwise the date; [inSentence] "today". */
    fun day(d: LocalDate, today: LocalDate, inSentence: Boolean = false): String = when {
        inSentence && d in today.minusDays(1)..today.plusDays(1) -> day(d, today).lowercase()
        d == today -> "Today"
        d == today.plusDays(1) -> "Tomorrow"
        d == today.minusDays(1) -> "Yesterday"
        d.isAfter(today) && d.isBefore(today.plusDays(7)) -> d.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
        else -> wholeDate(d, today)
    }

    /** The day and its date, whatever day it is: "Friday 25 December". The year only if it isn't [today]'s. */
    fun wholeDate(d: LocalDate, today: LocalDate): String =
        d.format(DateTimeFormatter.ofPattern(if (d.year == today.year) "EEEE d MMMM" else "EEEE d MMMM yyyy", locale))

    /** A day gone by, in short: "Today", "Yesterday", "Tuesday", "12 December". */
    fun past(d: LocalDate, today: LocalDate): String = when {
        !d.isBefore(today.minusDays(1)) -> day(d, today)
        d.isAfter(today.minusDays(7)) -> d.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
        else -> d.format(DateTimeFormatter.ofPattern(if (d.year == today.year) "d MMMM" else "d MMMM yyyy", locale))
    }

    /** A day with its date, for a form: "Tomorrow, 26 December", "Friday, 8 January 2027". */
    fun date(d: LocalDate, today: LocalDate): String {
        val near = d in today.minusDays(1)..today.plusDays(1)
        val name = if (near) day(d, today) else d.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
        return "$name, " + d.format(DateTimeFormatter.ofPattern(if (d.year == today.year) "d MMMM" else "d MMMM yyyy", locale))
    }

    /** "Tomorrow at 18:00", "Today, all day"; [inSentence] "tomorrow at 18:00". */
    fun at(at: LocalDateTime, allDay: Boolean, now: LocalDateTime, inSentence: Boolean = false): String {
        val day = day(at.toLocalDate(), now.toLocalDate(), inSentence)
        return if (allDay) "$day, all day" else "$day at ${time(at.toLocalTime())}"
    }

    /** A saved day mask in words: "Mon to Fri", "Mon, Wed". */
    fun days(mask: Int, inSentence: Boolean = false): String = when (mask) {
        0 -> if (inSentence) "once" else "Once"
        EVERY_DAY -> if (inSentence) "every day" else "Every day"
        WEEKDAYS -> "${short(DayOfWeek.MONDAY)} to ${short(DayOfWeek.FRIDAY)}"
        WEEKEND -> "${short(DayOfWeek.SATURDAY)} and ${short(DayOfWeek.SUNDAY)}"
        else -> DayOfWeek.entries.filter { mask and dayBit(it) != 0 }.joinToString(", ") { short(it) }
    }

    private fun short(d: DayOfWeek) = d.getDisplayName(TextStyle.SHORT, locale)

    companion object {
        private const val WEEKDAYS = 0b0011111
        private const val WEEKEND = 0b1100000

        fun of(context: Context) = TimeText(DateFormat.is24HourFormat(context))
    }
}

/**
 * A day of a calendar for a screen reader: "Saturday 26 December, selected, 2 planned".
 *
 * @param planned null where the calendar doesn't show how much there is.
 */
fun dayLabel(d: LocalDate, today: LocalDate, selected: Boolean, planned: Int?, locale: Locale): String = listOfNotNull(
    d.format(DateTimeFormatter.ofPattern(if (d.year == today.year) "EEEE d MMMM" else "EEEE d MMMM yyyy", locale)),
    "today".takeIf { d == today },
    "selected".takeIf { selected },
    planned?.let { if (it == 0) "nothing planned" else "$it planned" },
).joinToString(", ")
