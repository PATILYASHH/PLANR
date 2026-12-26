package com.exosynk.planr.routine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class RoutineLogicTest {

    private val home = Trigger.Place("home", "Home")
    private val car = Trigger.Bluetooth("car", "Car Audio")
    private val evening = Trigger.Time(18 * 60, 23 * 60)
    private val tenPm = Trigger.Time(22 * 60)
    private val alarm = Trigger.AlarmDismissed()
    private fun all(vararg parts: Trigger) = Trigger.Several(true, parts.toList())
    private fun any(vararg parts: Trigger) = Trigger.Several(false, parts.toList())

    /** Monday 9 November 2026. */
    private fun at(hour: Int, minute: Int = 0, day: Int = 9) = LocalDateTime.of(2026, 11, day, hour, minute)

    private fun phone(
        time: LocalDateTime = at(20), there: Boolean? = null, connected: Boolean? = null, network: Boolean? = null, plugged: Boolean? = null,
    ) = PhoneNow(time, plugged, device = { connected }, place = { there }, network = { network })

    // ── One on its own ──────────────────────────────────────────────────

    @Test fun whatIsTrueNow() {
        val away = home.copy(there = false)
        val cases = listOf(
            Triple(home, phone(there = true), true), Triple(home, phone(there = false), false),
            Triple(away, phone(there = true), false), Triple(away, phone(there = false), true),
            Triple(car, phone(connected = true), true), Triple(car.copy(connected = false), phone(connected = true), false),
            Triple(Trigger.Wifi("Office"), phone(network = true), true), Triple(Trigger.Wifi("Office", connected = false), phone(network = false), true),
            Triple(Trigger.Power(), phone(plugged = true), true), Triple(Trigger.Power(plugged = false), phone(plugged = true), false),
            Triple(evening, phone(at(18)), true), Triple(evening, phone(at(23)), false),
        )
        cases.forEach { (t, now, expected) -> assertEquals("$t at $now", expected, RoutineLogic.holds(t, now)) }
    }

    /** Neither there nor away: it starts nothing, and what is running for it ends. */
    @Test fun whatPlanrHasNotHeardIsNotSo() {
        for (t in listOf(home, home.copy(there = false), car, car.copy(connected = false), Trigger.Wifi("x"), Trigger.Wifi("x", false), Trigger.Power(), Trigger.Power(false))) {
            assertFalse("$t", RoutineLogic.holds(t, phone()))
        }
    }

    @Test fun aMomentIsNeverTrueForAWhile() {
        for (t in listOf(tenPm, alarm, Trigger.Manual)) assertFalse("$t", RoutineLogic.shouldRun(t, phone(at(22))))
    }

    // ── All of several ──────────────────────────────────────────────────

    @Test fun allOfThemHaveToBeTrue() {
        val t = all(home, evening)
        assertTrue(RoutineLogic.shouldRun(t, phone(at(20), there = true)))
        assertFalse(RoutineLogic.shouldRun(t, phone(at(20), there = false)))
        assertFalse(RoutineLogic.shouldRun(t, phone(at(12), there = true)))
        assertTrue(t.lasts)
    }

    @Test fun aMomentCountsOnlyWhileTheOthersAreTrue() {
        val t = all(tenPm, home)
        val ten = Moment.Clock(at(22))
        assertTrue(RoutineLogic.startsAt(t, ten, phone(at(22), there = true)))
        assertFalse(RoutineLogic.startsAt(t, ten, phone(at(22), there = false)))
        assertFalse("another moment", RoutineLogic.startsAt(t, Moment.AlarmStopped(1), phone(at(22), there = true)))
        assertFalse("it never runs for a while", RoutineLogic.shouldRun(t, phone(at(22), there = true)))
        assertFalse(t.lasts)
    }

    @Test fun withoutAMomentNothingStartsAtOne() {
        assertFalse(RoutineLogic.startsAt(all(home, evening), Moment.Clock(at(18)), phone(at(18), there = true)))
        assertFalse(RoutineLogic.startsAt(home, Moment.AlarmStopped(1), phone(there = true)))
        assertFalse(RoutineLogic.startsAt(Trigger.Manual, Moment.AlarmStopped(1), phone()))
    }

    @Test fun aTagThatIsTappedStartsIt() {
        val desk = Trigger.TagTapped("04:A2", "Desk")
        assertTrue(RoutineLogic.startsAt(desk, Moment.TagTapped("04:A2"), phone()))
        assertFalse("another tag", RoutineLogic.startsAt(desk, Moment.TagTapped("04:B7"), phone()))
        assertTrue("any tag", RoutineLogic.startsAt(Trigger.TagTapped(), Moment.TagTapped("04:B7"), phone()))
        assertFalse("an alarm isn't a tag", RoutineLogic.startsAt(desk, Moment.AlarmStopped(1), phone()))
        assertTrue("at home", RoutineLogic.startsAt(all(desk, home), Moment.TagTapped("04:A2"), phone(there = true)))
        assertFalse("not at home", RoutineLogic.startsAt(all(desk, home), Moment.TagTapped("04:A2"), phone(there = false)))
        assertFalse(RoutineLogic.shouldRun(desk, phone()))
        assertTrue("a tag and an alarm can't happen together", RoutineLogic.clash(all(desk, alarm)) != null)
    }

    // ── Any of several ──────────────────────────────────────────────────

    @Test fun oneOfThemIsEnough() {
        val t = any(home, car)
        assertTrue(RoutineLogic.shouldRun(t, phone(connected = true)))
        assertTrue(RoutineLogic.shouldRun(t, phone(there = true, connected = false)))
        assertFalse(RoutineLogic.shouldRun(t, phone(there = false, connected = false)))
    }

    @Test fun aMomentOfAnyStartsItByItself() {
        val t = any(alarm, car)
        assertTrue(RoutineLogic.startsAt(t, Moment.AlarmStopped(1), phone(connected = false)))
        assertTrue(RoutineLogic.shouldRun(t, phone(connected = true)))
        assertFalse(RoutineLogic.shouldRun(t, phone(connected = false)))
        assertTrue(t.lasts)
    }

    @Test fun nothingChosenYetNeverRuns() {
        for (t in listOf(all(), any())) {
            assertFalse(RoutineLogic.shouldRun(t, phone()))
            assertFalse(RoutineLogic.startsAt(t, Moment.AlarmStopped(1), phone()))
        }
    }

    // ── Moments ─────────────────────────────────────────────────────────

    @Test fun theChosenAlarmOnly() {
        val t = Trigger.AlarmDismissed(5)
        assertTrue(RoutineLogic.startsAt(t, Moment.AlarmStopped(5), phone()))
        assertFalse(RoutineLogic.startsAt(t, Moment.AlarmStopped(6), phone()))
        assertFalse(RoutineLogic.startsAt(alarm, Moment.Clock(at(7)), phone(at(7))))
    }

    /** The phone may wake PLANR late. What counts is the time it was set for. */
    @Test fun theTimeItWasSetFor() {
        val weekdays = tenPm.copy(days = 0b0011111)
        assertTrue(RoutineLogic.startsAt(weekdays, Moment.Clock(at(22)), phone(at(22, 7))))
        assertFalse("another time of the same routine", RoutineLogic.startsAt(weekdays, Moment.Clock(at(21)), phone(at(22))))
        assertFalse("a Saturday", RoutineLogic.startsAt(weekdays, Moment.Clock(at(22, day = 14)), phone(at(22, day = 14))))
        assertFalse("a window begins by being true", RoutineLogic.startsAt(evening, Moment.Clock(at(18)), phone(at(18))))
        assertTrue(RoutineLogic.startsAt(any(Trigger.Time(7 * 60), tenPm), Moment.Clock(at(22)), phone(at(22))))
    }

    // ── Leaving, disconnecting, unplugging ──────────────────────────────

    /** "Leaving home" that is saved while you are out would otherwise start at once. */
    @Test fun leavingNeedsToHaveBeenThere() {
        val leave = home.copy(there = false)
        assertEquals(setOf(0), RoutineLogic.waitsAtFirst(leave, phone(there = false)))
        assertFalse(RoutineLogic.shouldRun(leave, phone(there = false), waiting = setOf(0)))
        assertEquals("still out", setOf(0), RoutineLogic.stillWaits(leave, phone(there = false), setOf(0)))
        assertEquals("back home", emptySet<Int>(), RoutineLogic.stillWaits(leave, phone(there = true), setOf(0)))
        assertTrue(RoutineLogic.shouldRun(leave, phone(there = false)))
    }

    @Test fun whatWaitsIsWhatIsOverAlready() {
        val t = any(home.copy(there = false), car.copy(connected = false), Trigger.Power(plugged = false), Trigger.Wifi("Office", connected = false), home, evening)
        assertEquals(setOf(0, 1, 2, 3), RoutineLogic.waitsAtFirst(t, phone(there = false, connected = false, network = false, plugged = false)))
        assertEquals("nothing is known yet: what comes may be that you were out all along", setOf(0, 1, 2, 3), RoutineLogic.waitsAtFirst(t, phone()))
        assertEquals(emptySet<Int>(), RoutineLogic.waitsAtFirst(t, phone(there = true, connected = true, network = true, plugged = true)))
        assertEquals("only one of them is over", setOf(1), RoutineLogic.stillWaits(t, phone(there = true, connected = false, plugged = true, network = true), setOf(0, 1, 2, 3)))
    }

    /** It may only be a phone that hasn't told PLANR yet. Then it's still waiting. */
    @Test fun notKnowingIsNotHavingBeenThere() {
        val leave = home.copy(there = false)
        assertEquals(setOf(0), RoutineLogic.stillWaits(leave, phone(), setOf(0)))
    }

    @Test fun whatWaitsHoldsBackAMomentToo() {
        val t = all(tenPm, home.copy(there = false))
        val ten = Moment.Clock(at(22))
        assertFalse(RoutineLogic.startsAt(t, ten, phone(at(22), there = false), waiting = setOf(1)))
        assertTrue(RoutineLogic.startsAt(t, ten, phone(at(22), there = false)))
    }

    // ── The next look ───────────────────────────────────────────────────

    @Test fun theNextTimeOfAllOfThem() {
        assertEquals(at(18), RoutineTime.nextBoundary(all(home, evening), at(12)))
        assertEquals(at(22), RoutineTime.nextBoundary(any(evening, tenPm), at(20)))
        assertEquals("the end of the first", at(23), RoutineTime.nextBoundary(any(evening, Trigger.Time(7 * 60)), at(20)))
        assertNull(RoutineTime.nextBoundary(all(home, car), at(12)))
        assertNull(RoutineTime.nextBoundary(Trigger.Manual, at(12)))
    }

    // ── What is missing ─────────────────────────────────────────────────

    @Test fun whatKeepsItFromBeingSaved() {
        val plan = Action.TodayBrief
        fun missing(t: Trigger, vararg steps: Action, name: String = "Evening") = RoutineLogic.missing(Routine.of(name, t, steps.toList()))
        assertNull(missing(all(home, evening), plan))
        assertNull(missing(Trigger.Manual, plan))
        assertEquals("Give it a name.", missing(home, plan, name = " "))
        assertEquals("Add a condition: when should it run?", missing(all(), plan))
        assertEquals("Choose the place.", missing(all(evening, Trigger.Place("", "")), plan))
        assertEquals("Choose the device.", missing(Trigger.Bluetooth("", ""), plan))
        assertEquals("Choose the network.", missing(Trigger.Wifi(""), plan))
        assertEquals("Add a step: what should happen?", missing(home))
        assertEquals("Choose the device.", missing(home, plan, Action.ConnectDevice("", "")))
        assertEquals("Choose the network.", missing(home, Action.JoinWifi("")))
    }

    @Test fun momentsThatNeverMeet() {
        val never = "Two moments can't happen together. Choose Any of these, or give the time an end."
        fun missing(t: Trigger) = RoutineLogic.missing(Routine.of("Up", t, listOf(Action.TodayBrief)))
        assertEquals(never, missing(all(alarm, tenPm)))
        assertEquals(never, missing(all(tenPm, home, Trigger.Time(7 * 60))))
        assertNull(missing(any(alarm, tenPm)))
        assertNull(missing(all(alarm, evening)))
    }
}
