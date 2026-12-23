package com.exosynk.planr

import com.exosynk.planr.connect.PlanrAi
import com.exosynk.planr.connect.PlanrAi.Change
import com.exosynk.planr.connect.PlanrAi.Suggestion
import com.exosynk.planr.notes.Note
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderCategory
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class PlanrAiTest {
    private val zone = ZoneOffset.UTC
    private val now = 1_766_000_000_000L

    @Test fun snapshotHasTheFormatListsRemindersAndNotes() {
        val s = PlanrAi.buildSnapshot(
            lists = listOf(ReminderCategory(id = 1, name = "Work", color = 0)),
            reminders = listOf(
                Reminder(id = 4, title = "Call bank", dueAt = 5L, categoryId = 1),
                Reminder(id = 5, title = "Old", completed = true, completedAt = 3L),
            ),
            notes = listOf(
                Note(id = 2, title = "Ideas", body = "Plan the trip", updatedAt = 9L),
                Note(id = 3, title = "Gone", body = "x", archived = true),
            ),
            now = now,
        )
        assertEquals("planr-ai", s.getString("format"))
        assertEquals(1, s.getInt("version"))
        assertEquals(now, s.getLong("updatedAt"))
        assertEquals("Work", s.getJSONArray("lists").getJSONObject(0).getString("name"))
        val r = s.getJSONArray("reminders")
        assertEquals(2, r.length())
        assertEquals(1L, r.getJSONObject(0).getLong("listId"))
        assertEquals("none", r.getJSONObject(0).getString("repeat"))
        assertTrue(r.getJSONObject(0).isNull("notes"))
        val n = s.getJSONArray("notes")
        assertEquals(1, n.length())
        assertEquals("Plan the trip", n.getJSONObject(0).getString("body"))
    }

    @Test fun snapshotKeepsUnderTheCapAndDropsTheOldestNotes() {
        val notes = (1..400).map { Note(id = it.toLong(), title = "n$it", body = "x".repeat(3_000), updatedAt = it.toLong()) }
        val s = PlanrAi.buildSnapshot(emptyList(), emptyList(), notes, now)
        assertTrue(s.toString().length <= PlanrAi.MAX_CHARS)
        val kept = s.getJSONArray("notes")
        assertTrue(kept.length() in 1 until 400)
        assertEquals(400L, kept.getJSONObject(0).getLong("id"))
    }

    @Test fun parsesConectrRequestsAndSkipsBadRows() {
        val list = PlanrAi.parseSuggestions(
            """{"version":1,"signedIn":true,"requests":[
              {"id":"a","action":"add_note","payload":{"title":"T","body":"B"},"summary":"New note: T"},
              {"id":"b","action":"add_note","summary":"no payload"},
              {"id":"c","action":"delete_all","payload":{},"summary":"Something"}]}""",
        )
        assertEquals(listOf("a", "c"), list.map { it.id })
        assertTrue(list[0].supported)
        assertFalse(list[1].supported)
        assertTrue(PlanrAi.parseSuggestions("""{"signedIn":false,"requests":[{"id":"a","action":"x","payload":{},"summary":"y"}]}""").isEmpty())
        assertTrue(PlanrAi.parseSuggestions("{").isEmpty())
        assertTrue(PlanrAi.parseSuggestions(null).isEmpty())
    }

    private fun suggestion(action: String, payload: String) = Suggestion("x", action, JSONObject(payload), "s")
    private val existing = mapOf(
        4L to Reminder(id = 4, title = "Call bank", dueAt = 5L),
        6L to Reminder(id = 6, title = "Netflix", dueAt = 5L, allDay = true, externalKey = "xpenc:bill:5"),
        7L to Reminder(id = 7, title = "Done", completed = true),
    )
    private fun plan(s: Suggestion) = PlanrAi.plan(s, { existing[it] }, { it == 1L }, now, zone)
    private fun refused(s: Suggestion) {
        try {
            plan(s)
            fail("expected it to be refused")
        } catch (e: PlanrAi.ApplyException) {
            // expected
        }
    }

    @Test fun addsATimedReminderInAList() {
        val c = plan(suggestion("add_reminder", """{"title":"Dentist","dueAt":1766500000000,"allDay":false,"listId":1}""")) as Change.AddReminder
        assertEquals("Dentist", c.reminder.title)
        assertEquals(1_766_500_000_000L, c.reminder.dueAt)
        assertFalse(c.reminder.allDay)
        assertEquals(1L, c.reminder.categoryId)
    }

    @Test fun addsAnAllDayReminderAndForgetsAMissingList() {
        val c = plan(suggestion("add_reminder", """{"title":"Pay rent","date":"2027-01-01","allDay":true,"listId":99}""")) as Change.AddReminder
        assertTrue(c.reminder.allDay)
        assertEquals(LocalDate.of(2027, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli(), c.reminder.dueAt)
        assertEquals(null, c.reminder.categoryId)
    }

    @Test fun refusesAReminderWithoutATitleOrTime() {
        refused(suggestion("add_reminder", """{"title":"","date":"2027-01-01"}"""))
        refused(suggestion("add_reminder", """{"title":"x"}"""))
        refused(suggestion("add_reminder", """{"title":"x","date":"tomorrow"}"""))
    }

    @Test fun completesAndUpdates() {
        assertEquals(Change.Complete(4), plan(suggestion("complete_reminder", """{"id":4}""")))
        refused(suggestion("complete_reminder", """{"id":7}"""))
        refused(suggestion("complete_reminder", """{"id":99}"""))
        val u = plan(suggestion("update_reminder", """{"id":4,"title":"Call the bank","dueAt":10}""")) as Change.Update
        assertEquals("Call the bank", u.reminder.title)
        assertEquals(10L, u.reminder.dueAt)
        assertEquals(4L, u.reminder.id)
        refused(suggestion("update_reminder", """{"id":4}"""))
        // XPENC owns its reminders.
        refused(suggestion("update_reminder", """{"id":6,"title":"x"}"""))
    }

    @Test fun addsANoteAndRefusesTheRest() {
        val n = plan(suggestion("add_note", """{"title":"Trip","body":"Pack"}""")) as Change.AddNote
        assertEquals("Trip", n.note.title)
        assertEquals("Pack", n.note.body)
        refused(suggestion("delete_note", """{"id":1}"""))
    }
}
