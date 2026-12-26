package com.exosynk.planr.smart

import com.exosynk.planr.reminder.Repeat
import com.exosynk.planr.routine.Trigger
import com.exosynk.planr.time.EVERY_DAY
import com.exosynk.planr.time.TimeText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale

class SmartAddTest {

    private val friday = LocalDate.of(2026, 12, 25)
    private val saturday = friday.plusDays(1)
    private val now = friday.atTime(9, 41)
    private val t = TimeText(is24Hour = true, locale = Locale.US)

    private fun read(text: String, day: LocalDate? = null) = SmartAdd.read(text, now, day)
    private fun understood(text: String, day: LocalDate? = null) = SmartAdd.understood(read(text, day), t, now)

    @Test fun saysWhatItUnderstood() {
        assertEquals("Reminder, tomorrow at 18:00", understood("Call Mum tomorrow at 6pm"))
        assertEquals("Reminder, today at 18:00", understood("call Mum at 6pm"))
        assertEquals("Reminder, Monday at 19:00", understood("gym monday 7pm"))
        assertEquals("Reminder, Monday, all day", understood("rent on monday"))
        assertEquals("Reminder, no date", understood("buy a cake"))
        assertEquals("Reminder, today at 21:00, every day", understood("vitamins every day at 9 pm"))
        assertEquals("Alarm, tomorrow at 06:30", understood("wake me at 6:30"))
        assertEquals("Alarm at 06:30, Mon to Fri", understood("wake me at 6:30 weekdays"))
        assertEquals("Alarm at 06:30, every day", understood("wake me at 6:30 every day"))
        assertEquals("Note", understood("note: gift ideas for mom"))
    }

    @Test fun whatIsForWeekdaysStartsOnOne() {
        assertEquals("Reminder, Monday at 07:00, weekdays", understood("gym weekdays at 7am"))
        assertEquals("Reminder, tomorrow at 09:00, every week", understood("gym every weekend at 9am"))
        assertEquals("today's 07:00 is over", "Reminder, Friday 1 January 2027 at 07:00, every week", understood("gym every friday at 7am"))
        assertEquals("Alarm at 06:00, Sat", understood("wake me every week at 6am"))
    }

    @Test fun anAlarmNeedsATime() {
        assertFalse(SmartAdd.canAdd(read("wake me up")))
        assertFalse(SmartAdd.canAdd(read("wake me up", saturday)))
        assertEquals("Alarm. Add a time, like \"at 6:30\"", understood("wake me up", saturday))
        assertTrue(SmartAdd.canAdd(read("wake me at 6:30")))
        assertFalse(SmartAdd.canAdd(read("  ")))
    }

    // ── A day picked in Today ───────────────────────────────────────────

    @Test fun aPickedDayAppliesWhenTheTextNamesNone() {
        assertEquals(saturday.atTime(7, 0), read("gym at 7", saturday).at)
        assertEquals(saturday.atTime(16, 0), read("dentist at 4", saturday).at)
        assertEquals("Reminder, tomorrow, all day", understood("buy a cake", saturday))
        // Words that only look like a day's or a month's name.
        assertEquals(saturday.atTime(19, 0), read("buy sunscreen and money for the market at 7pm", saturday).at)
        assertEquals(saturday, read("wake me at 6:30", saturday).at?.toLocalDate())
    }

    @Test fun theTextWinsOverThePickedDay() {
        assertEquals(friday.plusDays(3).atTime(19, 0), read("gym monday 7pm", saturday).at)
        assertEquals(LocalDate.of(2027, 1, 5).atTime(19, 0), read("gym on 5 jan at 7pm", saturday).at)
        assertEquals(now.plusMinutes(20), read("check the oven in 20 min", saturday).at)
        assertEquals(friday.atTime(20, 0), read("film tonight", saturday).at)
    }

    @Test fun aDayThatIsOverIsNoDayToPlan() {
        assertEquals(friday.atTime(19, 0), read("gym at 7", friday.minusDays(2)).at)
        assertNull(read("buy a cake", friday).at)
        assertNull(read("buy a cake", friday.minusDays(2)).at)
    }

    // ── Into a form ─────────────────────────────────────────────────────

    @Test fun whatWasTypedGoesIntoTheReminderForm() {
        val r = SmartAdd.reminder(read("Call Mum tomorrow at 6pm"), null, now)
        assertEquals("Call Mum", r.title)
        assertEquals(saturday.atTime(18, 0), due(r.dueAt))
        assertFalse(r.allDay)
        // "Wake me" and a time make an alarm; asked for as a reminder, its days still count.
        val weekdays = SmartAdd.reminder(read("wake me at 6:30 weekdays"), null, now)
        assertEquals(Repeat.WEEKDAYS, weekdays.repeatRule)
        assertEquals(LocalDateTime.of(2026, 12, 28, 6, 30), due(weekdays.dueAt))
    }

    @Test fun withNothingTypedTheReminderFormStartsAtTheNextFullHour() {
        assertEquals(friday.atTime(10, 0), due(SmartAdd.reminder(read(""), null, now).dueAt))
        val onSaturday = SmartAdd.reminder(read("", saturday), null, now)
        assertEquals(saturday, due(onSaturday.dueAt).toLocalDate())
        assertTrue(onSaturday.allDay)
    }

    @Test fun whatWasTypedGoesIntoTheAlarmForm() {
        val once = SmartAdd.alarm(read("wake me at 6:30"), now)
        assertEquals(6 to 30, once.hour to once.minute)
        assertNull("it rings the next time the clock gets there", once.date)
        assertEquals("2026-12-26", SmartAdd.alarm(read("gym at 10:30", saturday), now).date)
        assertEquals("Gym", SmartAdd.alarm(read("gym at 7"), now).label)
        assertEquals(EVERY_DAY, SmartAdd.alarm(read("vitamins every day at 9 pm"), now).daysMask)
        assertEquals(0b0011111, SmartAdd.alarm(read("wake me at 6:30 weekdays"), now).daysMask)
        assertEquals(0b0000001, SmartAdd.alarm(read("gym every monday at 7pm"), now).daysMask)
        // No time typed: the usual start of a new alarm, not midnight.
        assertEquals(7 to 0, SmartAdd.alarm(read("gym", saturday), now).let { it.hour to it.minute })
    }

    @Test fun whatWasTypedGoesIntoTheNoteAndRoutineForms() {
        assertEquals("Gift ideas for mom", SmartAdd.note(read("note: gift ideas for mom")).title)
        // A note keeps every word, also those that are a date elsewhere.
        assertEquals("Questions for the dentist tomorrow", SmartAdd.note(read("Questions for the dentist tomorrow")).title)
        val long = "Things to ask. Why does the tooth on the left hurt when I drink something cold, and what can I do about it?"
        assertEquals("Things to ask.", SmartAdd.note(read(long)).title)
        assertEquals(long, SmartAdd.note(read(long)).body)
        assertEquals("Bedtime", SmartAdd.routine(read("bedtime")).name)
    }

    /** When it runs could be anything, so nothing is made up. */
    @Test fun aRoutineHasTheTimeThatWasTypedOrNone() {
        fun starts(text: String) = SmartAdd.routine(read(text)).parsedTrigger
        assertEquals(Trigger.Several(true, emptyList()), starts(""))
        assertEquals(Trigger.Several(true, emptyList()), starts("bedtime"))
        assertEquals(Trigger.Several(true, emptyList()), starts("rent on monday"))
        assertEquals(Trigger.Time(22 * 60), starts("bedtime at 10pm"))
        assertEquals(Trigger.Time(7 * 60, days = 0b0000001), starts("gym every monday at 7am"))
    }

    private fun due(at: Long?): LocalDateTime = com.exosynk.planr.reminder.ReminderTime.toLocal(at!!)
}
