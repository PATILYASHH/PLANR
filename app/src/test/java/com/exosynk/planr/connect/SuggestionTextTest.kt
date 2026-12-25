package com.exosynk.planr.connect

import com.exosynk.planr.connect.PlanrAi.Suggestion
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderCategory
import com.exosynk.planr.time.TimeText
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Locale

/** What a suggestion would do, in words, before it is accepted. */
class SuggestionTextTest {

    private val now = LocalDateTime.of(2026, 12, 25, 9, 41)
    private val t = TimeText(is24Hour = true, Locale.UK)
    private val home = ReminderCategory(id = 3, name = "Home", color = 0)
    private val cake = Reminder(id = 8, title = "Buy a cake", notes = "From the baker", dueAt = ms(now.toLocalDate().plusDays(1).atTime(10, 0)), categoryId = 3)

    private fun ms(at: LocalDateTime) = at.toInstant(ZoneOffset.UTC).toEpochMilli()

    private fun said(action: String, payload: String, summary: String = "Something"): SuggestionText = suggestionText(
        Suggestion("1", action, JSONObject(payload), summary), listOf(cake), listOf(home), t, now, ZoneOffset.UTC,
    )

    @Test fun aNewReminder() {
        val s = said("add_reminder", """{"title":"Buy a cake","dueAt":${cake.dueAt},"listId":3}""")
        assertEquals(listOf("New reminder", "Buy a cake", "Tomorrow at 10:00, in Home"), listOf(s.kind, s.title, s.detail))
        assertNull(s.problem)
        assertEquals("Friday 1 January 2027, all day\nBring the form", said("add_reminder", """{"title":"Dentist","date":"2027-01-01","notes":"Bring the form"}""").detail)
    }

    @Test fun aNewNote() {
        val s = said("add_note", """{"title":"Questions for the dentist","body":"Ask about the tooth"}""")
        assertEquals(listOf("New note", "Questions for the dentist", "Ask about the tooth"), listOf(s.kind, s.title, s.detail))
        assertEquals("a long one is only started", 281, said("add_note", JSONObject().put("title", "Long").put("body", "x".repeat(5000)).toString()).detail.length)
    }

    @Test fun somethingDone() {
        val s = said("complete_reminder", """{"id":8}""")
        assertEquals(listOf("Mark as done", "Buy a cake", "Tomorrow at 10:00, in Home"), listOf(s.kind, s.title, s.detail))
    }

    @Test fun aChangeNamesOnlyWhatChanges() {
        val s = said("update_reminder", """{"id":8,"title":"Buy two cakes","dueAt":${ms(now.toLocalDate().atTime(17, 0))}}""")
        assertEquals("Change a reminder", s.kind)
        assertEquals("Buy a cake", s.title)
        assertEquals("New title: Buy two cakes\nNew time: Today at 17:00", s.detail)
        assertEquals("New details: 12 candles", said("update_reminder", """{"id":8,"notes":"12 candles"}""").detail)
        assertEquals("Removes its details", said("update_reminder", """{"id":8,"notes":""}""").detail)
        assertEquals("Nothing changes", said("update_reminder", """{"id":8,"title":"Buy a cake"}""").detail)
    }

    @Test fun saysWhyItCantBeAccepted() {
        val gone = said("complete_reminder", """{"id":99}""", summary = "Mark \"Post\" as done")
        assertEquals("Mark \"Post\" as done", gone.title)
        assertEquals("That reminder isn't in PLANR any more", gone.problem)
        val unknown = said("delete_all", "{}", summary = "Delete everything")
        assertEquals("Delete everything", unknown.title)
        assertEquals("PLANR can't do this one yet", unknown.problem)
    }
}
