package com.exosynk.planr

import com.exosynk.planr.notes.Checklist
import com.exosynk.planr.notes.ChecklistItem
import com.exosynk.planr.routine.Action
import com.exosynk.planr.routine.DeviceCommand
import com.exosynk.planr.routine.RingerMode
import com.exosynk.planr.routine.Routine
import com.exosynk.planr.routine.RoutineCodec
import com.exosynk.planr.routine.RoutineTime
import com.exosynk.planr.routine.Trigger
import com.exosynk.planr.routine.triggerOf
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class RoutineTest {

    private fun at(day: Int, h: Int, m: Int = 0) = LocalDateTime.of(2026, 11, day, h, m)

    @Test fun triggersRoundTrip() {
        val all = listOf(
            Trigger.Manual, Trigger.Time(600, 900, 0b0011111), Trigger.Time(420), Trigger.AlarmDismissed(),
            Trigger.AlarmDismissed(5), Trigger.TagTapped(), Trigger.TagTapped("04:A2:1F:9B", "Desk"),
        )
        all.forEach { assertEquals(it, RoutineCodec.decodeTrigger(RoutineCodec.encodeTrigger(it))) }
        assertNull(RoutineCodec.decodeTrigger("{\"type\":\"teleport\"}"))
        assertNull(RoutineCodec.decodeTrigger("nope"))
    }

    // ── Conditions ──────────────────────────────────────────────────────

    private val home = Trigger.Place("p1", "Home", metres = 200)
    private val car = Trigger.Bluetooth("00:11:22:33:44:55", "Car Audio")
    private val oneOfEach = listOf(
        home, home.copy(there = false), car, car.copy(connected = false), Trigger.Wifi("Office"), Trigger.Wifi("Office", connected = false),
        Trigger.Power(), Trigger.Power(plugged = false), Trigger.Time(0, days = 0b0011111, allDay = true),
        Trigger.Time(600, 900), Trigger.Time(420), Trigger.AlarmDismissed(5),
    )

    @Test fun everyConditionComesBackAsItWas() {
        oneOfEach.forEach { assertEquals(it, RoutineCodec.decodeTrigger(RoutineCodec.encodeTrigger(it))) }
        for (all in listOf(true, false)) {
            val several = Trigger.Several(all, oneOfEach)
            assertEquals(several, RoutineCodec.decodeTrigger(RoutineCodec.encodeTrigger(several)))
        }
    }

    /** An older PLANR reads them in a backup, and this one must not see a difference where there is none. */
    @Test fun whatWasThereBeforeIsWrittenAsBefore() {
        fun written(t: Trigger) = JSONObject(RoutineCodec.encodeTrigger(t)).let { o -> o.keys().asSequence().associateWith(o::get) }
        assertEquals(mapOf("type" to "manual"), written(Trigger.Manual))
        assertEquals(mapOf("type" to "time", "start" to 1380, "end" to 420, "days" to 127), written(Trigger.Time(1380, 420)))
        assertEquals(mapOf("type" to "alarmDismissed", "alarmId" to 5), written(Trigger.AlarmDismissed(5)))
    }

    /** Leaving out the one that isn't known would start the routine at the wrong time. */
    @Test fun conditionsThatAreNotAllKnownAreNotRead() {
        fun several(vararg parts: String) = RoutineCodec.decodeTrigger("""{"type":"several","all":true,"parts":[${parts.joinToString()}]}""")
        val power = """{"type":"power","plugged":true}"""
        assertEquals(Trigger.Several(true, listOf(Trigger.Power(), Trigger.Power())), several(power, power))
        assertNull(several(power, """{"type":"teleport"}"""))
        assertNull(several(power, "7"))
        assertNull("one that is run by hand has no conditions", several(power, """{"type":"manual"}"""))
        assertNull("one inside the other", several(power, """{"type":"several","all":true,"parts":[]}"""))
    }

    @Test fun oddValuesAreHeldInside() {
        assertEquals(Trigger.Place("p1", "", metres = 1000), RoutineCodec.decodeTrigger("""{"type":"place","id":"p1","metres":99999}"""))
        assertEquals(Trigger.Place("p1", "", metres = 100), RoutineCodec.decodeTrigger("""{"type":"place","id":"p1","metres":-3}"""))
        assertEquals(listOf(Action.Brightness(100), Action.Brightness(0)), RoutineCodec.decodeActions("""[{"type":"brightness","percent":400},{"type":"brightness","percent":-1}]"""))
    }

    @Test fun oneConditionNeedsNoGroup() {
        assertEquals(home, triggerOf(listOf(home), all = false))
        assertEquals(Trigger.Several(true, listOf(home, car)), triggerOf(listOf(home, car), all = true))
        assertEquals(Trigger.Manual, triggerOf(listOf(home, Trigger.Manual), all = true))
        assertEquals(listOf(home), home.conditions)
        assertEquals(listOf(home, car), Trigger.Several(false, listOf(home, car)).conditions)
        assertEquals(emptyList<Trigger>(), Trigger.Manual.conditions)
        assertTrue(home.needsAll && Trigger.Several(true, listOf(home, car)).needsAll)
        assertFalse(Trigger.Several(false, listOf(home, car)).needsAll)
    }

    @Test fun whichOnesLast() {
        val moments = listOf(Trigger.Time(420), Trigger.AlarmDismissed(5))
        assertEquals(moments, oneOfEach.filter { !it.lasts })
    }

    // ── Steps ───────────────────────────────────────────────────────────

    @Test fun everyNewStepComesBackAsItWas() {
        val steps = listOf(
            Action.Wifi(true), Action.Wifi(false, bySelf = true), Action.JoinWifi("Guest"), Action.JoinWifi("Guest", leave = false),
            Action.Bluetooth(true), Action.Bluetooth(false, bySelf = true), Action.ConnectDevice("00:11:22:33:44:55", "JBL Flip"),
            Action.Brightness(40), Action.AutoRotate(false),
        )
        assertEquals(steps, RoutineCodec.decodeActions(RoutineCodec.encodeActions(steps)))
        assertTrue(steps.all { it.isUndoable })
    }

    /** What an older PLANR would leave out, or not start at all. */
    @Test fun whatOnlyThisPlanrKnows() {
        fun known(t: Trigger, vararg steps: Action) = Routine.of("", t, steps.toList()).isKnownTo09
        assertTrue(known(Trigger.Time(420, days = 1), Action.Dnd(true), Action.OpenApp("com.y")))
        assertTrue(known(Trigger.Manual) && known(Trigger.AlarmDismissed()))
        assertFalse(known(Trigger.Time(0, allDay = true)))
        assertFalse(known(Trigger.Power()))
        assertFalse(known(Trigger.Several(true, listOf(Trigger.Time(420), Trigger.Time(480)))))
        assertFalse(known(Trigger.Manual, Action.Dnd(true), Action.AutoRotate(true)))
    }

    @Test fun actionsRoundTripAndDropUnknown() {
        val list = listOf(
            Action.Dnd(true), Action.Ringer(RingerMode.SILENT), Action.MediaVolume(40),
            Action.AlarmGroupSwitch(3, true), Action.Notify("hi"), Action.TodayBrief, Action.OpenApp("com.y"),
            Action.OnDevice(DeviceCommand.LOCK), Action.OnDevice(DeviceCommand.OPEN_LINK, "https://exosynk.com"),
        )
        assertEquals(list, RoutineCodec.decodeActions(RoutineCodec.encodeActions(list)))
        assertEquals(listOf(Action.Dnd(true)), RoutineCodec.decodeActions("[{\"type\":\"dnd\",\"on\":true},{\"type\":\"warp\"}]"))
    }

    @Test fun aComputerStepThatNeedsSomethingIsLeftOutWithoutIt() {
        assertEquals(
            listOf(Action.OnDevice(DeviceCommand.SLEEP)),
            RoutineCodec.decodeActions(
                "[{\"type\":\"onDevice\",\"command\":\"openUrl\",\"value\":\" \"}," +
                    "{\"type\":\"onDevice\",\"command\":\"formatDisk\"}," +
                    "{\"type\":\"onDevice\",\"command\":\"sleepPc\",\"value\":\"ignored\"}]"
            ),
        )
    }

    @Test fun stateTriggers() {
        assertTrue(Trigger.Time(600, 700).lasts)
        assertFalse(Trigger.Time(600).lasts)
        assertFalse(Trigger.AlarmDismissed().lasts)
        assertFalse(Trigger.TagTapped().lasts)
        assertFalse(Trigger.Manual.lasts)
    }

    @Test fun overnightWindow() {
        val bed = Trigger.Time(23 * 60, 7 * 60)
        assertTrue(RoutineTime.isInWindow(bed, at(9, 23, 30)))
        assertTrue(RoutineTime.isInWindow(bed, at(10, 6, 59)))
        assertFalse(RoutineTime.isInWindow(bed, at(10, 7)))
        // Inside the window the next wake-up is the end; outside it's the next start.
        assertEquals(at(10, 7), RoutineTime.nextBoundary(bed, at(10, 2)))
        assertEquals(at(10, 23), RoutineTime.nextBoundary(bed, at(10, 12)))
    }

    /** A day begins and ends at midnight. */
    @Test fun allDayOnChosenDays() {
        val work = Trigger.Time(0, days = 0b0011111, allDay = true) // 9 November 2026 is a Monday.
        assertTrue(RoutineTime.isInWindow(work, at(9, 0)))
        assertTrue(RoutineTime.isInWindow(work, at(13, 23, 59)))
        assertFalse(RoutineTime.isInWindow(work, at(14, 0)))
        assertEquals(at(12, 0), RoutineTime.nextBoundary(work, at(11, 12)))
        assertEquals("over the weekend", at(16, 0), RoutineTime.nextBoundary(work, at(14, 12)))
    }

    /** An end that is its start was never an end, and old ones may have it. */
    @Test fun theSameStartAndEndIsAMoment() {
        assertFalse(Trigger.Time(600, 600).lasts)
        assertFalse(RoutineTime.isInWindow(Trigger.Time(600, 600), at(9, 12)))
    }

    @Test fun instantTimeOnlyOnChosenDays() {
        val weekday = Trigger.Time(8 * 60, days = 0b0011111)
        assertEquals(at(16, 8), RoutineTime.nextStart(weekday, at(13, 9))) // Fri 9:00 → Mon 8:00
    }

    @Test fun checklistRoundTripAndFromText() {
        val items = listOf(ChecklistItem("milk", true), ChecklistItem("eggs \"large\""))
        assertEquals(items, Checklist.decode(Checklist.encode(items)))
        assertEquals(listOf(ChecklistItem("a"), ChecklistItem("b"), ChecklistItem("c", done = true)), Checklist.fromText("- a\n\n☐ b\n☑ c"))
        assertEquals(emptyList<ChecklistItem>(), Checklist.decode("garbage"))
    }
}
