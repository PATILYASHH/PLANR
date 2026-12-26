package com.exosynk.planr.connect

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.FakeConectr
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.forgetMessages
import com.exosynk.planr.nextMessage
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderCategory
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.settle
import com.exosynk.planr.ui.assertAccessible
import com.exosynk.planr.ui.forEachLook
import com.exosynk.planr.ui.shot
import com.exosynk.planr.ui.show
import com.exosynk.planr.ui.theme.ClassicLight
import com.exosynk.planr.ui.theme.Hue
import com.exosynk.planr.ui.waitTill
import com.exosynk.planr.ui.waitTillShown
import com.exosynk.planr.use24Hours
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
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
class SuggestionsSheetTest {

    @get:Rule val phone = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<PlanrApp>()
    private val tomorrow = LocalDate.now().plusDays(1)
    private var gone = 0

    @Before fun ready() {
        app.settle()
        app.use24Hours(true)
        forgetMessages()
    }

    @After fun leave() {
        FakeConectr.remove(app)
        forgetMessages()
    }

    private fun cake(list: Long? = null) = FakeConectr.suggestion(
        "cake", "add_reminder",
        JSONObject().put("title", "Buy a cake").put("dueAt", ReminderTime.toMillis(tomorrow.atTime(10, 0))).put("listId", list ?: JSONObject.NULL),
    )

    private val questions = FakeConectr.suggestion(
        "questions", "add_note", JSONObject().put("title", "Questions for the dentist").put("body", "Ask about the tooth on the left, and the next visit"),
    )

    private fun sheet(check: () -> Unit) = phone.show(ClassicLight, content = { SuggestionsSheet { gone++ } }, check = check)

    private fun press(name: String) {
        phone.onNode(hasText(name) or hasContentDescription(name)).performScrollTo().performClick()
        phone.waitForIdle()
    }

    private fun reminders() = runBlocking { app.db.reminderDao().getAll() }

    @Test fun readableAndReachableInEveryLook() {
        val home = runBlocking { app.db.reminderCategoryDao().upsert(ReminderCategory(name = "Home", color = Hue.BLUE.stored)) }
        FakeConectr.install(app, cake(home), questions, FakeConectr.suggestion("x", "delete_all", JSONObject(), "Delete every reminder"))
        phone.forEachLook({ SuggestionsSheet { } }) { look ->
            phone.waitTillShown("Tomorrow at 10:00, in Home")
            phone.onNodeWithText("Nothing is added until you accept it.").assertIsDisplayed()
            phone.assertAccessible()
            shot("Suggestions-${look.id}")
        }
    }

    @Test fun acceptAddsItAndTellsConectr() {
        FakeConectr.install(app, cake(), questions)
        sheet {
            phone.waitTillShown("Buy a cake")
            press("Accept: Buy a cake")
            phone.waitTillShown("Added: Buy a cake")
            assertEquals("Buy a cake" to ReminderTime.toMillis(tomorrow.atTime(10, 0)), reminders().single().let { it.title to it.dueAt })
            phone.waitTill { FakeConectr.answers == listOf("cake" to "applied") }
            phone.onNodeWithText("Questions for the dentist").assertExists()
            assertEquals("there is another one to answer", 0, gone)
        }
    }

    @Test fun rejectAddsNothingAndTheLastAnswerClosesTheSheet() {
        FakeConectr.install(app, cake())
        sheet {
            phone.waitTillShown("Buy a cake")
            press("Reject: Buy a cake")
            phone.waitTill { gone == 1 }
            assertEquals("Rejected: Buy a cake", nextMessage().text)
            assertTrue(reminders().isEmpty())
            phone.waitTill { FakeConectr.answers == listOf("cake" to "rejected") }
        }
    }

    @Test fun tappingTwiceAddsItOnce() {
        FakeConectr.install(app, cake(), questions)
        sheet {
            phone.waitTillShown("Buy a cake")
            val accept = phone.onNodeWithContentDescription("Accept: Buy a cake").fetchSemanticsNode()
            phone.runOnUiThread { repeat(2) { accept.config[SemanticsActions.OnClick].action!!() } }
            phone.waitTillShown("Added: Buy a cake")
            phone.waitForIdle()
            assertEquals(1, reminders().size)
        }
    }

    @Test fun whatCantBeDoneCanOnlyBeRejected() {
        FakeConectr.install(app, FakeConectr.suggestion("x", "complete_reminder", JSONObject().put("id", 99), "Mark \"Post\" as done"))
        sheet {
            phone.waitTillShown("That reminder isn't in PLANR any more")
            phone.onNodeWithContentDescription("Accept", substring = true).assertDoesNotExist()
            press("Reject: Mark \"Post\" as done")
            phone.waitTill { gone == 1 }
        }
    }

    @Test fun whatWentWrongIsSaid() {
        val id = runBlocking { app.db.reminderDao().upsert(Reminder(title = "Post")) }
        FakeConectr.install(app, FakeConectr.suggestion("x", "complete_reminder", JSONObject().put("id", id), "Mark \"Post\" as done"), questions)
        sheet {
            phone.waitTillShown("Post")
            // Gone since, before the sheet could notice.
            val accept = phone.onNodeWithContentDescription("Accept: Post").fetchSemanticsNode()
            runBlocking { app.db.reminderDao().delete(id) }
            phone.runOnUiThread { accept.config[SemanticsActions.OnClick].action!!() }
            phone.waitTillShown("Couldn't do that: That reminder isn't in PLANR any more")
        }
    }

    @Test fun nothingWaiting() {
        FakeConectr.install(app)
        sheet { phone.waitTillShown("No suggestions right now") }
    }
}
