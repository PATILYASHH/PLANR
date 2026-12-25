package com.exosynk.planr.notes

import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.time.TimeText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

class NoteTextTest {

    private val t = TimeText(is24Hour = true, Locale.UK)
    private val zone = ZoneId.systemDefault()
    private val today = LocalDate.of(2026, 12, 25) // a Friday
    private val now = today.atTime(9, 41)

    private fun list(vararg items: Pair<String, Boolean>) =
        Note(isChecklist = true, checklist = Checklist.encode(items.map { (text, done) -> ChecklistItem(text, done) }))

    private val shopping = list("Milk" to true, "Rice, 5 kg" to false, "Batteries" to false)
    private val wifi = Note(title = "Wi-Fi", body = "Router is behind the TV", updatedAt = ReminderTime.toMillis(today.minusDays(3).atTime(8, 0)))

    private fun due(at: LocalDateTime?, allDay: Boolean = false) = Reminder(title = "Shopping", dueAt = at?.let { ReminderTime.toMillis(it, zone) }, allDay = allDay)
    private fun foot(n: Note, vararg reminders: Reminder) = n.foot(t, now, reminders.toList(), zone)

    // ── What it is called ───────────────────────────────────────────────

    @Test fun withoutATitleItIsCalledByItsFirstWords() {
        assertEquals("Wi-Fi", wifi.name)
        assertEquals("Milk", Note(title = " ", body = "\n  \n  Milk\nEggs").name)
        assertEquals("Milk", shopping.name)
        assertEquals("Note", Note().name)
    }

    // ── The last line of its card ───────────────────────────────────────

    @Test fun aListSaysHowFarItIs() {
        assertEquals("1 of 3 done", foot(shopping))
        assertEquals("a list without anything on it", "Tuesday", foot(list().copy(updatedAt = wifi.updatedAt)))
    }

    @Test fun otherNotesSayWhenTheyWereWritten() = assertEquals("Tuesday", foot(wifi))

    @Test fun aReminderIsNamedWithItsTime() {
        assertEquals("1 of 3 done, reminder at 18:30", foot(shopping, due(today.atTime(18, 30))))
        assertEquals("Reminder at 18:30", foot(wifi, due(today.atTime(18, 30))))
        assertEquals("Reminder tomorrow at 09:00", foot(wifi, due(today.plusDays(1).atTime(9, 0))))
        assertEquals("Reminder today, all day", foot(wifi, due(today.atTime(9, 0), allDay = true)))
        assertEquals("With a reminder", foot(wifi, due(null)))
    }

    @Test fun oneThatIsLateSaysSo() {
        assertEquals("Reminder overdue since 08:00", foot(wifi, due(today.atTime(8, 0))))
        assertEquals("Reminder overdue since yesterday", foot(wifi, due(today.minusDays(1).atTime(8, 0))))
    }

    @Test fun ofSeveralRemindersTheFirstOneThatIsLeftCounts() {
        val done = due(today.atTime(10, 0)).copy(completed = true)
        assertEquals("Reminder at 18:30", foot(wifi, due(null), due(today.plusDays(1).atTime(9, 0)), done, due(today.atTime(18, 30))))
        assertEquals("Tuesday", foot(wifi, done))
    }

    // ── Long ones ───────────────────────────────────────────────────────

    @Test fun whatIsShortStaysAsItIs() {
        assertEquals("Router is behind the TV", shortened("Router is behind the TV\n\n"))
        assertEquals("one two", shortened("one two", most = 7))
        assertEquals("a\nb", shortened("a\nb", lines = 2))
    }

    @Test fun aLongTextEndsWithAWholeWord() {
        assertEquals("one two…", shortened("one two three", most = 7))
        assertEquals("one two…", shortened("one two three", most = 10))
        assertEquals("one two…", shortened("one two, three", most = 10))
        assertEquals("a\nb…", shortened("a\nb\nc", lines = 2))
    }

    @Test fun oneWithoutSpacesIsCutSomewhereButNotInsideASign() {
        assertEquals("abcd…", shortened("abcdefghij", most = 4))
        assertEquals("😀…", shortened("😀😀😀", most = 3))
    }

    // ── Saving ──────────────────────────────────────────────────────────

    @Test fun onlyWritingCountsAsEditing() {
        val at = 5_000L
        assertNull("nothing changed", wifi.since(wifi, at))
        assertNull("an empty line was added", shopping.copy(checklist = Checklist.encode(shopping.items + ChecklistItem(" "))).since(shopping, at))
        assertEquals(wifi.copy(color = 3, pinned = true), wifi.copy(color = 3, pinned = true).since(wifi, at))
        assertEquals(wifi.copy(title = "Router", updatedAt = at), wifi.copy(title = " Router ").since(wifi, at))
        assertEquals(wifi.copy(body = "Gone", updatedAt = at), wifi.copy(body = "Gone").since(wifi, at))
    }

    @Test fun linesThatStayedEmptyAreLeftOut() {
        val typed = shopping.copy(checklist = Checklist.encode(listOf(ChecklistItem(""), ChecklistItem("Milk"), ChecklistItem("  "))))
        assertEquals(listOf(ChecklistItem("Milk")), typed.since(shopping, 5_000)!!.items)
    }

    // ── From text to a list and back ────────────────────────────────────

    @Test fun textBecomesAListLineByLine() {
        val n = Note(body = "Milk\n\nRice, 5 kg").asChecklist()
        assertEquals(listOf(ChecklistItem("Milk"), ChecklistItem("Rice, 5 kg")), n.items)
        assertEquals("", n.body)
    }

    @Test fun whatWasTickedIsStillKnownAfterGoingBack() {
        val text = shopping.asText()
        assertEquals("☑ Milk\nRice, 5 kg\nBatteries", text.body)
        assertEquals(false, text.isChecklist)
        assertEquals("nothing is left of the list", "", text.checklist)
        assertEquals(shopping.items, text.asChecklist().items)
    }

    @Test fun linesStillEmptyAreNoText() = assertEquals("Milk", list("" to false, "Milk" to false).asText().body)
}
