package com.exosynk.planr.ui

import android.content.Intent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.requestFocus
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.notes.Note
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.routine.Action
import com.exosynk.planr.routine.Routine
import com.exosynk.planr.routine.Trigger
import com.exosynk.planr.settle
import com.exosynk.planr.time.dayLabel
import com.exosynk.planr.ui.components.Snack
import com.exosynk.planr.ui.onboarding.Onboarding
import com.exosynk.planr.ui.theme.ClassicLight
import com.exosynk.planr.ui.theme.LOOKS
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class)
class ShellTest {

    @get:Rule val phone = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<PlanrApp>()

    @Before fun ready() {
        app.settle()
        Onboarding.markDone(app)
    }

    private fun planr(asked: String? = null, check: () -> Unit) =
        phone.show(ClassicLight, content = { PlanrRoot(asked?.let(::destinationFor)) }, check = check)

    /** The one in the bar, which is drawn last, not the switch between alarms and routines. */
    private fun bar(tab: Tab) = phone.onAllNodes(hasText(tab.title) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).onLast()
    private fun title(text: String) = phone.onNode(hasText(text) and isHeading())

    private fun press(name: String) {
        phone.onNodeWithContentDescription(name).performClick()
        phone.waitForIdle()
    }

    @Test fun searchSettingsAndAddAreOnEveryTab() = planr {
        for (tab in Tab.entries) {
            bar(tab).performClick()
            phone.waitForIdle()
            bar(tab).assertIsSelected()
            title(tab.title).assertIsDisplayed()
            for (name in listOf("Search", "Settings", "Add to your day")) phone.onNodeWithContentDescription(name).assertIsDisplayed()
        }
    }

    @Test fun everyTabIsReadableAndReachableInEveryLook() {
        runBlocking {
            app.db.reminderDao().upsert(Reminder(title = "Buy a cake", dueAt = ReminderTime.toMillis(LocalDate.now().atTime(23, 59))))
            app.db.alarmDao().upsert(Alarm(label = "Wake up", hour = 7, daysMask = 0b0011111))
            app.db.noteDao().upsert(Note(title = "Gift ideas", body = "Headphones, a plant", color = 3))
        }
        val inIt = mapOf(Tab.TODAY to "Buy a cake", Tab.REMINDERS to "Buy a cake", Tab.ALARMS to "Wake up", Tab.NOTES to "Gift ideas")
        phone.forEachLook({ PlanrRoot(null) }, ALL_OF_IT) {
            for (tab in Tab.entries) {
                bar(tab).performClick()
                phone.waitTillShown(inIt.getValue(tab))
                phone.assertAccessible()
            }
        }
    }

    @Test fun leavingAPageReturnsToTheTabItCameFrom() = planr {
        bar(Tab.NOTES).performClick()
        press("Settings")
        title("Notes").assertDoesNotExist()
        Espresso.pressBack()
        phone.waitForIdle()
        title("Notes").assertIsDisplayed()
        bar(Tab.NOTES).assertIsSelected()
    }

    @Test fun eachSettingsPageOpensFromSettingsAndLeadsBackToIt() = planr {
        press("Settings")
        for (page in listOf("Notifications", "Backup & sync", "Connected apps", "About PLANR")) {
            phone.press(page)
            phone.waitTill { phone.gone("Glass") }
            title(page).assertIsDisplayed()
            phone.press("Back")
            phone.waitTill { !phone.gone("Glass") }
        }
    }

    @Test fun searchIsStillThereAfterLookingAtWhatItFound() {
        runBlocking { app.db.reminderDao().upsert(Reminder(title = "Buy a cake")) }
        planr {
            press("Search")
            phone.onNode(hasSetTextAction()).performTextInput("cake")
            phone.waitTillShown("Buy a cake")
            phone.onNodeWithText("Buy a cake").performClick()
            phone.waitTillShown("Edit reminder")
            Espresso.pressBack()
            phone.waitForIdle()
            phone.onNode(hasSetTextAction() and hasText("cake")).assertExists()
            phone.waitTillShown("Buy a cake")
        }
    }

    /** They are read again on the way back, and an empty list has no place to keep. */
    @Test fun longListsAreWhereTheyWereOnTheWayBack() {
        runBlocking {
            val today = ReminderTime.toMillis(LocalDate.now().atStartOfDay())
            for (i in 10..59) {
                app.db.reminderDao().upsert(Reminder(title = "Reminder $i", dueAt = today, allDay = true))
                app.db.alarmDao().upsert(Alarm(label = "Alarm $i", hour = 6, minute = i, daysMask = 0b1111111))
                app.db.routineDao().upsert(Routine.of("Routine $i", Trigger.Manual, listOf(Action.Dnd(true))))
                app.db.noteDao().upsert(Note(title = "Note $i", updatedAt = i.toLong()))
            }
        }
        val lost = mutableListOf<String>()
        fun comesBackTo(where: String, item: String, page: String, press: String = item) {
            // Not by touch: the row may be behind the bar.
            phone.find(press).performSemanticsAction(SemanticsActions.OnClick)
            phone.waitTillShown(page)
            Espresso.pressBack()
            phone.waitForIdle()
            val there = runCatching {
                phone.waitTillShown(item)
                phone.onAllNodesWithText(item).onFirst().assertIsDisplayed()
            }
            if (there.isFailure) lost += where
        }
        planr {
            comesBackTo("Today", "Reminder 35", "Edit reminder")
            bar(Tab.REMINDERS).performClick()
            comesBackTo("Reminders", "Reminder 35", "Edit reminder")
            bar(Tab.ALARMS).performClick()
            comesBackTo("Alarms", "Alarm 35", "Edit alarm")
            phone.press("Routines")
            comesBackTo("Routines", "Routine 35", "Edit routine", press = "Edit: Routine 35")
            bar(Tab.NOTES).performClick()
            comesBackTo("Notes", "Note 35", "Note")
            phone.press("Search")
            phone.onNode(hasSetTextAction()).performTextInput("Reminder")
            comesBackTo("Search", "Reminder 35", "Edit reminder")
        }
        assertEquals(emptyList<String>(), lost)
    }

    /** What the phone scrolls to by itself, for a keyboard or a screen reader. */
    @Test fun theBarDoesNotHideWhatIsMovedTo() {
        runBlocking {
            val today = ReminderTime.toMillis(LocalDate.now().atStartOfDay())
            for (i in 10..39) app.db.reminderDao().upsert(Reminder(title = "Reminder $i", dueAt = today, allDay = true))
        }
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        val hidden = LOOKS.filter { look ->
            var under = false
            phone.show(look, content = { PlanrRoot(null) }) {
                phone.waitTillShown("Reminder 30")
                val row = phone.onNode(hasText("Reminder 30") and hasClickAction())
                row.requestFocus()
                phone.waitForIdle()
                row.assertIsFocused()
                under = row.getUnclippedBoundsInRoot().bottom > phone.onNodeWithContentDescription("Add to your day").getUnclippedBoundsInRoot().top
            }
            under
        }
        assertEquals(emptyList<String>(), hidden.map { it.id })
    }

    @Test fun aScreenReaderSaysWhichPageOpened() = planr(MainActivity.OPEN_NEW_REMINDER) {
        phone.waitTillShown("New reminder")
        phone.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "New reminder")).assertExists()
    }

    /** A note can be open twice: under its reminder, and from there again. */
    @Test fun whatIsWrittenFurtherOnIsThereOnTheWayBack() = planr(MainActivity.OPEN_NEW_NOTE) {
        phone.waitTillShown("New note")
        phone.type("Title", "Party")
        phone.press("Remind me")
        phone.waitTillShown("New reminder")
        phone.press("Save")
        phone.waitTillShown("Reminders")
        phone.onNode(hasText("Party") and hasClickAction() and !hasSetTextAction()).performClick()
        phone.waitTillShown("Edit reminder")
        val note = hasText("Note") and hasText("Party") and hasClickAction()
        phone.waitTill { phone.onAllNodes(note).fetchSemanticsNodes().isNotEmpty() }
        phone.onNode(note).performScrollTo().performClick()
        phone.waitTillShown("Write something")
        phone.type("Write something", "Bring a cake")
        Espresso.pressBack()
        phone.waitTillShown("Edit reminder")
        Espresso.pressBack()
        phone.waitTillShown("Remind me")
        phone.waitTillShown("Bring a cake")
        Espresso.pressBack()
        phone.waitForIdle()
        assertEquals(listOf("Party" to "Bring a cake"), runBlocking { app.db.noteDao().getAll() }.map { it.title to it.body })
    }

    @Test fun whatARoutineNeedsForAPlaceHasItsOwnPage() {
        runBlocking { app.db.routineDao().upsert(Routine.of("At work", Trigger.Place("p2", "Work"), listOf(Action.Dnd(false)))) }
        planr("routines") {
            phone.press("Set up: At work")
            title("Set up places").assertIsDisplayed()
            phone.press("Back")
            phone.waitTillShown("At work")
        }
    }

    @Test fun routinesHaveTheirPlaceBesideAlarms() = planr("routines") {
        title("Alarms").assertIsDisplayed()
        phone.onNodeWithText("Routines").assertIsSelected()
        phone.waitTillShown("Bedtime") // one of the ready-made ones
        bar(Tab.ALARMS).assertIsSelected()
    }

    @Test fun addingComesUpFromBelowAndLeavesTheTabAlone() = planr {
        bar(Tab.REMINDERS).performClick()
        press("Add to your day")
        title("Add to your day").assertExists()
        phone.onNodeWithText("Alarm").performClick()
        phone.waitTillShown("New alarm")
        Espresso.pressBack()
        phone.waitForIdle()
        title("Reminders").assertIsDisplayed()
    }

    @Test fun messagesShowAndCanBeUndone() = planr {
        var undone = 0
        Snack.show("Deleted: Buy a cake", "Undo") { undone++ }
        phone.waitTillShown("Deleted: Buy a cake")
        phone.onNodeWithText("Undo").performClick()
        phone.waitForIdle()
        assertEquals(1, undone)
        phone.onNodeWithText("Deleted: Buy a cake").assertDoesNotExist()
    }

    // ── From outside ────────────────────────────────────────────────────

    @Test fun suggestionsOpenOverToday() = planr(MainActivity.OPEN_AI) {
        bar(Tab.TODAY).assertIsSelected()
        title("AI suggestions").assertIsDisplayed()
        press("Close")
        title("AI suggestions").assertDoesNotExist()
        title("Today").assertIsDisplayed()
    }

    @Test fun todayInTheBarComesBackFromAnotherDay() = planr {
        val today = LocalDate.now()
        val other = if (today.dayOfWeek == DayOfWeek.SUNDAY) today.minusDays(1) else today.plusDays(1)
        val back = hasText("Today") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
        press(dayLabel(other, today, selected = false, planned = 0, Locale.getDefault()))
        phone.onNode(back).assertIsDisplayed()
        bar(Tab.TODAY).performClick()
        phone.waitForIdle()
        phone.onNode(back).assertDoesNotExist()
    }

    @Test fun aWidgetOpensItsForm() {
        val tap = Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN, MainActivity.OPEN_NEW_REMINDER)
        ActivityScenario.launch<MainActivity>(tap).use { planr ->
            phone.waitTillShown("New reminder")
            Espresso.pressBack()
            phone.waitForIdle()
            title("Today").assertIsDisplayed()
            // Turning the phone doesn't open it again.
            planr.recreate()
            phone.waitForIdle()
            title("Today").assertIsDisplayed()
        }
    }

    @Test fun aFormThatIsLeftEmptyClosesWithoutAQuestion() = planr {
        // Millisecond by millisecond, or it would only go wrong now and then.
        for ((kind, onlyThere) in listOf("Reminder" to "Pin to top", "Alarm" to "Vibrate", "Routine" to "Add a step", "Note" to "Notes save themselves.")) {
            phone.press("Add to your day")
            Thread.sleep(5)
            phone.press(kind)
            phone.waitTillShown(onlyThere)
            phone.press(if (kind == "Note") "Back" else "Close")
            phone.waitTill { phone.gone(onlyThere) }
            title("Today").assertIsDisplayed()
        }
    }

    /** Writing a reminder, looking something up elsewhere, and coming back through a widget or a notification. */
    @Test fun whatIsHalfWrittenIsNotThrownAwayByAWidget() {
        val tap = Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN, MainActivity.OPEN_NEW_REMINDER)
        ActivityScenario.launch<MainActivity>(tap).use { planr ->
            fun comeBackTo(open: String) {
                planr.moveToState(Lifecycle.State.CREATED)
                planr.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, Intent(tap).putExtra(MainActivity.EXTRA_OPEN, open)) }
                planr.moveToState(Lifecycle.State.RESUMED)
                phone.waitForIdle()
            }
            phone.waitTillShown("New reminder")
            phone.type("Title", "Buy a cake")
            comeBackTo(MainActivity.OPEN_NOTES)
            phone.onNode(hasSetTextAction() and hasText("Buy a cake")).assertExists()
            phone.press("Close")
            phone.press("Discard")
            phone.waitTill { phone.gone("Pin to top") }
            title("Notes").assertIsDisplayed()

            // A form with nothing in it isn't in the way.
            phone.press("Add to your day")
            phone.press("Reminder")
            phone.waitTillShown("Pin to top")
            comeBackTo(MainActivity.OPEN_TODAY)
            phone.waitTill { phone.gone("Pin to top") }
            title("Today").assertIsDisplayed()
        }
    }

    @Test fun turningThePhoneKeepsWhatWasFilledIn() {
        val tap = Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN, MainActivity.OPEN_NEW_REMINDER)
        ActivityScenario.launch<MainActivity>(tap).use { planr ->
            phone.waitTillShown("New reminder")
            phone.type("Title", "Buy a cake")
            phone.press("Pin to top")
            planr.recreate()
            phone.waitTillShown("New reminder")
            phone.onNode(hasSetTextAction() and hasText("Buy a cake")).assertExists()
            phone.find("Pin to top").assertIsOn()
            // It is still known what was changed.
            phone.press("Close")
            phone.onNodeWithText("Discard your changes?").assertIsDisplayed()
        }
    }

    /** The form of a routine has pages of its own, and what is typed on one isn't in the form yet. */
    @Test fun turningThePhoneKeepsAPageOfAFormToo() {
        val tap = Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN, MainActivity.OPEN_NEW_ROUTINE)
        ActivityScenario.launch<MainActivity>(tap).use { planr ->
            phone.waitTillShown("New routine")
            phone.type("Name", "At work")
            phone.press("Add a step")
            phone.press("Join a Wi-Fi network")
            phone.type("Network name", "Office Guest")
            planr.recreate()
            phone.waitTillShown("Join a Wi-Fi network")
            phone.onNode(hasSetTextAction() and hasText("Office Guest")).assertExists()
            phone.press("Back")
            phone.press("Bluetooth on or off")
            planr.recreate()
            phone.waitTillShown("How it switches")
            phone.press("Done")
            phone.waitTill { "Bluetooth on, One tap from you" in phone.spoken() }
            phone.onNode(hasSetTextAction() and hasText("At work")).assertExists()
        }
    }
}
