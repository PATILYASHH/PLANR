package com.exosynk.planr.ui

import android.content.Intent
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.forgetMessages
import com.exosynk.planr.nextMessage
import com.exosynk.planr.notes.Checklist
import com.exosynk.planr.notes.ChecklistItem
import com.exosynk.planr.notes.Note
import com.exosynk.planr.notes.NoteEditor
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.settle
import com.exosynk.planr.smart.Drafts
import com.exosynk.planr.smart.ShareActivity
import com.exosynk.planr.ui.onboarding.Onboarding
import com.exosynk.planr.ui.theme.ClassicLight
import com.exosynk.planr.use24Hours
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class)
class NoteFormTest {

    @get:Rule val phone = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<PlanrApp>()
    private val today = LocalDate.of(2026, 12, 25) // a Friday
    private val now = today.atTime(9, 41)
    private var left = 0
    private val reminding = mutableListOf<Long>()
    private val reminders = mutableListOf<Long>()

    @Before fun ready() {
        app.settle()
        app.use24Hours(true)
        forgetMessages()
    }

    @After fun leave() {
        Drafts.note = null
        forgetMessages()
    }

    // ── What there is ───────────────────────────────────────────────────

    private val yesterday = ReminderTime.toMillis(today.minusDays(1).atTime(8, 0))
    private val giftIdeas = Note(title = "Gift ideas", body = "Headphones, a plant, the blue scarf", color = 3, updatedAt = yesterday)
    private val shopping = Note(
        title = "Shopping", isChecklist = true, updatedAt = yesterday,
        checklist = Checklist.encode(listOf(ChecklistItem("Milk", done = true), ChecklistItem("Rice, 5 kg"), ChecklistItem("Batteries"))),
    )

    private fun save(n: Note): Long = runBlocking { app.db.noteDao().upsert(n) }
    private fun saved(): List<Note> = runBlocking { app.db.noteDao().getAll() }
    private fun remind(note: Long, title: String = "Shopping", hour: Int = 18): Long =
        runBlocking { app.db.reminderDao().upsert(Reminder(title = title, dueAt = ReminderTime.toMillis(today.atTime(hour, 30)), noteId = note)) }
    private fun linkedTo(): List<Long?> = runBlocking { app.db.reminderDao().getAll() }.map { it.noteId }

    @Composable private fun Form(id: Long) =
        NoteEditor(Modifier.padding(top = 28.dp), id, { reminding += it }, { reminders += it }, { left++ }, clock = { now })

    private fun form(id: Long = 0, check: () -> Unit) = phone.show(ClassicLight, content = { Form(id) }) {
        phone.waitTillShown("Checklist")
        check()
    }

    private fun press(vararg names: String) = names.forEach { phone.press(it) }

    private fun back() {
        press("Back")
        phone.waitTill { left > 0 }
        assertEquals("left once", 1, left)
    }

    /** What the message at the bottom offers to take back. */
    private fun undo(message: String) = nextMessage().let {
        assertEquals(message to "Undo", it.text to it.action)
        it.onAction!!()
    }

    // ── Looking ─────────────────────────────────────────────────────────

    @Test fun readableAndReachableInEveryLook() {
        val text = save(giftIdeas)
        val list = save(shopping.copy(archived = true))
        remind(list)
        for (id in listOf(0, text, list)) phone.forEachLook({ Form(id) }, ALL_OF_IT) {
            phone.waitTillShown("Colour" + if (id == text) ": Yellow" else "")
            if (id == list) phone.waitTillShown("Reminders")
            phone.assertAccessible()
        }
    }

    @Test fun drawnInEveryLook() {
        val text = save(giftIdeas)
        val list = save(shopping.copy(color = 1))
        remind(list)
        for ((name, id) in listOf("New" to 0L, "Text" to text, "List" to list)) phone.forEachLook({ Form(id) }) { look ->
            phone.waitTillShown(if (id == list) "Reminders" else "Checklist")
            shot("Note$name-${look.id}")
            if (id == list) {
                press("Colour: Blue")
                phone.assertAccessible()
                shot("NoteColour-${look.id}")
            }
        }
    }

    @Test fun everyActionShowsItsName() {
        val id = save(giftIdeas.copy(color = 0))
        form(id) {
            listOf("Checklist", "Colour", "Pin to top", "Remind me", "Share", "Archive", "Delete note").forEach {
                phone.onNode(hasText(it) and hasClickAction()).assertExists()
            }
        }
    }

    @Test fun whatIsInItIsReadOutWithItsName() {
        val id = save(shopping)
        remind(id)
        form(id) {
            phone.waitTillShown("Reminders")
            val expected = listOf("Back", "Note", "Title", "Milk", "Item 1", "Remove Milk", "Rice, 5 kg", "Item 2", "Add an item", "Shopping, Today at 18:30")
            assertEquals(expected, phone.spoken().filter { it in expected })
            phone.find("Milk").assertIsOn()
            phone.find("Batteries").assertIsOff()
        }
    }

    // ── Saving by itself ────────────────────────────────────────────────

    @Test fun leavingANoteSavesIt() = form {
        phone.type("Title", " Gift ideas ")
        phone.type("Write something", "A plant")
        back()
        val n = saved().single()
        assertEquals(listOf("Gift ideas", "A plant"), listOf(n.title, n.body))
        assertEquals(ReminderTime.toMillis(now), n.updatedAt)
    }

    @Test fun soDoesThePhonesOwnBack() = form {
        phone.type("Title", "Gift ideas")
        Espresso.pressBack()
        phone.waitTill { left == 1 }
        assertEquals("Gift ideas", saved().single().title)
    }

    @Test fun anEmptyNewOneIsNotKept() = form {
        phone.type("Title", "  ")
        press("Pin to top")
        back()
        assertEquals(emptyList<Note>(), saved())
    }

    @Test fun justLookingIsNoEdit() {
        val id = save(shopping)
        form(id) { back() }
        assertEquals(listOf(shopping.copy(id = id)), saved())
    }

    @Test fun neitherIsAColourOrAPin() {
        val id = save(giftIdeas)
        form(id) {
            press("Colour: Yellow", "Red", "Pin to top")
            back()
        }
        assertEquals(listOf(giftIdeas.copy(id = id, color = 4, pinned = true)), saved())
    }

    @Test fun goingToAnotherAppSavesToo() {
        Onboarding.markDone(app)
        val tap = Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN, MainActivity.OPEN_NEW_NOTE)
        ActivityScenario.launch<MainActivity>(tap).use { planr ->
            phone.waitTillShown("New note")
            phone.type("Title", "Gift ideas")
            // As far as it gets when a notification is tapped, which may open something else in PLANR.
            planr.moveToState(Lifecycle.State.STARTED)
            assertEquals("Gift ideas", saved().single().title)

            // What Android does when the phone is turned: it is one note still.
            planr.moveToState(Lifecycle.State.RESUMED)
            planr.recreate()
            phone.waitTillShown("Checklist")
            phone.onNode(hasSetTextAction() and hasText("Gift ideas")).assertExists()
            phone.type("Write something", "A plant")
            press("Back")
            phone.waitTill { saved().any { it.body == "A plant" } }
            assertEquals(1, saved().size)
        }
    }

    @Test fun oneThatWasEmptiedGoesAndCanComeBack() {
        val id = save(giftIdeas)
        remind(id)
        form(id) {
            phone.type("Title", "")
            phone.type("Write something", "")
            back()
            assertEquals(emptyList<Note>(), saved())
            undo("Deleted: Gift ideas")
            phone.waitTill { linkedTo() == listOf(id) }
            assertEquals(listOf(giftIdeas.copy(id = id)), saved())
        }
    }

    @Test fun oneThatIsGoneClosesThePage() = phone.show(ClassicLight, content = { Form(7) }) {
        phone.waitTill { left == 1 }
    }

    @Test fun whatWasToldElsewhereIsFilledInOnce() {
        Drafts.note = Note(title = "Read the lease", body = "before Monday")
        form {
            phone.onNode(hasSetTextAction() and hasText("Read the lease")).assertExists()
            assertNull(Drafts.note)
            back()
            assertEquals("Read the lease", saved().single().title)
        }
    }

    @Test fun butNotIntoANoteThatExists() {
        val id = save(giftIdeas)
        Drafts.note = Note(title = "Read the lease")
        form(id) { phone.onNode(hasSetTextAction() and hasText("Gift ideas")).assertExists() }
    }

    // ── A list ──────────────────────────────────────────────────────────

    private fun items() = saved().single().items.map { (if (it.done) "✓" else "") + it.text }

    @Test fun aListIsTickedOffFilledAndShortened() {
        val id = save(shopping)
        form(id) {
            press("Rice, 5 kg", "Remove Milk", "Add an item")
            phone.type("Item 3", "Eggs")
            back()
            assertEquals(listOf("✓Rice, 5 kg", "Batteries", "Eggs"), items())
        }
    }

    @Test fun theKeyboardGoesOnToTheNextItem() = form {
        press("Checklist")
        phone.type("Item 1", "Milk")
        phone.onNode(hasSetTextAction() and hasText("Item 1")).performImeAction()
        phone.waitForIdle()
        phone.onNode(hasSetTextAction() and hasText("Item 2")).assertIsFocused()
        phone.type("Item 2", "Eggs")
        back()
        assertEquals(listOf("Milk", "Eggs"), items())
    }

    @Test fun severalLinesBecomeSeveralItems() {
        val id = save(shopping)
        form(id) {
            phone.type("Item 2", "Rice\nEggs\n\nTea")
            back()
            assertEquals(listOf("✓Milk", "Rice", "Eggs", "Tea", "Batteries"), items())
        }
    }

    @Test fun textBecomesAListAndGoesBack() {
        val id = save(Note(title = "Shopping", body = "Milk\nEggs"))
        form(id) {
            phone.find("Checklist").assertIsOff()
            press("Checklist", "Milk")
            phone.find("Checklist").assertIsOn()
            press("Checklist")
            phone.onNode(hasSetTextAction() and hasText("☑ Milk\nEggs")).assertExists()
            press("Checklist")
            back()
            assertEquals(listOf("✓Milk", "Eggs"), items())
        }
    }

    // ── What can be done with it ────────────────────────────────────────

    @Test fun coloursHaveNames() {
        val id = save(giftIdeas.copy(color = 0))
        form(id) {
            press("Colour")
            val names = listOf("No colour", "Blue", "Green", "Yellow", "Red", "Purple", "Teal", "Grey")
            assertEquals(names, phone.spoken().filter { it in names })
            phone.find("No colour").assertIsSelected()
            press("Teal")
            phone.onNodeWithText("Colour: Teal").assertExists()
            back()
            assertEquals(6, saved().single().color)
        }
    }

    @Test fun aReminderIsMadeFromWhatIsSaved() = form {
        phone.type("Title", "Water the plants")
        press("Remind me")
        phone.waitTill { reminding.isNotEmpty() }
        assertEquals(listOf(saved().single().id), reminding)
        assertEquals("Water the plants", saved().single().title)
        assertEquals("the note is still open", 0, left)
    }

    @Test fun nothingWrittenIsNothingToRemindOfSendOrArchive() = form {
        listOf("Remind me", "Share", "Archive").forEach {
            press(it)
            assertEquals("Write something first", nextMessage().text)
        }
        assertTrue(reminding.isEmpty() && saved().isEmpty() && left == 0)
        phone.onNodeWithText("Delete note").assertDoesNotExist()
    }

    @Test fun itsRemindersAreListedAndOpen() {
        val id = save(shopping)
        val first = remind(id, "Go to the shop")
        val late = remind(id, "Ring the shop", hour = 8)
        form(id) {
            phone.waitTillShown("Overdue since today at 08:30")
            press("Ring the shop")
            phone.waitTill { reminders.size == 1 }
            press("Go to the shop")
            phone.waitTill { reminders.size == 2 }
            assertEquals(listOf(late, first), reminders)
        }
    }

    @Test fun sharingSendsWhatIsWritten() {
        fun sent(): Intent = shadowOf(app).nextStartedActivity.also { assertEquals(Intent.ACTION_CHOOSER, it.action) }.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!
        form(save(giftIdeas)) {
            press("Share")
            assertEquals("Gift ideas\n\nHeadphones, a plant, the blue scarf", sent().getStringExtra(Intent.EXTRA_TEXT))
        }
        form(save(shopping)) {
            press("Share")
            val it = sent()
            assertEquals("Shopping\n\n☑ Milk\n☐ Rice, 5 kg\n☐ Batteries", it.getStringExtra(Intent.EXTRA_TEXT))
            assertEquals("Shopping", it.getStringExtra(Intent.EXTRA_SUBJECT))
        }
    }

    @Test fun thereIsNoUseInSharingWithPlanrItself() = form(save(giftIdeas)) {
        press("Share")
        val left = shadowOf(app).nextStartedActivity.getParcelableArrayExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, android.content.ComponentName::class.java)!!
        assertEquals(listOf(ShareActivity::class.java.name), left.map { it.className })
    }

    @Test fun archivingPutsItAwayAndCanBeUndone() {
        val id = save(giftIdeas)
        form(id) {
            phone.type("Title", "Presents")
            press("Archive")
            phone.waitTill { left == 1 }
            assertEquals("Presents" to true, saved().single().let { it.title to it.archived })
            undo("Archived: Presents")
            phone.waitTill { !saved().single().archived }
        }
    }

    @Test fun anArchivedOneCanBeTakenOut() {
        val id = save(giftIdeas.copy(archived = true))
        form(id) {
            press("Unarchive")
            phone.waitTill { left == 1 }
            assertEquals(false, saved().single().archived)
            undo("Back in your notes: Gift ideas")
            phone.waitTill { saved().single().archived }
        }
    }

    @Test fun deletingCanBeUndoneWithItsReminders() {
        val id = save(giftIdeas)
        remind(id)
        form(id) {
            phone.type("Title", "Presents")
            press("Delete note")
            phone.waitTill { left == 1 && saved().isEmpty() }
            phone.waitTill { linkedTo() == listOf(null) }
            undo("Deleted: Presents")
            phone.waitTill { linkedTo() == listOf(id) }
            assertEquals("Presents", saved().single().title)
        }
    }

    @Test fun soCanOneThatWasNeverSaved() = form {
        phone.type("Title", "Gift ideas")
        press("Delete note")
        phone.waitTill { left == 1 }
        undo("Deleted: Gift ideas")
        phone.waitTill { saved().singleOrNull()?.title == "Gift ideas" }
    }
}
