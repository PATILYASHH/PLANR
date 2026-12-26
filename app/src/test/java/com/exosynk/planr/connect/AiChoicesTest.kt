package com.exosynk.planr.connect

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.FakeConectr
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.settle
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What the person lets AI apps do and see. */
@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class)
class AiChoicesTest {

    private val app get() = ApplicationProvider.getApplicationContext<PlanrApp>()

    @Before fun ready() {
        app.settle()
        FakeConectr.installApp(app)
    }

    @After fun leave() = FakeConectr.remove(app)

    private fun turn(on: Boolean) = runBlocking { PlanrAi.setOn(app, on) }
    private fun choose(how: AiChoices.() -> AiChoices) = runBlocking { PlanrAi.choose(app, how) }

    @Test fun theNamesOfTheActionsAreWhatConectrAllows() {
        assertTrue(AiAction.entries.all { it.id.matches(Regex("[a-z_]{3,40}")) })
        assertEquals(AiAction.SET_ALARM_ENABLED, AiAction.of("set_alarm_enabled"))
        assertNull(AiAction.of("SET_ALARM_ENABLED"))
        assertNull(AiAction.of("delete_all"))
    }

    @Test fun everythingAsksUntilThatIsChosen() {
        assertEquals(AiAction.entries.toList(), AiAction.entries.filter { AiChoices().asksFirst(it) })
    }

    @Test fun deletingAndTheLookAlwaysAsk() {
        val everything = AiChoices(without = AiKind.entries.toSet())
        assertEquals(
            listOf("delete_reminder", "delete_list", "delete_alarm", "delete_alarm_group", "delete_routine", "delete_note", "set_look"),
            AiAction.entries.filter { everything.asksFirst(it) }.map { it.id },
        )
    }

    @Test fun oneKindLetsOnlyItsOwnThrough() {
        val alarms = AiChoices(without = setOf(AiKind.ALARMS))
        assertEquals(
            listOf("add_alarm", "update_alarm", "set_alarm_enabled", "skip_alarm", "add_alarm_group", "update_alarm_group", "set_alarm_group_enabled"),
            AiAction.entries.filter { !alarms.asksFirst(it) }.map { it.id },
        )
    }

    @Test fun whoTurnsItOnNowSharesAlarmsAndRoutinesToo() {
        turn(on = true)
        assertEquals(AiChoices(without = emptySet(), reminders = true, alarms = true, names = false), PlanrAi.choices(app))
    }

    /** PLANR 0.9 shared reminders and notes, and nobody was asked for more. */
    @Test fun whoSharedBeforeSharesNoMoreThanBefore() {
        app.getSharedPreferences("planr_ai", Context.MODE_PRIVATE).edit().putBoolean("on", true).commit()
        PlanrAi.forget()
        assertTrue(PlanrAi.isOn(app))
        assertEquals(AiChoices(reminders = true, alarms = false, names = false), PlanrAi.choices(app))
        turn(on = false)
        turn(on = true)
        assertFalse("turning it off and on again doesn't share more", PlanrAi.choices(app).alarms)
    }

    @Test fun whatWasChosenStays() {
        turn(on = true)
        choose { copy(without = setOf(AiKind.NOTES), reminders = false, alarms = false, names = true) }
        turn(on = false)
        turn(on = true)
        PlanrAi.forget()
        assertEquals(AiChoices(setOf(AiKind.NOTES), reminders = false, alarms = false, names = true), PlanrAi.choices(app))
    }

    @Test fun aChoiceIsSharedAtOnce() {
        assertTrue(FakeConectr.snapshots.isEmpty())
        turn(on = true)
        assertNotNull("so is what PLANR has once it is on", FakeConectr.snapshots.single())
        val before = FakeConectr.snapshots.size
        choose { copy(names = true) }
        assertEquals(before + 1, FakeConectr.snapshots.size)
        turn(on = false)
        assertNull("CONECTR deletes its copy", FakeConectr.snapshots.last())
        choose { copy(names = false) }
        assertNull("nothing goes out while it is off", FakeConectr.snapshots.last())
    }
}
