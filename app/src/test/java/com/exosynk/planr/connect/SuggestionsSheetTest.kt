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
import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.forgetMessages
import com.exosynk.planr.nextMessage
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderCategory
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.routine.Action
import com.exosynk.planr.routine.Routine
import com.exosynk.planr.routine.Trigger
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
        PlaceNews.forget(app)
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
        FakeConectr.install(
            app, cake(home), questions, FakeConectr.suggestion("x", "delete_all", JSONObject(), "Delete every reminder"),
            FakeConectr.suggestion("work", "add_routine", JSONObject("""{"name":"Work","conditions":[{"type":"wifi","network":"Office"}],"steps":[{"type":"do_not_disturb","on":true}]}""")),
        )
        phone.forEachLook({ SuggestionsSheet { } }) {
            phone.waitTillShown("Tomorrow at 10:00, in Home")
            phone.onNodeWithText("Nothing changes until you accept it.").assertIsDisplayed()
            phone.assertAccessible()
        }
    }

    @Test fun drawnInEveryLook() {
        val (alarm, car) = runBlocking {
            app.db.alarmDao().upsert(Alarm(label = "Wake up", hour = 7, daysMask = 0b0011111)) to
                app.db.routineDao().upsert(Routine.of("In the car", Trigger.Bluetooth("00:11:22:33:44:55", "Swift"), listOf(Action.MediaVolume(80)), true, enabled = false))
        }
        FakeConectr.install(app)
        app.hasExoMaps()
        FakeConectr.places = news()
        PlaceNews.refresh(app)
        FakeConectr.brings(
            FakeConectr.suggestion(
                "leave", "add_routine",
                JSONObject("""{"name":"Leaving home","conditions":[{"type":"place","place":"Home","there":false},{"type":"days","days":[1,2,3,4,5]}],"steps":[{"type":"wifi","on":false},{"type":"sound","mode":"on"},{"type":"todays_plan"}]}"""),
            ),
            FakeConectr.suggestion("wake", "update_alarm", JSONObject().put("id", alarm).put("time", "06:30")),
            FakeConectr.suggestion("car", "set_routine_enabled", JSONObject().put("id", car).put("on", true)),
        )
        phone.forEachLook({ SuggestionsSheet { } }) { look ->
            phone.waitTillShown("It is off at the moment")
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

    /** The one that waits below is about an alarm, which changes meanwhile. */
    @Test fun saysItAnewWhenPlanrChanges() {
        val id = runBlocking { app.db.alarmDao().upsert(Alarm(label = "Wake up", hour = 7, daysMask = 0b0011111)) }
        FakeConectr.install(app, FakeConectr.suggestion("wake", "update_alarm", JSONObject().put("id", id).put("time", "06:30")))
        sheet {
            phone.waitTillShown("07:00 becomes 06:30, Mon to Fri")
            runBlocking { app.db.alarmDao().upsert(app.db.alarmDao().get(id)!!.copy(hour = 8)) }
            phone.waitTillShown("08:00 becomes 06:30, Mon to Fri")
            runBlocking { app.db.alarmDao().delete(id) }
            phone.waitTillShown("That alarm isn't in PLANR any more")
            phone.onNodeWithContentDescription("Accept", substring = true).assertDoesNotExist()
        }
    }

    /** Why it couldn't be done goes back to the AI app, which can suggest something better. */
    @Test fun rejectingWhatCantBeDoneSaysWhy() {
        FakeConectr.install(app, FakeConectr.suggestion("x", "complete_reminder", JSONObject().put("id", 99), "Mark \"Post\" as done"))
        sheet {
            phone.waitTillShown("That reminder isn't in PLANR any more")
            press("Reject: Mark \"Post\" as done")
            phone.waitTill { FakeConectr.answers == listOf("x" to "rejected") }
            assertEquals("That reminder isn't in PLANR any more", FakeConectr.results.getValue("x").getString("error"))
        }
    }

    @Test fun nothingWaiting() {
        FakeConectr.install(app)
        sheet { phone.waitTillShown("No suggestions right now") }
    }
}
