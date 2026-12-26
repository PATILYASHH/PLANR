package com.exosynk.planr.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.forgetMessages
import com.exosynk.planr.hasContacts
import com.exosynk.planr.nextMessage
import com.exosynk.planr.notes.Note
import com.exosynk.planr.reminder.AlertStyle
import com.exosynk.planr.reminder.ContactAction
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderCategory
import com.exosynk.planr.reminder.ReminderContact
import com.exosynk.planr.reminder.ReminderEditor
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.reminder.Repeat
import com.exosynk.planr.settle
import com.exosynk.planr.smart.Drafts
import com.exosynk.planr.ui.theme.ClassicLight
import com.exosynk.planr.ui.theme.Hue
import com.exosynk.planr.use24Hours
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class)
class ReminderFormTest {

    @get:Rule val phone = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<PlanrApp>()
    private val today = LocalDate.of(2026, 12, 25) // a Friday
    private var now = today.atTime(9, 41)
    private var left = 0
    private val notes = mutableListOf<Long>()

    @Before fun ready() {
        app.settle()
        app.use24Hours(true)
        forgetMessages()
    }

    @After fun leave() {
        Drafts.reminder = null
        forgetMessages()
    }

    private fun all() = runBlocking { app.db.reminderDao().getAll() }
    private fun save(r: Reminder) = runBlocking { app.db.reminderDao().upsert(r) }
    private fun list(name: String, hue: Hue) = runBlocking { app.db.reminderCategoryDao().upsert(ReminderCategory(name = name, color = hue.stored)) }

    /** The preview's. */
    private fun callMum(list: Long?) = Reminder(
        title = "Call Mum", notes = "Ask about the weekend", dueAt = ReminderTime.toMillis(today.plusDays(1).atTime(18, 0)),
        repeat = Repeat.WEEKLY.name, earlyMinutes = 10, categoryId = list,
    ).withContact(ReminderContact("Mum", "123"))

    @Composable private fun Form(id: Long = 0, note: Long? = null) =
        ReminderEditor(Modifier.padding(top = 28.dp), id, note, { notes += it }, { left++ }, clock = { now })

    private fun form(id: Long = 0, note: Long? = null, check: () -> Unit) = phone.show(ClassicLight, content = { Form(id, note) }) {
        phone.waitTillShown("Save")
        check()
    }

    private fun row(label: String, value: String) = phone.onNode(hasText(label) and hasText(value) and hasClickAction()).assertExists()
    private fun title(text: String) = phone.onNode(hasSetTextAction() and hasText("Title") and hasText(text)).assertExists()
    private fun press(vararg names: String) = names.forEach { phone.press(it) }

    // ── Looking ─────────────────────────────────────────────────────────

    @Test fun readableAndReachableInEveryLook() {
        val note = runBlocking { app.db.noteDao().upsert(Note(title = "Weekend")) }
        val id = save(callMum(list("Home", Hue.BLUE)).copy(noteId = note, externalKey = "xpenc:bill:1", completed = true, completedAt = 1))
        phone.forEachLook({ Form(id) }, ALL_OF_IT) {
            phone.waitTillShown("Weekend")
            phone.assertAccessible()
        }
    }

    @Test fun drawnInEveryLook() {
        val home = list("Home", Hue.BLUE)
        phone.forEachLook({ remember { Drafts.reminder = callMum(home) }; Form() }) { look ->
            phone.waitTillShown("Home")
            phone.assertAccessible()
            shot("ReminderForm-${look.id}")
        }
    }

    @Test fun whatIsSetIsReadOutWithItsName() {
        val note = runBlocking { app.db.noteDao().upsert(Note(title = "Weekend")) }
        val id = save(callMum(list("Home", Hue.BLUE)).copy(noteId = note))
        form(id) {
            phone.waitTillShown("Weekend")
            val expected = listOf(
                "Edit reminder", "When", "Date, Tomorrow, 26 December", "Time, 18:00", "All day", "Repeat, Every week",
                "Alert", "How, Notification", "Also remind me, 10 min before",
                "More", "List, Home", "Contact, Call Mum", "Note, Weekend", "Pin to top", "Delete reminder",
            )
            assertEquals(expected, phone.spoken().filter { it in expected })
        }
    }

    // ── Filling it in ───────────────────────────────────────────────────

    @Test fun aNewOneIsForTheNextFullHour() = form {
        phone.onNodeWithText("New reminder").assertIsDisplayed()
        row("Date", "Today, 25 December")
        row("Time", "10:00")
        row("Repeat", "Doesn't repeat")
        row("How", "Notification")
        row("Also remind me", "No")
        row("List", "No list")
        row("Contact", "Nobody")
        assertTrue("nothing to delete yet", phone.gone("Delete reminder"))
        phone.onNodeWithText("Save").assertIsNotEnabled()
        phone.type("Title", "  ")
        phone.onNodeWithText("Save").assertIsNotEnabled()
        phone.type("Title", " Buy a cake ")
        press("Save")
        phone.waitTill { left == 1 }
        val made = all().single()
        assertEquals("Buy a cake", made.title)
        assertEquals(today.atTime(10, 0), ReminderTime.toLocal(made.dueAt!!))
    }

    @Test fun everythingThatCanBeSet() {
        val home = list("Home", Hue.BLUE)
        form {
            phone.type("Title", "Buy a cake")
            press("Date", "Tomorrow")
            row("Date", "Tomorrow, 26 December")
            press("Time", "Hour 18", "Minute 30", "Set 18:30")
            row("Time", "18:30")
            press("Repeat", "Every week", "How", "Alarm", "Also remind me", "1 hour before", "List")
            phone.waitTillShown("Home")
            press("Home", "Pin to top")
            phone.type("Details (optional)", "With candles")
            press("Save")
            phone.waitTill { left == 1 }
            val made = all().single()
            val expected = Reminder(
                id = made.id, title = "Buy a cake", notes = "With candles", dueAt = ReminderTime.toMillis(today.plusDays(1).atTime(18, 30)),
                repeat = Repeat.WEEKLY.name, alertStyle = AlertStyle.ALARM.name, earlyMinutes = 60, categoryId = home, pinned = true, createdAt = made.createdAt,
            )
            assertEquals(expected, made)
        }
    }

    @Test fun aTimeCanBeTyped() = form {
        press("Time", "Type the time instead")
        phone.type("Hour", "24")
        phone.onNodeWithText("From 0 to 23").assertExists()
        phone.find("Set 10:00").assertIsNotEnabled()
        phone.type("Hour", "7")
        phone.type("Minute", "4")
        press("Set 07:04")
        row("Time", "07:04")
        // The minutes to pick from go by fives, so none is picked.
        press("Time")
        phone.find("Hour 7").assertIsSelected()
        phone.find("Minute 5").assertIsNotSelected()
        press("Minute 5", "Set 07:05")
        row("Time", "07:05")
    }

    @Test fun aTimeOnATwelveHourClock() {
        app.use24Hours(false)
        form {
            press("Time")
            phone.find("AM").assertIsSelected()
            press("Hour 12", "Minute 15", "Set 12:15 AM", "Time", "PM", "Hour 6", "Set 6:15 PM")
            row("Time", "6:15 PM")
            press("Time", "Type the time instead")
            phone.type("Hour", "13")
            phone.onNodeWithText("From 1 to 12").assertExists()
            phone.type("Hour", "12")
            press("Set 12:15 PM")
            row("Time", "12:15 PM")
        }
    }

    @Test fun withoutADateNothingRings() = form {
        phone.type("Title", "Renew library card")
        press("Date", "No date")
        row("Date", "No date")
        for (gone in listOf("Time", "All day", "Repeat", "How", "Also remind me")) assertTrue(gone, phone.gone(gone))
        press("Date", "Today")
        row("Time", "10:00")
        press("Date", "No date", "Save")
        phone.waitTill { left == 1 }
        assertNull(all().single().dueAt)
    }

    @Test fun lateInTheEveningTodayIsStillToday() {
        now = today.atTime(23, 20)
        form {
            row("Date", "Tomorrow, 26 December")
            row("Time", "00:00")
            press("Date", "No date", "Date", "Today")
            row("Date", "Today, 25 December")
            row("Time", "23:59")
        }
    }

    @Test fun allDaySaysWhenItReminds() = form {
        phone.find("All day").assertIsOff()
        press("All day")
        phone.find("All day").assertIsOn()
        phone.onNodeWithText("Reminds you at 09:00").assertExists()
        assertTrue(phone.gone("Time"))
        press("All day")
        row("Time", "10:00")
    }

    @Test fun anotherMonthsDay() = form {
        press("Date")
        phone.onNodeWithText("December 2026").assertIsDisplayed()
        press("Next month", "Friday 8 January 2027")
        row("Date", "Friday, 8 January 2027")
        // It opens at the month of the day that is set.
        press("Date")
        phone.onNodeWithText("January 2027").assertIsDisplayed()
    }

    @Test fun anUnusualTimeBeforehandCanStay() = form(save(Reminder(title = "Dentist", dueAt = ReminderTime.toMillis(now), earlyMinutes = 45))) {
        row("Also remind me", "45 min before")
        press("Also remind me")
        phone.onNode(hasText("45 min before") and !hasText("Also remind me")).assertIsSelected()
    }

    @Test fun aListCanBeMadeOnTheWay() = form {
        press("List", "New list")
        phone.type("Name", "Garden")
        phone.onNode(hasText("Save") and hasClickAction() and !hasText("Title")).assertExists()
        press("Green", "Save list")
        phone.waitTill { !phone.gone("Garden") }
        row("List", "Garden")
    }

    // ── From what was typed ─────────────────────────────────────────────

    @Test fun aDayInTheTitleIsOffered() = form {
        phone.type("Title", "Pay rent tomorrow at 6pm every month")
        press("Set tomorrow at 18:00, monthly")
        title("Pay rent")
        row("Date", "Tomorrow, 26 December")
        row("Time", "18:00")
        row("Repeat", "Every month")
        assertTrue(phone.gone("Set tomorrow at 18:00, monthly"))
    }

    @Test fun nothingIsOfferedForATitleThatWasThereAlready() {
        app.hasContacts("Mum", "Mum" to "123")
        form(save(Reminder(title = "Call Mum tomorrow at 6pm", dueAt = ReminderTime.toMillis(now)))) {
            assertTrue(phone.gone("Set tomorrow at 18:00"))
            row("Contact", "Nobody")
            phone.type("Title", "Call Mum tomorrow at 7pm")
            phone.press("Set tomorrow at 19:00")
            phone.waitTill { !phone.gone("Remove Mum") }
        }
    }

    @Test fun whoIsNamedInTheTitleIsLinkedOnce() {
        app.hasContacts("Parth", "Parth Patil" to "98765 43210")
        form {
            phone.type("Title", "Message Parth")
            phone.waitTill { !phone.gone("Remove Parth Patil") }
            row("Contact", "Message Parth Patil")
            press("Remove Parth Patil")
            row("Contact", "Nobody")
            phone.type("Title", "Message Parth about the bill")
            phone.waitForIdle()
            row("Contact", "Nobody")
        }
    }

    // ── A contact ───────────────────────────────────────────────────────

    @Test fun linkingAContactByHand() {
        app.hasContacts("Pal", "Pallavi Rao" to "111", "Pallav Shah" to "222")
        form {
            press("Contact")
            assertTrue("nothing was looked for yet", phone.gone("No contact is called \"\""))
            phone.type("Name", "Pal")
            phone.waitTill { !phone.gone("Pallav Shah") }
            // The field stays, to look for someone else.
            phone.onNode(hasSetTextAction() and hasText("Name")).assertExists()
            press("Pallav Shah", "WhatsApp", "Done")
            row("Contact", "WhatsApp Pallav Shah")
            phone.type("Title", "Lunch")
            press("Save")
            phone.waitTill { left == 1 }
            assertEquals(ReminderContact("Pallav Shah", "222", ContactAction.WHATSAPP), all().single().contact)
        }
    }

    @Test fun removingAContact() = form(save(callMum(null))) {
        press("Contact", "Remove Mum", "Done")
        row("Contact", "Nobody")
    }

    @Test fun theContactFormInEveryLook() {
        app.hasContacts("Pal", "Pallavi Rao" to "98765 43210", "Pallav Shah" to "91234 56789")
        phone.forEachLook({ Form() }) { look ->
            phone.waitTillShown("Save")
            phone.press("Contact")
            phone.type("Name", "Pal")
            phone.waitTill { !phone.gone("Pallav Shah") }
            phone.assertAccessible()
            shot("ContactSheet-${look.id}")
            phone.press("Pallav Shah")
            phone.assertAccessible()
        }
    }

    // ── The day and the time ────────────────────────────────────────────

    @Test fun pickingADayInEveryLook() = phone.forEachLook({ Form() }) { look ->
        phone.waitTillShown("Save")
        phone.press("Date")
        phone.assertAccessible()
        shot("Date-${look.id}")
    }

    @Test fun pickingATimeInEveryLook() {
        for (clock24 in listOf(true, false)) {
            app.use24Hours(clock24)
            phone.forEachLook({ Form() }) { look ->
                phone.waitTillShown("Save")
                phone.press("Time")
                phone.assertAccessible()
                shot("Time${if (clock24) 24 else 12}-${look.id}")
                phone.press("Type the time instead")
                phone.assertAccessible()
                shot("Type${if (clock24) 24 else 12}-${look.id}")
            }
        }
    }

    // ── Leaving ─────────────────────────────────────────────────────────

    @Test fun leavingWithChangesAsksFirst() = form {
        phone.type("Title", "Buy a cake")
        press("Close")
        phone.onNodeWithText("Discard your changes?").assertIsDisplayed()
        press("Keep editing")
        assertEquals(0, left)
        title("Buy a cake")
        Espresso.pressBack()
        phone.waitForIdle()
        press("Discard")
        assertEquals(1, left)
        assertTrue(all().isEmpty())
    }

    @Test fun leavingWithoutChangesDoesNotAsk() = form {
        press("Close")
        assertEquals(1, left)
        // Taken back.
        phone.type("Title", "Buy a cake")
        phone.type("Title", "")
        press("Close")
        assertEquals(2, left)
    }

    @Test fun whatCameFromTheAddSheetIsNotLostWithoutAsking() {
        Drafts.reminder = Reminder(title = "Buy a cake", dueAt = ReminderTime.toMillis(today.atTime(18, 0)))
        form {
            title("Buy a cake")
            row("Time", "18:00")
            press("Close")
            phone.onNodeWithText("Discard your changes?").assertIsDisplayed()
        }
        assertNull("it is only used once", Drafts.reminder)
    }

    // ── One that is there already ───────────────────────────────────────

    @Test fun deletingItCanBeUndone() = form(save(callMum(null))) {
        press("Delete reminder")
        phone.waitTill { left == 1 && all().isEmpty() }
        val message = nextMessage()
        assertEquals("Deleted: Call Mum" to "Undo", message.text to message.action)
        message.onAction!!()
        phone.waitTill { all().size == 1 }
    }

    @Test fun fromANoteAndBackToIt() {
        val note = runBlocking { app.db.noteDao().upsert(Note(title = "Christmas dinner", body = "Potatoes")) }
        form(note = note) {
            title("Christmas dinner")
            phone.waitTillShown("Note")
            press("Close")
            assertEquals("nothing was changed yet", 1, left)
            press("Note")
            assertEquals(listOf(note), notes)
            press("Save")
            phone.waitTill { left == 2 }
            assertEquals(note, all().single().noteId)
        }
    }

    @Test fun xpencsOwnReminderSaysSo() = form(save(callMum(null).copy(externalKey = "xpenc:bill:1"))) {
        phone.onNodeWithText(
            "From XPENC, through CONECTR. XPENC keeps the name and date up to date, so edit those in XPENC. Pay or mark it paid there too.",
        ).assertIsDisplayed()
        press("Pin to top", "Save")
        phone.waitTill { left == 1 }
        assertEquals("xpenc:bill:1" to true, all().single().let { it.externalKey to it.pinned })
    }

    @Test fun aCompletedOneSaysThatSavingReopensIt() = form(save(callMum(null).copy(completed = true, completedAt = ReminderTime.toMillis(today.atTime(8, 0))))) {
        phone.onNodeWithText("Done today. Saving it puts it back on your list.").assertIsDisplayed()
        phone.onNodeWithText("Save").assertIsEnabled()
        press("Save")
        phone.waitTill { left == 1 }
        assertFalse(all().single().completed)
    }

    @Test fun oneThatIsGoneMeanwhileLeaves() = phone.show(ClassicLight, content = { Form(99) }) { phone.waitTill { left == 1 } }
}
