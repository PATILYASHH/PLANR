package com.exosynk.planr.routine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Routines from a PLANR that still had Habit: nothing the person set up may disappear. */
class RoutineUpgradeTest {

    private fun saved(trigger: String, actions: String = """[{"type":"todayBrief"}]""") = Routine(
        id = 7, name = "Desk", enabled = false, trigger = trigger, actions = actions, undoOnEnd = true, lastRunAt = 99,
    )

    @Test fun routinesWhoseStarterIsGoneAreRunByHand() {
        listOf(
            """{"type":"charging"}""",
            """{"type":"batteryLow","percent":15}""",
            """{"type":"headphones"}""",
            """{"type":"appOpened","pkg":"com.x"}""",
            """{"type":"offGridStarted"}""",
            """{"type":"offGridEnded"}""",
            """{"type":"focusFinished"}""",
        ).forEach { old ->
            val r = RoutineUpgrade.convert(saved(old))!!
            assertEquals(old, """{"type":"manual"}""", r.trigger)
            assertEquals(old, saved(old).copy(trigger = r.trigger), r) // name, id, on/off and steps stay
        }
    }

    @Test fun habitStepsAreDroppedAndTheRestStay() {
        val r = RoutineUpgrade.convert(
            saved(
                """{"type":"charging"}""",
                """[{"type":"focus","minutes":25,"cycles":2},{"type":"ringer","mode":"VIBRATE"},{"type":"offGrid","minutes":60}]""",
            ),
        )!!
        assertEquals(listOf(Action.Ringer(RingerMode.VIBRATE)), r.parsedActions)
    }

    @Test fun aTimedRoutineKeepsItsTimeWhenItLosesAStep() {
        val r = RoutineUpgrade.convert(
            saved(
                """{"type":"time","start":1380,"end":420,"days":127}""",
                """[{"type":"dnd","on":true},{"type":"gateway","on":true}]""",
            ),
        )!!
        assertEquals(Trigger.Time(23 * 60, 7 * 60), r.parsedTrigger)
        assertEquals(listOf(Action.Dnd(true)), r.parsedActions)
    }

    @Test fun aRoutineLeftWithoutStepsIsKept() {
        val r = RoutineUpgrade.convert(saved("""{"type":"manual"}""", """[{"type":"focus","minutes":25,"cycles":1}]"""))!!
        assertEquals("[]", r.actions)
        assertEquals("Desk", r.name)
    }

    @Test fun plannerRoutinesAreLeftAlone() {
        assertNull(RoutineUpgrade.convert(saved("""{"type":"time","start":480,"end":-1,"days":31}""")))
        assertNull(RoutineUpgrade.convert(saved("""{"type":"alarmDismissed","alarmId":3}""")))
        assertNull(RoutineUpgrade.convert(saved("""{"type":"manual"}""", "[]")))
    }
}
