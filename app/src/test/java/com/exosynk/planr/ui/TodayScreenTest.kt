package com.exosynk.planr.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.FakeCalendar
import com.exosynk.planr.FakeConectr
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.data.AutoBackup
import com.exosynk.planr.data.SettingsStore
import com.exosynk.planr.forgetMessages
import com.exosynk.planr.nextMessage
import com.exosynk.planr.notes.Note
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderCategory
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.reminder.Repeat
import com.exosynk.planr.settle
import com.exosynk.planr.today.NewerData
import com.exosynk.planr.today.TodayScreen
import com.exosynk.planr.ui.components.TabTop
import com.exosynk.planr.ui.theme.ClassicLight
import com.exosynk.planr.ui.theme.Hue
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
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class)
class TodayScreenTest {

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
        FakeConectr.remove(app)
        forgetMessages()
    }

    // ── What is planned ─────────────────────────────────────────────────

    private fun save(vararg reminders: Reminder) = runBlocking { reminders.forEach { app.db.reminderDao().upsert(it) } }
    private fun saved(title: String) = runBlocking { app.db.reminderDao().getAll().single { it.title == title } }
    private fun due(title: String, at: LocalDateTime, list: Long? = null, repeat: Repeat = Repeat.NONE, allDay: Boolean = false) =
        Reminder(title = title, dueAt = ReminderTime.toMillis(at), categoryId = list, repeat = repeat.name, allDay = allDay)

    /** The day of the preview, and what else a day can hold. */
    private fun fullDay() = runBlocking {
        val home = app.db.reminderCategoryDao().upsert(ReminderCategory(name = "Home", color = Hue.BLUE.stored))
        val work = app.db.reminderCategoryDao().upsert(ReminderCategory(name = "Work", color = Hue.ORANGE.stored))
        save(
            due("Pay electricity bill", today.minusDays(1).atTime(18, 0), home),
            due("Water plants", today.minusDays(2).atTime(8, 0), home, Repeat.WEEKLY),
            due("Credit card due", today.atStartOfDay(), allDay = true).copy(notes = "₹4,200 · due 25 Dec\nFrom XPENC", externalKey = "xpenc:card:1"),
            due("Send invoice", today.atTime(13, 0), work),
            due("Call Mum", today.atTime(18, 0), home, Repeat.WEEKLY).copy(contactName = "Mum", contactNumber = "123"),
            due("Post the parcel", today.atTime(8, 0)).copy(completed = true, completedAt = 1),
        )
        app.db.alarmDao().upsert(Alarm(label = "Wake up", hour = 7, daysMask = 0b0011111))
        app.db.noteDao().upsert(Note(title = "Christmas dinner", body = "Potatoes, beans", color = 1, updatedAt = ReminderTime.toMillis(today.atTime(9, 0))))
        FakeCalendar.install(
            app,
            FakeCalendar.Event(1, "Dentist", today.atTime(10, 30), today.atTime(11, 15), where = "Main Street 5"),
            FakeCalendar.Event(2, "Night shift", today.minusDays(1).atTime(22, 0), today.atTime(2, 0)),
            FakeCalendar.Event(3, "Concert", today.atTime(21, 0), today.plusDays(1).atTime(1, 0)),
            FakeCalendar.Event(4, "Christmas", today.atStartOfDay(), today.plusDays(1).atStartOfDay(), allDay = true),
        )
        app.settings.edit { it.copy(deviceCalendar = true) }
        FakeConectr.install(
            app,
            FakeConectr.suggestion("a", "add_note", JSONObject().put("title", "Ideas")),
            FakeConectr.suggestion("b", "add_note", JSONObject().put("title", "More ideas")),
        )
    }

    private var adding = 0
    private var reviewing = 0

    @Composable private fun Screen(start: LocalDate? = null) {
        var day by remember { mutableStateOf(start) }
        TodayScreen(
            PaddingValues(top = 28.dp, bottom = 88.dp), { TabTop("Today", {}, {}) }, day, { day = it },
            open = { opened += it }, onAdd = { adding++ }, onSuggestions = { reviewing++ }, clock = { now },
        )
    }

    private fun screen(day: LocalDate? = null, check: () -> Unit) = phone.show(ClassicLight, content = { Screen(day) }, check = check)

    private fun press(text: String) {
        phone.onNode((hasText(text) or hasContentDescription(text)) and !isHeading()).performScrollTo().performClick()
        phone.waitForIdle()
    }

    private fun gone(text: String) = phone.onAllNodes(hasText(text)).fetchSemanticsNodes().isEmpty()

    /** Everything a screen reader finds from top to bottom. */
    private fun spoken(): List<String> {
        fun SemanticsNode.all(): List<SemanticsNode> = listOf(this) + children.flatMap { it.all() }
        return phone.onAllNodes(isRoot()).onFirst().fetchSemanticsNode().all().sortedBy { it.positionInRoot.y }.map { it.spokenName() }.filter { it.isNotEmpty() }
    }

    // ── Tests ───────────────────────────────────────────────────────────

    @Test fun readableAndReachableInEveryLook() {
        fullDay()
        phone.forEachLook({ Screen() }) { look ->
            phone.waitTillShown("Dentist")
            phone.assertAccessible()
            shot("Today-${look.id}")
        }
    }

    @Test fun twelveHourTimesAreNeverCutOff() {
        fullDay()
        app.use24Hours(false)
        phone.forEachLook({ Screen() }) { look ->
            phone.waitTillShown("Dentist")
            phone.onAllNodes(hasText("10:30 AM", substring = true)).onFirst().assertExists()
            phone.assertAccessible()
            shot("Today12-${look.id}")
        }
    }

    @Test fun theMonthIsReadableInEveryLook() {
        fullDay()
        phone.forEachLook({ Screen() }) { look ->
            phone.waitTillShown("Dentist")
            press("Month")
            phone.assertAccessible()
            shot("Month-${look.id}")
        }
    }

    @Test fun oneSentenceForEachThingInTheOrderOfTheDay() {
        fullDay()
        screen {
            phone.waitTillShown("Dentist")
            val said = spoken()
            val expected = listOf(
                "Friday, 25 December",
                "2 AI suggestions",
                "Overdue",
                "Water plants, Wednesday 23 December, weekly, Home",
                "Pay electricity bill, Yesterday, Home",
                "Your day",
                "All day, Christmas, Event",
                "All day, Credit card due, XPENC, ₹4,200",
                "Night shift, Event, until 02:00",
                "07:00, Wake up, Alarm, Mon to Fri",
                "08:00, Post the parcel, Done",
                "It is 09:41 now",
                "10:30, Dentist, Event, until 11:15, Main Street 5",
                "13:00, Send invoice, Work",
                "18:00, Call Mum, Weekly, Home",
                "21:00, Concert, Event, until tomorrow at 01:00",
                "Notes edited today",
                "Christmas dinner, Potatoes, beans",
            )
            assertEquals(expected, said.filter { it in expected })
            // Only what is a one-time reminder of PLANR's own.
            assertEquals(listOf("Do today: Pay electricity bill"), said.filter { it.startsWith("Do today") })
        }
    }

    @Test fun everythingOpens() {
        fullDay()
        screen {
            phone.waitTillShown("Dentist")
            listOf("Send invoice", "Wake up", "Christmas dinner").forEach { phone.onNodeWithText(it).performScrollTo().performClick() }
            press("Review AI suggestions")
            assertEquals(listOf("reminder", "alarm", "note"), opened.map { it.substringBefore(':') })
            assertEquals(1, reviewing)
        }
    }

    @Test fun tickingAndUndoing() {
        save(due("Send invoice", today.atTime(13, 0)))
        screen {
            phone.waitTillShown("Send invoice")
            press("Mark Send invoice as done")
            phone.waitTillShown("Done")
            val message = nextMessage()
            assertEquals("Done: Send invoice" to "Undo", message.text to message.action)
            message.onAction!!()
            phone.waitTill { gone("Done") }
            // It can be ticked and unticked by hand too.
            press("Mark Send invoice as done")
            phone.waitTillShown("Done")
            press("Mark Send invoice as not done")
            phone.waitTill { gone("Done") }
            assertEquals(false, saved("Send invoice").completed)
        }
    }

    @Test fun aRepeatCanOnlyBeTickedWhereItIsNext() {
        save(due("Gym", today.atTime(18, 0), repeat = Repeat.DAILY))
        screen(today.plusDays(1)) {
            phone.waitTillShown("Gym")
            phone.onNodeWithContentDescription("Mark Gym as done").assertIsNotEnabled()
        }
    }

    @Test fun doTodayMovesItAndCanBeUndone() {
        val late = due("Pay electricity bill", today.minusDays(1).atTime(18, 0))
        save(late)
        screen {
            phone.waitTillShown("Overdue")
            press("Do today: Pay electricity bill")
            phone.waitTill { gone("Overdue") }
            phone.onNode(hasText("18:00") and hasText("Pay electricity bill")).assertExists()
            val message = nextMessage()
            assertEquals("Moved to today at 18:00: Pay electricity bill" to "Undo", message.text to message.action)
            message.onAction!!()
            phone.waitTillShown("Overdue")
            assertEquals(late.dueAt, saved("Pay electricity bill").dueAt)
        }
    }

    @Test fun aLongOverdueListLeavesRoomForTheDay() {
        save(*(1L..9).map { due("Late $it", today.minusDays(it).atTime(8, 0)) }.toTypedArray())
        screen {
            phone.waitTillShown("Late 9")
            assertTrue(gone("Late 1"))
            press("Show 5 more")
            phone.onNodeWithText("Late 1").assertExists()
        }
    }

    @Test fun anotherDayAndBack() {
        fullDay()
        save(due("Buy a cake", today.plusDays(1).atTime(10, 0)))
        screen {
            phone.waitTillShown("Dentist")
            press("Saturday 26 December, 2 planned")
            phone.waitTillShown("Buy a cake")
            phone.onNodeWithContentDescription("Saturday 26 December, selected, 2 planned").assertExists()
            phone.onNodeWithText("Saturday, 26 December").assertIsDisplayed()
            assertTrue("only today has these", gone("Overdue") && gone("Notes edited today"))
            phone.onNodeWithContentDescription("It is 09:41 now").assertDoesNotExist()
            phone.onNode(hasText("Concert") and hasText("Event, until 01:00")).assertExists()
            press("Today")
            phone.waitTillShown("Overdue")
            assertTrue("nothing to come back from", phone.onAllNodes(hasText("Today") and !isHeading()).fetchSemanticsNodes().isEmpty())
        }
    }

    @Test fun anEmptyDayOffersToAddSomething() = screen(today.plusDays(2)) {
        phone.waitTillShown("Nothing planned for this day")
        press("Add something")
        assertEquals(1, adding)
    }

    @Test fun nothingCanBeAddedToADayThatIsOver() = screen(today.minusDays(1)) {
        phone.waitTillShown("Nothing planned for this day")
        phone.onNodeWithText("Add something").assertDoesNotExist()
    }

    @Test fun theWholeMonth() = screen {
        press("Month")
        phone.onNodeWithText("December 2026").assertIsDisplayed()
        phone.onNodeWithContentDescription("Thursday 31 December, nothing planned").assertExists()
        press("Next month")
        phone.onNodeWithText("January 2027").assertIsDisplayed()
        phone.onNodeWithText("Friday, 25 December").assertIsDisplayed()
        press("Friday 1 January 2027, nothing planned")
        phone.onNodeWithText("Friday, 1 January 2027").assertIsDisplayed()
        press("Week")
        phone.onNodeWithText("January 2027").assertDoesNotExist()
        phone.onNodeWithContentDescription("Monday 28 December, nothing planned").assertExists()
        press("Month")
        press("Previous month")
        press("Today")
        phone.onNodeWithText("December 2026").assertIsDisplayed()
        phone.onNodeWithText("Friday, 25 December").assertIsDisplayed()
    }

    @Test fun theWeekTurnsBySwipingAndForAScreenReader() = screen {
        phone.onNodeWithContentDescription("Wednesday 23 December, nothing planned").performTouchInput { swipeLeft(startX = 400f, endX = 0f) }
        phone.waitForIdle()
        phone.onNodeWithText("Friday, 1 January 2027").assertIsDisplayed()
        phone.onNodeWithContentDescription("Wednesday 30 December, nothing planned").performTouchInput { swipeRight(startX = 0f, endX = 400f) }
        phone.waitForIdle()
        phone.onNodeWithText("Friday, 25 December").assertIsDisplayed()
        val actions = phone.onNodeWithContentDescription("Wednesday 23 December, nothing planned").fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions)!!
        assertEquals(listOf("Previous week", "Next week"), actions.map { it.label })
        phone.runOnIdle { actions.first().action() }
        phone.onNodeWithText("Friday, 18 December").assertIsDisplayed()
    }

    // ── The phone's calendar ────────────────────────────────────────────

    @Test fun theCalendarIsOfferedUntilThereIsAnAnswer() {
        screen {
            phone.waitTillShown("Show your phone's calendar here too?")
            press("Not now")
            phone.waitTill { gone("Show your phone's calendar here too?") }
            assertTrue(nextMessage().text.contains("Settings"))
        }
        assertEquals(true to false, SettingsStore(app).current.let { it.calendarAsked to it.deviceCalendar })
        screen {
            phone.waitTillShown("Nothing planned for today")
            assertTrue(gone("Show your phone's calendar here too?"))
        }
    }

    @Test fun showingTheCalendarBringsItsEvents() {
        FakeCalendar.install(app, FakeCalendar.Event(1, "Dentist", today.atTime(10, 30), today.atTime(11, 15)))
        screen {
            phone.waitTillShown("Show your phone's calendar here too?")
            press("Show")
            phone.waitTillShown("Dentist")
            assertTrue(gone("Show your phone's calendar here too?"))
        }
    }

    @Test fun eventsStayWhileLookingAtOtherMonths() {
        FakeCalendar.install(app, FakeCalendar.Event(1, "Dentist", today.atTime(10, 30), today.atTime(11, 15)))
        app.settings.edit { it.copy(deviceCalendar = true) }
        screen {
            phone.waitTillShown("Dentist")
            press("Month")
            repeat(3) { press("Next month") }
            Thread.sleep(100)
            phone.waitForIdle()
            phone.onNodeWithText("Dentist").assertExists()
        }
    }

    // ── Newer data from another phone ───────────────────────────────────

    @Test fun newerDataIsAskedAbout() {
        val answers = mutableListOf<String>()
        val from = AutoBackup.Remote(ReminderTime.toMillis(today.atTime(8, 10)), "Pixel 8", "{}", localChangesPending = true)
        val card = @Composable {
            Column(Modifier.verticalScroll(rememberScrollState())) { NewerData(from, now, onUse = { answers += "use" }, onKeep = { answers += "keep" }) }
        }
        phone.forEachLook(card) { phone.assertAccessible() }
        phone.show(ClassicLight, content = card) {
            phone.onNodeWithText("Newer data from Pixel 8").assertIsDisplayed()
            phone.onNodeWithText("Saved today at 08:10. This phone also has changes that aren't in it; using it here replaces them.").assertIsDisplayed()
            press("Use it here")
            press("Keep this phone's")
            assertEquals(listOf("use", "keep"), answers)
        }
    }
}
