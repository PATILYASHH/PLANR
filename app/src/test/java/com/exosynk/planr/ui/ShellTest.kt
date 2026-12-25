package com.exosynk.planr.ui

import android.content.Intent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.settle
import com.exosynk.planr.time.dayLabel
import com.exosynk.planr.ui.components.Snack
import com.exosynk.planr.ui.onboarding.Onboarding
import com.exosynk.planr.ui.theme.ClassicLight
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

    @Test fun leavingAPageReturnsToTheTabItCameFrom() = planr {
        bar(Tab.NOTES).performClick()
        press("Settings")
        title("Notes").assertDoesNotExist()
        Espresso.pressBack()
        phone.waitForIdle()
        title("Notes").assertIsDisplayed()
        bar(Tab.NOTES).assertIsSelected()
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
            phone.onNodeWithText("Buy a cake").assertExists()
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
        phone.waitTillShown("Add alarm")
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
}
