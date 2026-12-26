package com.exosynk.planr.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.forgetMessages
import com.exosynk.planr.nextMessage
import com.exosynk.planr.reminder.AlertStyle
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderCategory
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.reminder.RemindersScreen
import com.exosynk.planr.reminder.Repeat
import com.exosynk.planr.settle
import com.exosynk.planr.ui.components.TabTop
import com.exosynk.planr.ui.theme.ClassicLight
import com.exosynk.planr.ui.theme.Hue
import com.exosynk.planr.use24Hours
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class)
class RemindersScreenTest {

    @get:Rule val phone = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<PlanrApp>()
    private val today = LocalDate.of(2026, 12, 25) // a Friday
    private val now = today.atTime(9, 41)
    private val opened = mutableListOf<String>()
    private var adding = 0

    @Before fun ready() {
        app.settle()
        app.use24Hours(true)
        forgetMessages()
    }

    @After fun leave() = forgetMessages()

    // ── What there is ───────────────────────────────────────────────────

    private fun save(vararg reminders: Reminder) = runBlocking { reminders.forEach { app.db.reminderDao().upsert(it) } }
    private fun all() = runBlocking { app.db.reminderDao().getAll() }
    private fun saved(title: String) = all().single { it.title == title }
    private fun lists() = runBlocking { app.db.reminderCategoryDao().getAll() }.associate { it.name to it.color }
    private fun list(name: String, hue: Hue) = runBlocking { app.db.reminderCategoryDao().upsert(ReminderCategory(name = name, color = hue.stored)) }
    private fun due(title: String, at: LocalDateTime, list: Long? = null, repeat: Repeat = Repeat.NONE, allDay: Boolean = false) =
        Reminder(title = title, dueAt = ReminderTime.toMillis(at), categoryId = list, repeat = repeat.name, allDay = allDay)

    /** The preview's, and one for each section that it leaves out. */
    private fun everything() {
        val home = list("Home", Hue.BLUE)
        val work = list("Work", Hue.ORANGE)
        val xpenc = list("XPENC", Hue.GREEN)
        save(
            due("Pay electricity bill", today.minusDays(1).atTime(18, 0), home),
            due("Credit card due", today.atStartOfDay(), xpenc, allDay = true).copy(notes = "₹4,200 · due 25 Dec\nFrom XPENC", externalKey = "xpenc:card:1"),
            due("Send invoice", today.atTime(13, 0), work),
            due("Call Mum", today.atTime(18, 0), home, Repeat.WEEKLY).copy(contactName = "Mum", contactNumber = "123"),
            due("Buy a cake", today.plusDays(1).atTime(10, 0), home),
            due("Visit the museum", today.plusDays(2).atStartOfDay(), allDay = true),
            due("Book the train", today.plusDays(3).atTime(9, 0)).copy(alertStyle = AlertStyle.ALARM.name),
            Reminder(title = "Renew library card", categoryId = home, noteId = 7),
            due("Post the parcel", today.atTime(8, 0), home).copy(completed = true, completedAt = ReminderTime.toMillis(today.atTime(8, 30))),
        )
    }

    @Composable private fun Screen() = RemindersScreen(
        PaddingValues(top = 28.dp, bottom = 88.dp), { TabTop("Reminders", {}, {}) }, { opened += it }, onAdd = { adding++ }, clock = { now },
    )

    private fun screen(height: Int = 780, check: () -> Unit) = phone.show(ClassicLight, height = height, content = { Screen() }, check = check)

    /** Opens the menu of [title], and does [what] if that is given. */
    private fun menu(title: String, what: String? = null) {
        phone.press("More for $title")
        if (what != null) phone.press(what)
    }

    /** What the message at the bottom offers to take back. */
    private fun undo(message: String) = nextMessage().let {
        assertEquals(message to "Undo", it.text to it.action)
        it.onAction!!()
    }

    // ── Looking ─────────────────────────────────────────────────────────

    @Test fun readableAndReachableInEveryLook() {
        everything()
        save(due("Return the drill", today.minusDays(3).atTime(9, 0)).copy(pinned = true))
        phone.forEachLook({ Screen() }, ALL_OF_IT) { look ->
            phone.waitTillShown("Return the drill")
            if (!phone.gone("Completed")) phone.press("Completed")
            phone.assertAccessible()
        }
    }

    @Test fun drawnInEveryLook() {
        everything()
        phone.forEachLook({ Screen() }) { look ->
            phone.waitTillShown("Send invoice")
            shot("Reminders-${look.id}")
            for ((title, way) in listOf("Pay electricity bill" to 110f, "Credit card due" to -110f)) {
                phone.find(title).performTouchInput { down(center); repeat(8) { moveBy(Offset(way / 8 * density, 0f)) } }
                shot("RemindersSwipe${if (way > 0) "Right" else "Left"}-${look.id}")
                phone.find(title).performTouchInput { moveBy(Offset(-way * density, 0f)); up() }
                phone.waitForIdle()
            }
            menu("Send invoice")
            phone.assertAccessible()
            shot("RemindersMenu-${look.id}")
        }
    }

    @Test fun oneSentenceForEachReminderInItsSection() {
        everything()
        screen(ALL_OF_IT) {
            phone.waitTillShown("Send invoice")
            phone.press("Completed")
            val expected = listOf(
                "Overdue",
                "Pay electricity bill, Yesterday, Home",
                "Today",
                "Credit card due, All day, XPENC, ₹4,200",
                "Send invoice, 13:00, Work",
                "Call Mum, 18:00, weekly, Home",
                "Tomorrow",
                "Buy a cake, 10:00, Home",
                "This week",
                "Visit the museum, Sunday, all day",
                "Later",
                "Book the train, Monday at 09:00, with alarm",
                "No date",
                "Renew library card, Any time, Home",
                "Completed, 1",
                "Post the parcel, Done today, Home",
            )
            assertEquals(expected, phone.spoken().filter { it in expected })
        }
    }

    @Test fun tappingOneOpensIt() {
        save(due("Send invoice", today.atTime(13, 0)))
        screen {
            phone.waitTillShown("Send invoice")
            phone.press("Send invoice")
            assertEquals(listOf("reminder:${saved("Send invoice").id}"), opened)
        }
    }

    @Test fun nothingYet() = screen {
        phone.waitTillShown("No reminders yet")
        phone.press("Add a reminder")
        assertEquals(1, adding)
    }

    @Test fun nothingLeftToDo() {
        save(due("Post the parcel", today.atTime(8, 0)).copy(completed = true, completedAt = 1))
        screen {
            phone.waitTillShown("Nothing left to do")
            assertTrue("closed until it is asked for", phone.gone("Post the parcel"))
            phone.press("Completed")
            phone.onNodeWithText("Post the parcel").assertExists()
        }
    }

    // ── The menu, and swiping ───────────────────────────────────────────

    @Test fun everythingASwipeDoesIsInTheMenuAndInTheActions() {
        everything()
        screen(ALL_OF_IT) {
            phone.waitTillShown("Send invoice")
            fun actions(title: String) =
                phone.onNode(hasText(title) and hasClickAction()).fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions)!!.map { it.label }
            assertEquals(listOf("Mark as done", "Pin to top", "Move to a list", "Delete"), actions("Send invoice"))
            assertEquals(listOf("Mark as done", "Do today", "Pin to top", "Move to a list", "Delete"), actions("Pay electricity bill"))
            assertEquals(listOf("Mark as done", "Call Mum", "Pin to top", "Move to a list", "Delete"), actions("Call Mum"))
            assertEquals(listOf("Mark as done", "Pin to top", "Move to a list", "Open its note", "Delete"), actions("Renew library card"))
            phone.press("Completed")
            assertEquals(listOf("Mark as not done", "Delete"), actions("Post the parcel"))
            menu("Send invoice")
            for (what in actions("Send invoice")) phone.onNode(hasText(what) and hasClickAction()).assertIsDisplayed()
        }
    }

    @Test fun doingItsWorkFromTheMenu() {
        everything()
        screen(ALL_OF_IT) {
            phone.waitTillShown("Send invoice")
            menu("Send invoice", "Mark as done")
            phone.waitTill { saved("Send invoice").completed && phone.gone("Send invoice") }
            undo("Done: Send invoice")
            phone.waitTillShown("Send invoice")
            assertFalse(saved("Send invoice").completed)

            menu("Send invoice", "Delete")
            phone.waitTill { phone.gone("Send invoice") }
            undo("Deleted: Send invoice")
            phone.waitTillShown("Send invoice")

            menu("Pay electricity bill", "Do today")
            phone.waitTill { phone.gone("Yesterday") }
            undo("Moved to today at 18:00: Pay electricity bill")
            phone.waitTillShown("Yesterday")

            menu("Renew library card", "Open its note")
            assertEquals(listOf("note:7"), opened)
        }
    }

    @Test fun pinningAndMovingKeepASnooze() {
        everything()
        save(saved("Send invoice").copy(snoozedUntil = 42))
        screen(ALL_OF_IT) {
            phone.waitTillShown("Send invoice")
            menu("Send invoice", "Pin to top")
            phone.waitTillShown("Pinned")
            assertEquals("Pinned to the top: Send invoice", nextMessage().text)
            menu("Send invoice", "Move to a list")
            phone.press("Home")
            phone.waitTill { saved("Send invoice").categoryId == saved("Buy a cake").categoryId }
            assertEquals("Moved to Home: Send invoice", nextMessage().text)
            menu("Send invoice", "Unpin")
            phone.waitTill { phone.gone("Pinned") }
            assertEquals(42, saved("Send invoice").snoozedUntil)
        }
    }

    @Test fun swipingRightCompletesAndLeftDeletes() {
        everything()
        screen(ALL_OF_IT) {
            phone.waitTillShown("Send invoice")
            phone.onNodeWithText("Send invoice").performTouchInput { swipeRight() }
            phone.waitTill { saved("Send invoice").completed && phone.gone("Send invoice") }
            undo("Done: Send invoice")
            phone.waitTillShown("Send invoice")

            phone.onNodeWithText("Send invoice").performTouchInput { swipeLeft() }
            phone.waitTill { all().none { it.title == "Send invoice" } && phone.gone("Send invoice") }
            undo("Deleted: Send invoice")
            phone.waitTillShown("Send invoice")

            // Not far enough to mean it.
            phone.onNodeWithText("Buy a cake").performTouchInput { swipeRight(startX = 0f, endX = 90f, durationMillis = 900) }
            phone.waitForIdle()
            assertFalse(saved("Buy a cake").completed)
        }
    }

    @Test fun swipingARepeatingOneMovesItOn() {
        save(due("Call Mum", LocalDateTime.now().plusHours(1), repeat = Repeat.WEEKLY))
        val before = saved("Call Mum").dueAt!!
        screen {
            phone.waitTillShown("Call Mum")
            phone.onNodeWithText("Call Mum").performTouchInput { swipeRight() }
            phone.waitTill { saved("Call Mum").dueAt!! > before }
            phone.waitTillShown("Call Mum")
            assertFalse(saved("Call Mum").completed)
        }
    }

    // ── Completed ───────────────────────────────────────────────────────

    @Test fun deletingAllCompletedCanBeUndone() {
        everything()
        save(due("Water plants", today.atTime(8, 0)).copy(completed = true, completedAt = 1))
        screen(ALL_OF_IT) {
            phone.waitTillShown("Completed")
            phone.press("Completed")
            phone.press("Delete all completed")
            phone.waitTill { phone.gone("Completed") }
            assertEquals(8, all().size)
            undo("Deleted 2 completed reminders")
            phone.waitTillShown("Water plants")
            assertEquals(10, all().size)
        }
    }

    @Test fun aLongHistoryIsShownBitByBit() {
        save(*(1..60).map { due("Done $it", today.atTime(8, 0)).copy(completed = true, completedAt = 1000L - it) }.toTypedArray())
        screen(ALL_OF_IT) {
            phone.waitTillShown("Completed")
            phone.press("Completed")
            assertTrue(!phone.gone("Done 20") && phone.gone("Done 21"))
            phone.press("Show 40 more")
            phone.onNodeWithText("Done 60").assertExists()
        }
    }

    // ── Lists ───────────────────────────────────────────────────────────

    @Test fun pickingAListShowsOnlyWhatIsOnIt() {
        everything()
        screen {
            phone.waitTillShown("Send invoice")
            assertTrue(phone.gone("Edit list"))
            phone.press("Work")
            phone.onNode(hasText("Work") and hasClickAction() and !hasText("Send invoice")).assertIsSelected()
            phone.onNodeWithText("Send invoice").assertExists()
            assertTrue(phone.gone("Call Mum") && phone.gone("Completed"))
            phone.onNodeWithText("Edit list").assertIsDisplayed()
            phone.press("All")
            phone.onNodeWithText("Call Mum").assertExists()
        }
    }

    @Test fun aNewList() {
        list("Home", Hue.BLUE)
        screen {
            phone.waitTillShown("Home")
            phone.press("New list")
            phone.onNodeWithText("Save list").assertIsNotEnabled()
            phone.type("Name", " home ")
            phone.onNodeWithText("There is already a list called Home").assertExists()
            phone.onNodeWithText("Save list").assertIsNotEnabled()
            phone.type("Name", "Garden")
            phone.press("Green")
            phone.press("Save list")
            phone.waitTillShown("Nothing in Garden")
            assertEquals(mapOf("Home" to Hue.BLUE.stored, "Garden" to Hue.GREEN.stored), lists())
            phone.onNodeWithText("Garden").assertIsSelected()
        }
    }

    @Test fun changingAndDeletingAList() {
        everything()
        screen {
            phone.waitTillShown("Send invoice")
            phone.press("Work")
            phone.press("Edit list")
            phone.type("Name", "Office")
            phone.press("Red")
            phone.press("Save list")
            phone.waitTillShown("Office")
            assertEquals(Hue.RED.stored, lists()["Office"])

            phone.press("Edit list")
            phone.press("Delete list")
            phone.onNodeWithText("Delete the list Office?").assertIsDisplayed()
            phone.onNodeWithText("Its reminder stays, without a list.").assertIsDisplayed()
            phone.onAllNodes(hasText("Delete list") and hasClickAction()).onLast().performClick()
            phone.waitTill { lists().size == 2 }
            assertEquals(null, saved("Send invoice").categoryId)
            // Back to all of them.
            phone.waitTillShown("Call Mum")
        }
    }

    @Test fun xpencsListKeepsItsName() {
        everything()
        screen {
            phone.waitTillShown("Send invoice")
            phone.press("XPENC")
            phone.press("Edit list")
            phone.onNodeWithText("XPENC's dues come into this list, so it keeps its name.").assertExists()
            phone.press("Teal")
            phone.press("Save list")
            phone.waitTill { lists()["XPENC"] == Hue.TEAL.stored }
        }
    }

    @Test fun theListFormInEveryLook() {
        everything()
        phone.forEachLook({ Screen() }) { look ->
            phone.waitTillShown("Send invoice")
            phone.press("Home")
            phone.assertAccessible()
            shot("RemindersList-${look.id}")
            phone.press("Edit list")
            phone.onNode(hasText("Edit list") and isHeading()).assertIsDisplayed()
            phone.assertAccessible()
            shot("List-${look.id}")
        }
    }
}
