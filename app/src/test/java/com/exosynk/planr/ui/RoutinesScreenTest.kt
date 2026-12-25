package com.exosynk.planr.ui

import android.app.NotificationManager
import android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY
import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.forgetMessages
import com.exosynk.planr.nextMessage
import com.exosynk.planr.routine.Action
import com.exosynk.planr.routine.Routine
import com.exosynk.planr.routine.Routines
import com.exosynk.planr.routine.RoutinesScreen
import com.exosynk.planr.routine.Trigger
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

@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class)
class RoutinesScreenTest {

    @get:Rule val phone = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<PlanrApp>()
    private val notifications get() = app.getSystemService(NotificationManager::class.java)
    private val opened = mutableListOf<String>()

    @Before fun ready() {
        app.settle()
        app.use24Hours(true)
        shadowOf(notifications).setNotificationPolicyAccessGranted(true)
        forgetMessages()
    }

    @After fun leave() {
        Drafts.routine = null
        forgetMessages()
    }

    // ── What there is ───────────────────────────────────────────────────

    private fun save(r: Routine) = runBlocking { app.db.routineDao().upsert(r) }
    private fun all() = runBlocking { app.db.routineDao().getAll() }
    private fun saved(name: String) = all().single { it.name == name }

    /** The preview's. */
    private fun everything() {
        save(Routine.of("Good morning", Trigger.AlarmDismissed(), listOf(Action.Dnd(false), Action.TodayBrief)))
        save(Routine.of("Bedtime", Trigger.Time(23 * 60, 7 * 60), listOf(Action.Dnd(true), Action.MediaVolume(20))))
        save(Routine.of("Pack for tomorrow", Trigger.Time(20 * 60, days = 0b0011111), listOf(Action.Notify("Pack your bag")), enabled = false))
    }

    /** One that started by something PLANR no longer watches, and has nothing left to do. */
    private val desk = Routine.of("Desk", Trigger.Manual, emptyList())

    @Composable private fun Screen() = RoutinesScreen(
        PaddingValues(top = 28.dp, bottom = 88.dp),
        { Column { TabTop("Alarms", {}, {}); Segmented(listOf("Alarms", "Routines"), 1, {}) } },
        { opened += it },
    )

    private fun screen(check: () -> Unit) = phone.show(ClassicLight, height = ALL_OF_IT, content = { Screen() }, check = check)

    // ── Looking ─────────────────────────────────────────────────────────

    @Test fun readableAndReachableInEveryLook() {
        save(Routine.of("Bedtime", Trigger.Time(23 * 60, 7 * 60), listOf(Action.Dnd(true), Action.MediaVolume(20)), enabled = false))
        save(Routine.of("Up", Trigger.AlarmDismissed(99), listOf(Action.Notify("Pack your bag"))))
        save(desk)
        shadowOf(notifications).setNotificationPolicyAccessGranted(false)
        phone.forEachLook({ Screen() }, ALL_OF_IT) {
            phone.waitTillShown("Bedtime")
            phone.assertAccessible()
        }
    }

    @Test fun drawnInEveryLook() {
        everything()
        phone.forEachLook({ Screen() }) { look ->
            phone.waitTillShown("Bedtime")
            shot("Routines-${look.id}")
        }
    }

    @Test fun ideasDrawnInEveryLook() = phone.forEachLook({ Screen() }) { look ->
        phone.waitTillShown("Ready-made")
        phone.assertAccessible()
        shot("RoutineIdeas-${look.id}")
    }

    @Test fun whenAndThenInWords() {
        everything()
        screen {
            phone.waitTillShown("Bedtime")
            val expected = listOf(
                "Bedtime", "When, 23:00 to 07:00, every day", "Then, Do Not Disturb on, media volume 20%",
                "Good morning", "When, You stop any alarm", "Then, Do Not Disturb off, then show today's plan",
                "Pack for tomorrow, Off", "When, 20:00, Mon to Fri", "Then, Show the message \"Pack your bag\"",
                "New routine",
            )
            assertEquals(expected, phone.spoken().filter { it in expected })
            assertTrue("there is no idea left", "Ready-made" !in phone.spoken())
        }
    }

    @Test fun oneThatIsRunningSaysSo() {
        everything()
        app.getSharedPreferences("routine_state", Context.MODE_PRIVATE).edit(commit = true) { putString("active:${saved("Bedtime").id}", "{}") }
        screen {
            phone.waitTill { "Bedtime, Running now" in phone.spoken() }
            app.getSharedPreferences("routine_state", Context.MODE_PRIVATE).edit(commit = true) { clear() }
            phone.waitTill { "Bedtime" in phone.spoken() }
        }
    }

    // ── Using them ──────────────────────────────────────────────────────

    @Test fun switchedOffAndOn() {
        everything()
        screen {
            phone.find("Bedtime routine").assertIsOn()
            phone.press("Bedtime routine")
            phone.waitTill { !saved("Bedtime").enabled }
            phone.waitTill { "Bedtime, Off" in phone.spoken() }
            phone.find("Bedtime routine").assertIsOff()
        }
    }

    @Test fun runNow() {
        everything()
        screen {
            phone.press("Run now: Bedtime")
            assertEquals("Running: Bedtime", nextMessage().text)
            phone.waitTill { notifications.currentInterruptionFilter == INTERRUPTION_FILTER_PRIORITY }
        }
    }

    @Test fun editOpensIt() {
        everything()
        screen {
            phone.press("Edit: Bedtime")
            assertEquals(listOf("routine:${saved("Bedtime").id}"), opened)
        }
    }

    /** Its switch would do nothing: it never starts by itself. */
    @Test fun oneThatIsRunByHandHasNoSwitch() {
        save(desk.copy(actions = Routine.of("", Trigger.Manual, listOf(Action.TodayBrief)).actions, enabled = false))
        screen {
            phone.waitTill { "When, You run it" in phone.spoken() }
            assertTrue(phone.gone("Desk routine"))
            assertTrue("nor is it off", "Desk" in phone.spoken())
        }
    }

    @Test fun oneWithNothingToDoCannotRun() {
        save(desk)
        screen {
            phone.waitTill { "Then, Nothing yet. Edit it to add a step." in phone.spoken() }
            phone.find("Run now: Desk").assertIsNotEnabled()
        }
    }

    // ── Starting ────────────────────────────────────────────────────────

    @Test fun nothingYet() = screen {
        phone.waitTillShown("No routines yet")
        phone.press("New routine")
        assertEquals(listOf("routine:0"), opened)
        assertEquals(Routines.templates().size, phone.spoken().count { it.startsWith("Add: ") })
    }

    @Test fun aReadyMadeOneIsAddedAsItIs() = screen {
        phone.press("Add: Good morning")
        phone.waitTill { all().size == 1 && phone.gone("Add: Good morning") }
        assertEquals("Good morning", all().single().name)
        val message = nextMessage()
        assertEquals("Added: Good morning" to "Undo", message.text to message.action)
        message.onAction!!()
        phone.waitTill { all().isEmpty() && !phone.gone("Add: Good morning") }
    }

    @Test fun aReadyMadeOneCanBeChangedFirst() = screen {
        phone.press("Change first: Bedtime")
        assertEquals(listOf("routine:0"), opened)
        assertEquals("Bedtime", Drafts.routine?.name)
        assertTrue("it is only there once it is saved", all().isEmpty())
    }

    // ── What the phone must allow ───────────────────────────────────────

    @Test fun silenceNeedsToBeAllowed() {
        everything()
        shadowOf(notifications).setNotificationPolicyAccessGranted(false)
        screen {
            phone.waitTillShown("Routines can't do everything yet")
            phone.press("Fix: Do Not Disturb")
            assertEquals(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS, shadowOf(app).nextStartedActivity.action)
        }
    }

    @Test fun silenceIsAlsoAskedForOneThatIsRunByHand() {
        shadowOf(notifications).setNotificationPolicyAccessGranted(false)
        // It has no switch, so whether it was once off makes no difference.
        save(Routine.of("Meeting", Trigger.Manual, listOf(Action.Dnd(true)), enabled = false))
        screen {
            phone.waitTillShown("Meeting")
            phone.find("Fix: Do Not Disturb")
        }
    }

    @Test fun nothingIsAskedForThatNoRoutineNeeds() {
        save(Routine.of("Pack", Trigger.Time(20 * 60), listOf(Action.Notify("Pack your bag"))))
        shadowOf(notifications).setNotificationPolicyAccessGranted(false)
        screen {
            phone.waitTillShown("Pack")
            phone.onNodeWithText("Routines can't do everything yet").assertDoesNotExist()
        }
    }
}
