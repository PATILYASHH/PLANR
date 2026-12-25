package com.exosynk.planr.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.forgetMessages
import com.exosynk.planr.notes.Checklist
import com.exosynk.planr.notes.ChecklistItem
import com.exosynk.planr.notes.Note
import com.exosynk.planr.notes.NotesScreen
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.settle
import com.exosynk.planr.smart.Drafts
import com.exosynk.planr.ui.components.TabTop
import com.exosynk.planr.ui.theme.ClassicLight
import com.exosynk.planr.use24Hours
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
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
class NotesScreenTest {

    @get:Rule val phone = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<PlanrApp>()
    private val today = LocalDate.of(2026, 12, 25) // a Friday
    private val now = today.atTime(9, 41)
    private val opened = mutableListOf<String>()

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

    private fun save(vararg notes: Note) = runBlocking { notes.map { app.db.noteDao().upsert(it) } }
    private fun daysAgo(days: Long) = ReminderTime.toMillis(today.minusDays(days).atTime(8, 0))
    private fun text(title: String, body: String, daysAgo: Long) = Note(title = title, body = body, updatedAt = daysAgo(daysAgo))
    private fun list(title: String, vararg items: String, daysAgo: Long = 0) = Note(
        title = title, isChecklist = true, updatedAt = daysAgo(daysAgo),
        // Whatever has a tick in front of it is done.
        checklist = Checklist.encode(items.map { ChecklistItem(it.removePrefix("✓"), it.startsWith("✓")) }),
    )

    private val packing = list("Packing", "✓Charger", "Passport", "Jacket", daysAgo = 2).copy(color = 2)
    private val giftIdeas = text("Gift ideas", "Headphones, a plant, the blue scarf", daysAgo = 3).copy(color = 3)

    /** The preview's. */
    private fun everything() {
        val (shopping) = save(
            list("Shopping", "✓Milk", "Rice, 5 kg", "Batteries").copy(color = 1, pinned = true),
            packing, giftIdeas, text("Meeting", "Ask about the new dates", daysAgo = 4), text("Wi-Fi", "Router is behind the TV", daysAgo = 13),
        )
        runBlocking { app.db.reminderDao().upsert(Reminder(title = "Shopping", dueAt = ReminderTime.toMillis(today.atTime(18, 30)), noteId = shopping)) }
    }

    @Composable private fun Screen() =
        NotesScreen(PaddingValues(top = 28.dp, bottom = 88.dp), { TabTop("Notes", {}, {}) }, { opened += it }, clock = { now })

    private fun screen(text: Float = 1f, check: () -> Unit) = phone.show(ClassicLight, text, height = ALL_OF_IT, content = { Screen() }, check = check)

    /** Where the card with [title] starts. */
    private fun at(title: String): Offset = phone.onNode(hasText(title) and hasClickAction()).fetchSemanticsNode().positionInRoot

    // ── Looking ─────────────────────────────────────────────────────────

    @Test fun readableAndReachableInEveryLook() {
        everything()
        save(
            text("", "Something without a title of its own", daysAgo = 400),
            text("A long one", "The quick brown fox jumps over the lazy dog. ".repeat(40), daysAgo = 20).copy(color = 7),
            list("Party", *Array(9) { "Guest ${it + 1}" }).copy(color = 5),
            list("Only a title").copy(pinned = true, color = 6),
        )
        phone.forEachLook({ Screen() }, ALL_OF_IT) {
            phone.waitTillShown("Packing")
            phone.assertAccessible()
        }
    }

    @Test fun drawnInEveryLook() {
        everything()
        phone.forEachLook({ Screen() }) { look ->
            phone.waitTillShown("Shopping")
            phone.assertAccessible()
            shot("Notes-${look.id}")
        }
    }

    @Test fun eachNoteIsOneSentence() {
        everything()
        screen {
            phone.waitTillShown("Shopping")
            val expected = listOf(
                "Pinned", "Shopping, Milk, done, Rice, 5 kg, Batteries, 1 of 3 done, reminder at 18:30",
                "Other notes", "Packing, Charger, done, Passport, Jacket, 1 of 3 done", "Gift ideas, Headphones, a plant, the blue scarf, Tuesday",
                "Wi-Fi, Router is behind the TV, 12 December", "Meeting, Ask about the new dates, Monday",
            )
            assertEquals(expected, phone.spoken().filter { it in expected })
        }
    }

    @Test fun twoNotesFitBesideEachOther() {
        everything()
        screen {
            phone.waitTillShown("Packing")
            assertEquals(at("Packing").y, at("Gift ideas").y)
            assertTrue(at("Packing").x < at("Gift ideas").x)
            assertEquals("pinned ones get the whole width", at("Packing").x, at("Shopping").x)
        }
    }

    @Test fun veryLargeTextGetsTheWholeWidth() {
        everything()
        screen(text = 2f) {
            phone.waitTillShown("Packing")
            assertEquals(at("Packing").x, at("Gift ideas").x)
            assertTrue(at("Packing").y < at("Gift ideas").y)
        }
    }

    @Test fun withoutPinnedOnesThereIsNothingToTellApart() {
        save(packing, giftIdeas)
        screen {
            phone.waitTillShown("Packing")
            assertTrue(phone.gone("Pinned") && phone.spoken().none { it == "Pinned" || it == "Other notes" })
        }
    }

    @Test fun longOnesAreShortenedAtAWord() {
        save(text("A long one", "word ".repeat(200), daysAgo = 1), list("Party", *Array(9) { "Guest ${it + 1}" }))
        screen {
            phone.waitTillShown("Party")
            assertTrue(phone.spoken().single { it.startsWith("A long one") }.endsWith("word word…, Yesterday"))
            assertTrue(phone.spoken().single { it.startsWith("Party") }.endsWith("Guest 5, and 4 more, 0 of 9 done"))
        }
    }

    // ── Which ones ──────────────────────────────────────────────────────

    private fun shown() = phone.spoken().mapNotNull { said -> listOf("Packing", "Gift ideas", "Old plans").firstOrNull { said.startsWith(it) } }.toSet()

    @Test fun theChipsPickWhichOnes() {
        save(packing, giftIdeas, list("Old plans", "✓Paint the fence").copy(archived = true))
        screen {
            phone.waitTillShown("Packing")
            phone.find("All").assertIsSelected()
            assertEquals(setOf("Packing", "Gift ideas"), shown())
            phone.press("Checklists")
            assertEquals(setOf("Packing"), shown())
            phone.press("Archived")
            assertEquals(setOf("Old plans"), shown())
            phone.press("All")
            assertEquals(setOf("Packing", "Gift ideas"), shown())
        }
    }

    @Test fun aNoteOpens() {
        val (_, gifts) = save(packing, giftIdeas)
        screen {
            phone.press("Gift ideas")
            assertEquals(listOf("note:$gifts"), opened)
        }
    }

    // ── Nothing there ───────────────────────────────────────────────────

    @Test fun anEmptyTabSaysHowToBegin() = screen {
        phone.waitTillShown("No notes yet")
        phone.press("Add a note")
        assertEquals(listOf("note:0"), opened)
        assertEquals(null, Drafts.note)
    }

    @Test fun soDoChecklists() {
        save(giftIdeas)
        screen {
            phone.press("Checklists")
            phone.onNodeWithText("No checklists yet").assertExists()
            phone.press("Add a checklist")
            assertEquals(listOf("note:0"), opened)
            assertTrue(Drafts.note!!.isChecklist)
        }
    }

    @Test fun andTheArchive() {
        save(giftIdeas)
        screen {
            phone.press("Archived")
            phone.onNodeWithText("Nothing archived").assertExists()
        }
    }
}
