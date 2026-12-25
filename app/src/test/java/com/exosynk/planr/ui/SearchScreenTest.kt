package com.exosynk.planr.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.notes.Checklist
import com.exosynk.planr.notes.ChecklistItem
import com.exosynk.planr.notes.Note
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderCategory
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.routine.Action
import com.exosynk.planr.routine.Routine
import com.exosynk.planr.routine.Trigger
import com.exosynk.planr.settle
import com.exosynk.planr.ui.search.SearchScreen
import com.exosynk.planr.ui.theme.ClassicLight
import com.exosynk.planr.ui.theme.Hue
import com.exosynk.planr.use24Hours
import kotlinx.coroutines.runBlocking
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
class SearchScreenTest {

    @get:Rule val phone = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<PlanrApp>()
    private val today = LocalDate.of(2026, 12, 25) // a Friday
    private val now = today.atTime(9, 41)
    private val opened = mutableListOf<String>()

    @Before fun ready() {
        app.settle()
        app.use24Hours(true)
    }

    private val shown = @Composable { SearchScreen(Modifier.padding(top = 28.dp), { opened += it }, { opened += "back" }, clock = { now }) }
    private fun screen(check: () -> Unit) = phone.show(ClassicLight, height = ALL_OF_IT, content = shown, check = check)

    private fun search(text: String) = phone.type("What are you looking for?", text)
    private fun ms(at: LocalDateTime) = ReminderTime.toMillis(at)

    private fun everything(): Unit = runBlocking {
        val home = app.db.reminderCategoryDao().upsert(ReminderCategory(name = "Home", color = Hue.BLUE.stored))
        app.db.reminderDao().upsert(Reminder(id = 11, title = "Pack for the trip", dueAt = ms(today.atTime(18, 0)), categoryId = home))
        app.db.reminderDao().upsert(Reminder(id = 12, title = "Book the hotel", notes = "For the trip to Goa", dueAt = ms(today.minusDays(3).atTime(9, 0)), completed = true, completedAt = ms(today.minusDays(3).atTime(8, 0))))
        app.db.reminderDao().upsert(Reminder(id = 13, title = "Call the bank"))
        app.db.noteDao().upsert(Note(id = 21, title = "Packing", isChecklist = true, checklist = Checklist.encode(listOf(ChecklistItem("Charger", true), ChecklistItem("Trip insurance")))))
        app.db.noteDao().upsert(Note(id = 22, title = "Old trip", body = "Two nights in Pune", archived = true))
        app.db.alarmDao().upsert(Alarm(id = 31, label = "Trip taxi", hour = 5, minute = 15, daysMask = 0, date = "2026-12-28"))
        app.db.alarmDao().upsert(Alarm(id = 32, label = "", hour = 7, minute = 0, daysMask = 0b0011111, enabled = false))
        app.db.routineDao().upsert(Routine.of("Trip mode", Trigger.Manual, listOf(Action.Dnd(true)), id = 41))
    }

    @Test fun readableAndReachableInEveryLook() {
        everything()
        phone.forEachLook(shown, ALL_OF_IT) {
            phone.assertAccessible()
            search("trip")
            phone.waitTillShown("Trip mode")
            phone.assertAccessible()
        }
    }

    @Test fun drawnInEveryLook() {
        everything()
        phone.forEachLook(shown) { look ->
            search("trip")
            phone.waitTillShown("Trip mode")
            phone.assertAccessible()
            shot("Search-${look.id}")
        }
    }

    @Test fun findsItEverywhereAndSaysWhatItIs() {
        everything()
        screen {
            search("trip")
            phone.waitTillShown("Trip mode")
            val expected = listOf(
                "6 found",
                "Reminders", "Pack for the trip, Today at 18:00, Home", "Book the hotel, Done Tuesday 22 December, For the trip to Goa",
                "Notes", "Packing, Trip insurance", "Old trip, Archived, Two nights in Pune",
                "Alarms", "05:15, Trip taxi, Monday",
                "Routines", "Trip mode, You run it",
            )
            assertEquals(expected, phone.spoken().dropWhile { it != "6 found" })
        }
    }

    @Test fun opensWhatIsPressed() {
        everything()
        screen {
            search("trip")
            phone.waitTillShown("Trip mode")
            listOf("Pack for the trip", "Packing", "Trip taxi", "Trip mode").forEach { phone.press(it) }
            assertEquals(listOf("reminder:11", "note:21", "alarm:31", "routine:41"), opened)
        }
    }

    /** The way it is written on this phone. */
    @Test fun anAlarmIsFoundByItsTime() {
        everything()
        screen {
            search("07:00")
            phone.waitTillShown("1 found")
            assertTrue(phone.spoken().toString(), "07:00, Alarm, Off, Mon to Fri" in phone.spoken())
        }
        app.use24Hours(false)
        screen {
            search("7:00 am")
            phone.waitTillShown("1 found")
        }
    }

    @Test fun saysWhenNothingMatches() {
        everything()
        screen {
            assertTrue(phone.gone("0 found"))
            search("giraffe")
            phone.waitTillShown("Nothing matches \"giraffe\"")
            phone.press("Clear")
            assertTrue(phone.gone("Nothing matches \"giraffe\""))
            phone.waitTillShown("Finds reminders, notes, alarms and routines")
        }
    }

    @Test fun typingCanStartAtOnce() = screen { phone.onNode(hasSetTextAction()).assertIsFocused() }
}
