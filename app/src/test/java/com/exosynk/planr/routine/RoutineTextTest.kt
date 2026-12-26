package com.exosynk.planr.routine

import com.exosynk.planr.time.TimeText
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class RoutineTextTest {

    private fun labels(is24Hour: Boolean = true) = RoutineLabels(
        TimeText(is24Hour, Locale.UK),
        app = { if (it == "com.music") "Music" else it },
        alarm = { if (it == 1L) "Wake up, 07:00" else null },
        group = { if (it == 1L) "Workdays" else null },
    )

    private fun starts(t: Trigger, is24Hour: Boolean = true) = RoutineText.trigger(t, labels(is24Hour))
    private fun does(vararg steps: Action) = RoutineText.actions(steps.toList(), labels())

    @Test fun whatStartsIt() {
        assertEquals("You run it", starts(Trigger.Manual))
        assertEquals("23:00 to 07:00, every day", starts(Trigger.Time(23 * 60, 7 * 60)))
        assertEquals("20:00, Mon to Fri", starts(Trigger.Time(20 * 60, days = 0b0011111)))
        assertEquals("11:00 pm to 7:00 am, Sat and Sun", starts(Trigger.Time(23 * 60, 7 * 60, 0b1100000), is24Hour = false))
        assertEquals("You stop any alarm", starts(Trigger.AlarmDismissed()))
        assertEquals("You stop the alarm Wake up, 07:00", starts(Trigger.AlarmDismissed(1)))
        assertEquals("You stop an alarm that is deleted", starts(Trigger.AlarmDismissed(2)))
        assertEquals("You tap any tag that tells PLANR", starts(Trigger.TagTapped()))
        assertEquals("You tap the tag Desk", starts(Trigger.TagTapped("04:A2", "Desk")))
        assertEquals("You tap the tag 04:A2", starts(Trigger.TagTapped("04:A2")))
    }

    @Test fun whatItDoes() {
        assertEquals("Do Not Disturb on, media volume 20%", does(Action.Dnd(true), Action.MediaVolume(20)))
        assertEquals("Show the message \"Pack your bag\"", does(Action.Notify("Pack your bag")))
        assertEquals("Nothing yet. Edit it to add a step.", does())
    }

    @Test fun everyStepHasItsWords() {
        val expected = mapOf(
            Action.Dnd(false) to "Do Not Disturb off",
            Action.Ringer(RingerMode.SOUND) to "Sound on",
            Action.Ringer(RingerMode.VIBRATE) to "Vibrate only",
            Action.Ringer(RingerMode.SILENT) to "Sound off",
            Action.MediaVolume(0) to "Media volume 0%",
            Action.AlarmGroupSwitch(1, false) to "All Workdays alarms off",
            Action.AlarmGroupSwitch(2, true) to "The alarms of a deleted group on",
            Action.TodayBrief to "Show today's plan",
            Action.OpenApp("com.music") to "Open Music",
            Action.OnDevice(DeviceCommand.LOCK) to "On your computer, lock the screen",
            Action.OnDevice(DeviceCommand.OPEN_APP, "Spotify") to "On your computer, open Spotify",
        )
        assertEquals(expected, expected.mapValues { (step, _) -> does(step) })
    }

    /** What is set is listed; what happens comes after it. */
    @Test fun oneStepAfterTheOther() {
        assertEquals("Do Not Disturb off, then show today's plan", does(Action.Dnd(false), Action.TodayBrief))
        assertEquals(
            "Show today's plan, then open Music, sound on",
            does(Action.TodayBrief, Action.OpenApp("com.music"), Action.Ringer(RingerMode.SOUND)),
        )
    }
}
