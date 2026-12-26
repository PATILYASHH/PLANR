package com.exosynk.planr.ui

import android.app.AlarmManager
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.FullScreenAllowance
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.alarm.AlarmGroup
import com.exosynk.planr.alarm.AlarmScreen
import com.exosynk.planr.alarm.AlarmTime
import com.exosynk.planr.alarm.DismissChallenge
import com.exosynk.planr.allowAlarms
import com.exosynk.planr.forgetMessages
import com.exosynk.planr.nextMessage
import com.exosynk.planr.settle
import com.exosynk.planr.smart.Drafts
import com.exosynk.planr.ui.components.Segmented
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class, shadows = [FullScreenAllowance::class])
class AlarmsScreenTest {

    @get:Rule val phone = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<PlanrApp>()
    private val now = LocalDateTime.of(2026, 12, 25, 9, 41) // a Friday
    private val opened = mutableListOf<String>()

    @Before fun ready() {
        app.settle()
        app.use24Hours(true)
        app.allowAlarms(true)
        forgetMessages()
    }

    @After fun leave() {
        Drafts.alarm = null
        forgetMessages()
    }

    // ── What there is ───────────────────────────────────────────────────

    private fun save(vararg alarms: Alarm) = runBlocking { alarms.forEach { app.db.alarmDao().upsert(it) } }
    private fun group(name: String, on: Boolean = true) = runBlocking { app.db.alarmGroupDao().upsert(AlarmGroup(name = name, enabled = on)) }
    private fun all() = runBlocking { app.db.alarmDao().getAll() }
    private fun groups() = runBlocking { app.db.alarmGroupDao().getAll() }.associate { it.name to it.enabled }
    private fun saved(label: String) = all().single { it.label == label }

    private val wakeUp = Alarm(label = "Wake up", hour = 7, daysMask = WORKDAYS, dismissChallenge = DismissChallenge.MATH.name)
    private val weekend = Alarm(label = "Weekend", hour = 9, daysMask = 0b1100000, enabled = false)

    /** The preview's. */
    private fun everything() {
        val workdays = group("Workdays")
        save(
            wakeUp.copy(groupId = workdays),
            Alarm(label = "Last call", hour = 7, minute = 20, daysMask = WORKDAYS, groupId = workdays),
            weekend,
            Alarm(label = "Take medicine", hour = 21, minute = 45, daysMask = 0b1111111),
        )
    }

    @Composable private fun Screen() = AlarmScreen(
        PaddingValues(top = 28.dp, bottom = 88.dp),
        { Column { TabTop("Alarms", {}, {}); Segmented(listOf("Alarms", "Routines"), 0, {}, Modifier) } },
        { opened += it }, clock = { now },
    )

    private fun screen(height: Int = ALL_OF_IT, check: () -> Unit) = phone.show(ClassicLight, height = height, content = { Screen() }, check = check)

    /** Opens the menu of [of], and does [what] if that is given. */
    private fun menu(of: String, what: String? = null) {
        phone.press("More for $of")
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
        app.allowAlarms(false)
        save(
            Alarm(hour = 5, minute = 30, date = "2027-01-08"),
            Alarm(label = "Gym", hour = 18, daysMask = 0b0010101, groupId = group("Training", on = false)),
            Alarm(label = "Stretch", hour = 11, daysMask = WORKDAYS, skippedAt = AlarmTime.toMillis(now.toLocalDate().atTime(11, 0))),
        )
        phone.forEachLook({ Screen() }, ALL_OF_IT) {
            phone.waitTillShown("Take medicine")
            phone.assertAccessible()
        }
    }

    @Test fun twelveHourTimesHaveRoomToo() {
        app.use24Hours(false)
        save(Alarm(label = "Take medicine", hour = 22, minute = 45, daysMask = 0b1111111))
        phone.show(ClassicLight, text = 2f, width = 320, content = { Screen() }) {
            phone.waitTillShown("10:45 PM")
            phone.assertAccessible()
        }
    }

    @Test fun drawnInEveryLook() {
        everything()
        phone.forEachLook({ Screen() }) { look ->
            app.allowAlarms(true)
            phone.waitTillShown("Wake up")
            shot("Alarms-${look.id}")
            menu("Wake up, 07:00")
            phone.assertAccessible()
            shot("AlarmsMenu-${look.id}")
            phone.press("Move to a group")
            phone.waitTillShown("No group")
            phone.assertAccessible()
            shot("AlarmsGroups-${look.id}")
        }
    }

    @Test fun whatIsMissingDrawnInEveryLook() {
        everything()
        app.allowAlarms(false)
        phone.forEachLook({ Screen() }) { look ->
            phone.waitTillShown("Notifications")
            shot("AlarmsMissing-${look.id}")
        }
    }

    @Test fun oneSentenceForEachAlarmInItsGroup() {
        everything()
        save(Alarm(hour = 23, minute = 5))
        screen {
            phone.waitTillShown("Take medicine")
            val expected = listOf(
                "Next: Take medicine, today at 21:45",
                "Workdays",
                "07:00, Wake up, Mon to Fri, solve 3 sums to stop",
                "07:20, Last call, Mon to Fri",
                "Other alarms",
                "09:00, Weekend, Off, Sat and Sun",
                "21:45, Take medicine, Every day",
                "23:05, Alarm, Today",
                "New group",
            )
            assertEquals(expected, phone.spoken().filter { it in expected })
        }
    }

    @Test fun withoutGroupsThereIsNothingToTellApart() {
        save(weekend)
        screen {
            phone.waitTillShown("Weekend")
            phone.onNodeWithText("All alarms are off").assertExists()
            assertTrue("Other alarms" !in phone.spoken())
        }
    }

    @Test fun nothingYet() = screen(780) {
        phone.waitTillShown("No alarms yet")
        phone.press("Add an alarm")
        assertEquals(listOf("alarm:0"), opened)
    }

    @Test fun tappingOneOpensIt() {
        everything()
        screen {
            phone.press("Weekend")
            assertEquals(listOf("alarm:${saved("Weekend").id}"), opened)
        }
    }

    // ── On and off ──────────────────────────────────────────────────────

    @Test fun turningOneOnSaysWhenItRings() {
        everything()
        screen {
            phone.find("Weekend, 09:00").assertIsOff()
            phone.press("Weekend, 09:00")
            phone.waitTill { saved("Weekend").enabled }
            assertTrue(nextMessage().text.startsWith("Alarm in "))
            phone.waitTill { "09:00, Weekend, Sat and Sun" in phone.spoken() }
            phone.press("Weekend, 09:00")
            phone.waitTill { !saved("Weekend").enabled }
        }
    }

    @Test fun aGroupIsSwitchedAsAWhole() {
        everything()
        screen {
            phone.find("All Workdays alarms").assertIsOn()
            phone.press("All Workdays alarms")
            phone.waitTill { groups() == mapOf("Workdays" to false) }
            phone.waitTill { "07:20, Last call, Group is off, Mon to Fri" in phone.spoken() }
            phone.find("Last call, 07:20").assertIsOn()
            phone.waitTill { shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms.count { it.alarmClockInfo != null } == 1 }
        }
    }

    /** Its own switch is on, but nobody should wait for it to ring. */
    @Test fun turningOneOnInAGroupThatIsOffSaysSo() {
        save(weekend.copy(groupId = group("Holidays", on = false)))
        screen {
            phone.press("Weekend, 09:00")
            val message = nextMessage()
            assertEquals("Holidays is off, so this alarm won't ring", message.text)
            assertEquals("Turn on Holidays", message.action)
            message.onAction!!()
            phone.waitTill { groups() == mapOf("Holidays" to true) }
        }
    }

    // ── The menu ────────────────────────────────────────────────────────

    @Test fun theNextOneCanBeSkipped() {
        save(wakeUp)
        screen {
            menu("Wake up, 07:00", "Skip next")
            phone.waitTill { saved("Wake up").skippedAt != 0L }
            val skipped = AlarmTime.next(wakeUp, LocalDateTime.now())!!
            assertEquals(AlarmTime.toMillis(skipped), saved("Wake up").skippedAt)
            nextMessage().let { assertEquals("Undo", it.action); it.onAction!!() }
            phone.waitTill { saved("Wake up").skippedAt == 0L }
        }
    }

    @Test fun aSkippedOneCanRingAfterAll() {
        save(wakeUp.copy(skippedAt = AlarmTime.toMillis(now.toLocalDate().plusDays(3).atTime(7, 0))))
        screen {
            phone.waitTill { "07:00, Wake up, Mon to Fri, skips Monday, solve 3 sums to stop" in phone.spoken() }
            phone.onNodeWithText("Next: Wake up, Tuesday at 07:00").assertExists()
            menu("Wake up, 07:00", "Don't skip Monday")
            phone.waitTill { saved("Wake up").skippedAt == 0L }
        }
    }

    @Test fun onlyWhatWillRingAgainCanBeSkipped() {
        save(weekend, Alarm(label = "Airport", hour = 5))
        screen {
            for (one in listOf("Weekend, 09:00", "Airport, 05:00")) {
                menu(one)
                assertTrue(one, phone.gone("Skip next"))
                phone.press("Move to a group")
                phone.press("Close")
            }
        }
    }

    @Test fun movedToAGroupAndOutAgain() {
        save(weekend)
        val workdays = group("Workdays")
        screen {
            menu("Weekend, 09:00", "Move to a group")
            phone.press("Workdays")
            phone.waitTill { saved("Weekend").groupId == workdays && phone.gone("Other alarms") }
            assertEquals("Moved to Workdays: Weekend, 09:00", nextMessage().text)
            menu("Weekend, 09:00", "Move to a group")
            phone.press("No group")
            phone.waitTill { saved("Weekend").groupId == null }
            assertEquals("In no group now: Weekend, 09:00", nextMessage().text)
        }
    }

    @Test fun movedToAGroupThatIsMadeOnTheWay() {
        save(weekend)
        screen {
            menu("Weekend, 09:00", "Move to a group")
            phone.press("New group")
            phone.waitTillShown("Save group")
            phone.type("Name", " Free days ")
            phone.press("Save group")
            phone.waitTill { saved("Weekend").groupId != null }
            assertEquals(mapOf("Free days" to true), groups())
        }
    }

    /** Two of the same help nobody: the copy opens to be changed, and is only there once it is saved. */
    @Test fun aDuplicateOpensToBeChanged() {
        save(wakeUp)
        screen {
            menu("Wake up, 07:00", "Duplicate")
            assertEquals(listOf("alarm:0"), opened)
            assertEquals(wakeUp, Drafts.alarm)
            assertEquals(1, all().size)
        }
    }

    @Test fun deletedAndBackAgain() {
        everything()
        screen {
            val before = saved("Weekend")
            menu("Weekend, 09:00", "Delete")
            phone.waitTill { all().none { it.label == "Weekend" } }
            undo("Deleted: Weekend, 09:00")
            phone.waitTill { all().any { it.label == "Weekend" } }
            assertEquals(before, saved("Weekend"))
        }
    }

    // ── Groups ──────────────────────────────────────────────────────────

    @Test fun aGroupCanBeMadeAndRenamed() {
        save(weekend)
        screen {
            phone.press("New group")
            phone.type("Name", "Holidays")
            phone.press("Save group")
            phone.waitTillShown("No alarms in this group")
            menu("Holidays", "Rename group")
            phone.type("Name", "Free days")
            phone.press("Save group")
            phone.waitTill { groups() == mapOf("Free days" to true) }
        }
    }

    @Test fun twoGroupsCannotHaveTheSameName() {
        everything()
        screen {
            phone.press("New group")
            phone.type("Name", "workdays")
            phone.onNodeWithText("There is already a group called Workdays").assertExists()
        }
    }

    @Test fun deletingAGroupKeepsItsAlarms() {
        everything()
        screen {
            menu("Workdays", "Delete group")
            phone.waitTillShown("Its 2 alarms stay, without a group.")
            phone.press("Delete group")
            phone.waitTill { groups().isEmpty() && all().all { it.groupId == null } }
            assertEquals(4, all().size)
        }
    }

    /** What a group that is off keeps quiet rings again without it. */
    @Test fun deletingAGroupThatIsOffWarnsOfItsAlarms() {
        save(wakeUp.copy(groupId = group("Workdays", on = false)))
        screen {
            menu("Workdays", "Delete group")
            phone.waitTillShown("Its alarm stays, and rings again if its own switch is on.")
            phone.press("Cancel")
            assertEquals(1, groups().size)
        }
    }

    // ── What could keep an alarm from ringing ───────────────────────────

    @Test fun nothingIsSaidWhenAlarmsCanRing() {
        everything()
        screen {
            phone.waitTillShown("Wake up")
            assertTrue(phone.gone("Fix: Notifications"))
        }
    }

    @Test fun eachMissingPartCanBeFixed() {
        everything()
        app.allowAlarms(false)
        screen {
            phone.waitTillShown("Alarms could be late or missed")
            assertTrue("an alarm rings without it", phone.gone("Fix: Full screen while in use"))
            for ((part, settings) in listOf(
                "Alarms on time" to Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                "Full screen when locked" to Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                "No battery limits" to Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            )) {
                phone.press("Fix: $part")
                assertEquals(settings, shadowOf(app).nextStartedActivity.action)
            }
        }
    }

    private companion object {
        const val WORKDAYS = 0b0011111
    }
}
