package com.exosynk.planr

import com.exosynk.planr.connect.XpencDues
import com.exosynk.planr.connect.XpencDues.Due
import com.exosynk.planr.connect.XpencDues.Kind
import com.exosynk.planr.reminder.Reminder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class XpencDuesTest {
    private val zone = ZoneOffset.UTC
    private fun due(key: String = "bill:5", date: LocalDate = LocalDate.of(2026, 12, 5)) =
        Due(key, Kind.BILL, "Netflix", "₹649", incoming = false, date = date, notifyDaysBefore = 3)
    private fun millis(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
    private val now = millis(LocalDate.of(2026, 11, 30)) + 18 * 3_600_000L
    private fun plan(existing: List<Reminder>, dues: List<Due>, dismissed: Map<String, Long> = emptyMap(), now: Long = this.now) =
        XpencDues.plan(existing, dues, categoryId = 9, dismissed = dismissed, now = now, zone = zone)

    @Test fun parsesTheFeedAndSkipsBadRows() {
        val feed = XpencDues.parse(
            """{"format":"xpenc-dues","version":1,"updatedAt":5,"dues":[
              {"key":"bill:5","kind":"bill","title":"Netflix","amount":"₹649","direction":"pay","due":"2026-12-05","notifyDaysBefore":3},
              {"key":"lent:2","kind":"lent","title":"Parth","direction":"receive","due":"2026-12-10","notifyDaysBefore":99},
              {"key":"../etc","kind":"bill","title":"x","due":"2026-12-05"},
              {"key":"bill:6","kind":"rocket","title":"x","due":"2026-12-05"},
              {"key":"bill:7","kind":"bill","title":"x","due":"tomorrow"}]}"""
        )!!
        assertEquals(2, feed.dues.size)
        assertEquals("Collect from Parth", XpencDues.titleFor(feed.dues[1]))
        assertEquals(7, feed.dues[1].notifyDaysBefore)
        assertTrue(feed.dues[1].incoming)
    }

    @Test fun loanEmisAndGoalsReadAsWhatTheyAre() {
        val feed = XpencDues.parse(
            """{"format":"xpenc-dues","version":1,"updatedAt":5,"dues":[
              {"key":"bill:1","kind":"bill","title":"HDFC auto","amount":"₹15000","direction":"pay","due":"2026-12-05","notifyDaysBefore":3,"into":"loan","account":"Home loan"},
              {"key":"bill:2","kind":"bill","title":"Monthly","direction":"pay","due":"2026-12-06","notifyDaysBefore":1,"into":"goal","account":"Trip"},
              {"key":"emi:7","kind":"emi","title":"Car loan","amount":"₹9000","direction":"pay","due":"2026-12-10","notifyDaysBefore":3},
              {"key":"bill:3","kind":"bill","title":"Netflix","direction":"pay","due":"2026-12-05","notifyDaysBefore":3,"into":"moon"}]}"""
        )!!
        val titles = feed.dues.map { XpencDues.titleFor(it) }
        assertEquals(listOf("Home loan EMI", "Save for Trip", "Pay Car loan EMI", "Netflix auto-pay"), titles)
        assertTrue(XpencDues.notesFor(feed.dues[0]).contains("keep the money in the account"))
        assertTrue(XpencDues.notesFor(feed.dues[2]).contains("Mark it paid in XPENC"))
        assertEquals("₹15000", XpencDues.amountIn(XpencDues.notesFor(feed.dues[0])))
        assertNull(XpencDues.amountIn(XpencDues.notesFor(feed.dues[0].copy(amount = null))))
        // An EMI with no Auto rule isn't posted by itself: past its day it stays open.
        val past = Due("emi:7", Kind.EMI, "Car loan", null, false, LocalDate.of(2026, 11, 20), 3)
        assertEquals(1, plan(emptyList(), listOf(past)).upserts.size)
    }

    @Test fun rejectsOtherFormats() {
        assertNull(XpencDues.parse("""{"format":"planr-backup","version":1}"""))
        assertNull(XpencDues.parse("""{"format":"xpenc-dues","version":2,"dues":[]}"""))
        assertNull(XpencDues.parse("not json"))
    }

    @Test fun newDueBecomesAnAllDayReminder() {
        val p = plan(emptyList(), listOf(due()))
        val r = p.upserts.single()
        assertEquals("xpenc:bill:5", r.externalKey)
        assertEquals("Netflix auto-pay", r.title)
        assertTrue(r.allDay)
        assertEquals(millis(LocalDate.of(2026, 12, 5)), r.dueAt)
        assertEquals(3 * 24 * 60, r.earlyMinutes)
        assertEquals(9L, r.categoryId)
    }

    @Test fun unchangedDueWritesNothing() {
        val first = plan(emptyList(), listOf(due())).upserts.single().copy(id = 1)
        assertTrue(plan(listOf(first), listOf(due())).isEmpty)
    }

    @Test fun tickedOffStaysDoneUntilXpencMovesTheDate() {
        val done = plan(emptyList(), listOf(due())).upserts.single()
            .copy(id = 1, completed = true, completedAt = 1)
        assertTrue(plan(listOf(done), listOf(due())).isEmpty)

        val next = LocalDate.of(2027, 1, 5)
        val r = plan(listOf(done), listOf(due(date = next))).upserts.single()
        assertFalse(r.completed)
        assertEquals(1L, r.id)
        assertEquals(millis(next), r.dueAt)
    }

    @Test fun goneFromXpencRemovesOpenOnesAndKeepsHistory() {
        val open = Reminder(id = 1, title = "a", externalKey = "xpenc:bill:5")
        val done = Reminder(id = 2, title = "b", externalKey = "xpenc:bill:6", completed = true)
        assertEquals(listOf(1L), plan(listOf(open, done), emptyList()).deletes)
    }

    @Test fun aDeletedOneStaysGoneForThatDateOnly() {
        val dismissed = mapOf("xpenc:bill:5" to millis(LocalDate.of(2026, 12, 5)))
        assertTrue(plan(emptyList(), listOf(due()), dismissed).isEmpty)
        val next = LocalDate.of(2027, 1, 5)
        assertEquals(millis(next), plan(emptyList(), listOf(due(date = next)), dismissed).upserts.single().dueAt)
    }

    @Test fun aBillPastItsDayWasPostedByXpencSoItIsTickedOff() {
        val past = LocalDate.of(2026, 11, 28)
        assertTrue(plan(emptyList(), listOf(due(date = past))).isEmpty)
        val open = plan(emptyList(), listOf(due()), now = millis(LocalDate.of(2026, 12, 1))).upserts.single().copy(id = 1)
        val r = plan(listOf(open), listOf(due()), now = millis(LocalDate.of(2026, 12, 6))).upserts.single()
        assertTrue(r.completed)
        // A cash reminder isn't posted by itself: it stays open, overdue.
        val cash = Due("reminder:1", Kind.REMINDER, "Rent", null, false, past, 0)
        assertFalse(plan(emptyList(), listOf(cash)).upserts.single().completed)
    }

    @Test fun keepsTheUsersListAndDropsDuplicates() {
        val mine = plan(emptyList(), listOf(due())).upserts.single().copy(id = 1, categoryId = 4)
        val stray = mine.copy(id = 2)
        val p = plan(listOf(mine, stray), listOf(due()))
        assertTrue(p.upserts.isEmpty())
        assertEquals(listOf(2L), p.deletes)
    }
}
