package com.exosynk.planr.alarm

import com.exosynk.planr.time.TimeText
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

val Alarm.name: String get() = label.ifBlank { "Alarm" }

val Alarm.time: LocalTime get() = LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59))

/** Its name, and the time that tells it from others of that name: "Wake up, 07:00". */
fun Alarm.said(t: TimeText): String = "$name, ${t.time(time)}"

/** The ring that is skipped, until it is over. */
fun Alarm.skips(now: LocalDateTime, zone: ZoneId = ZoneId.systemDefault()): LocalDateTime? =
    if (skippedAt == 0L || !isRepeating) null else AlarmTime.toLocal(skippedAt, zone).takeIf { it.isAfter(now) }

/** When it rings and what it takes to stop it: "Mon to Fri, solve 3 sums to stop", "Off, every day". */
fun Alarm.about(t: TimeText, now: LocalDateTime, group: AlarmGroup?): String {
    val quiet = when {
        !enabled -> "Off"
        group?.enabled == false -> "Group is off"
        else -> null
    }
    val today = now.toLocalDate()
    // Without a date, the day depends on when it is turned on.
    val next = if (isRepeating || (quiet != null && date == null)) null else AlarmTime.next(this, now)
    val day = if (next != null) t.day(next.toLocalDate(), today, inSentence = quiet != null) else t.days(daysMask, inSentence = quiet != null)
    return listOfNotNull(
        quiet, day,
        skips(now)?.let { "skips ${t.day(it.toLocalDate(), today, inSentence = true)}" },
        "solve 3 sums to stop".takeIf { challenge == DismissChallenge.MATH },
    ).joinToString(", ")
}

/** As a form saves it: turned on, with nothing skipped, and with a date only if that is still to come. */
fun Alarm.ready(now: LocalDateTime): Alarm =
    copy(label = label.trim(), enabled = true, skippedAt = 0, date = date.takeIf { !isRepeating && AlarmTime.next(this, now) != null })

internal fun minutes(n: Int): String = if (n == 1) "1 minute" else "$n minutes"
