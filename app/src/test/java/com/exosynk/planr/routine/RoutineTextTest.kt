package com.exosynk.planr.routine

import com.exosynk.planr.time.TimeText
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.util.Locale

class RoutineTextTest {

    /** @param byTap what this phone can't do by itself. */
    private fun labels(is24Hour: Boolean = true, byTap: (Action) -> Boolean = { it is Action.Wifi && !it.bySelf }) = RoutineLabels(
        TimeText(is24Hour, Locale.UK),
        app = { if (it == "com.music") "Music" else it },
        alarm = { if (it == 1L) "Wake up, 07:00" else null },
        group = { if (it == 1L) "Workdays" else null },
        bySelf = { !byTap(it) },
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

    // ── Places, devices, networks, the charger ──────────────────────────

    private val home = Trigger.Place("p1", "Home")
    private val car = Trigger.Bluetooth("00:11:22:33:44:55", "Car Audio")
    private val office = Trigger.Wifi("Office")
    private val evening = Trigger.Time(18 * 60, 23 * 60)
    private val workdays = Trigger.Time(0, days = 0b0011111, allDay = true)
    private fun all(vararg parts: Trigger) = Trigger.Several(true, parts.toList())
    private fun any(vararg parts: Trigger) = Trigger.Several(false, parts.toList())

    @Test fun oneOfTheNewConditions() {
        val expected = mapOf(
            home to "You arrive at Home",
            home.copy(there = false) to "You leave Home",
            car to "Car Audio connects",
            car.copy(connected = false) to "Car Audio disconnects",
            office to "Office Wi-Fi connects",
            office.copy(connected = false) to "Office Wi-Fi disconnects",
            car.copy(name = "iPod") to "iPod connects",
            Trigger.Power() to "You plug in the charger",
            Trigger.Power(plugged = false) to "You unplug the charger",
            workdays to "All day, Mon to Fri",
        )
        assertEquals(expected, expected.mapValues { (t, _) -> starts(t) })
    }

    /** With hours it may also start while you are there already, so nobody has to arrive. */
    @Test fun allOfSeveral() {
        assertEquals("You are at Home, 18:00 to 23:00", starts(all(home, evening)))
        assertEquals("whichever was added first", "You are at Home, 18:00 to 23:00", starts(all(evening, home)))
        assertEquals("You are away from Home and Car Audio is connected", starts(all(home.copy(there = false), car)))
        assertEquals(
            "Car Audio is not connected and Office Wi-Fi is connected and the charger is plugged in, 18:00 to 23:00, Mon to Fri",
            starts(all(car.copy(connected = false), office, Trigger.Power(), evening.copy(days = 0b0011111))),
        )
        assertEquals("You stop any alarm and the charger is not plugged in", starts(all(Trigger.AlarmDismissed(), Trigger.Power(false))))
        assertEquals("You are at Home, at 22:00, Sat and Sun", starts(all(home, Trigger.Time(22 * 60, days = 0b1100000))))
        assertEquals("From 18:00 to 23:00, Mon to Fri", starts(all(evening, workdays)))
        assertEquals("days that never meet", "You arrive at Home, Mon to Fri, Sat and Sun", starts(all(home, workdays, workdays.copy(days = 0b1100000))))
    }

    /** Days say which arriving counts. They don't make it start in between. */
    @Test fun oneOnCertainDays() {
        assertEquals("You arrive at Home, Mon to Fri", starts(all(home, workdays)))
        assertEquals("You leave Home, Mon to Fri", starts(all(workdays, home.copy(there = false))))
        assertEquals("Car Audio connects, Mon to Fri", starts(all(car, workdays)))
        assertEquals("You are at Home and Car Audio is connected, Mon to Fri", starts(all(home, car, workdays)))
    }

    @Test fun anyOfSeveral() {
        assertEquals("Car Audio connects, or you plug in the charger", starts(any(car, Trigger.Power())))
        assertEquals("You stop any alarm, or at 07:00", starts(any(Trigger.AlarmDismissed(), Trigger.Time(7 * 60))))
        assertEquals(
            "You arrive at Home, or from 18:00 to 23:00, Sat and Sun, or Mon to Fri",
            starts(any(home, evening.copy(days = 0b1100000), workdays)),
        )
        assertEquals("At 7:00 am, or at 9:00 am", starts(any(Trigger.Time(7 * 60), Trigger.Time(9 * 60)), is24Hour = false))
    }

    @Test fun whatIsStillToBeChosen() {
        assertEquals("You arrive at a place", starts(Trigger.Place("", "")))
        assertEquals("A device connects", starts(Trigger.Bluetooth("", "")))
        assertEquals("A network connects", starts(Trigger.Wifi("")))
        assertEquals("Nothing yet. Edit it to add a condition.", starts(all()))
        assertEquals("Connect a device, join a Wi-Fi network", does(Action.ConnectDevice("", ""), Action.JoinWifi("")))
    }

    // ── In the form ─────────────────────────────────────────────────────

    private fun row(t: Trigger) = RoutineText.row(t, labels()).let { it.title to it.detail }
    private fun row(a: Action, byTap: (Action) -> Boolean = { false }) = RoutineText.row(a, labels(byTap = byTap)).let { it.title to it.detail }

    @Test fun conditionsInTheForm() {
        val expected = mapOf(
            Trigger.Manual to ("You run it" to "With its button in Routines"),
            home to ("You are at Home" to "Within 150 m"),
            home.copy(there = false, metres = 1000) to ("You are away from Home" to "Farther than 1 km"),
            evening to ("18:00 to 23:00" to "Every day"),
            workdays to ("All day" to "Mon to Fri"),
            Trigger.Time(22 * 60, days = 0b1100000) to ("At 22:00" to "Sat and Sun"),
            Trigger.AlarmDismissed() to ("You stop an alarm" to "Any alarm"),
            Trigger.AlarmDismissed(1) to ("You stop an alarm" to "Wake up, 07:00"),
            car to ("Car Audio is connected" to "Bluetooth device"),
            car.copy(connected = false) to ("Car Audio is not connected" to "Bluetooth device"),
            office to ("Office is connected" to "Wi-Fi network"),
            Trigger.Power() to ("The charger is plugged in" to null),
            Trigger.Power(false) to ("The charger is not plugged in" to null),
        )
        assertEquals(expected, expected.mapValues { (t, _) -> row(t) })
    }

    /** They can't be saved like this. */
    @Test fun whatIsMissingIsSaidInTheForm() {
        fun missing(t: Trigger) = RoutineText.row(t, labels()).let { it.title to it.missing }
        assertEquals("Choose the place" to true, missing(Trigger.Place("", "")))
        assertEquals("Choose the device" to true, missing(Trigger.Bluetooth("", "")))
        assertEquals("Choose the network" to true, missing(Trigger.Wifi("")))
        assertEquals("You stop an alarm that is deleted" to true, missing(Trigger.AlarmDismissed(2)))
        assertEquals("You are at Home" to false, missing(home))
        fun missing(a: Action) = RoutineText.row(a, labels()).let { it.title to it.missing }
        assertEquals("Choose the device" to true, missing(Action.ConnectDevice("", "")))
        assertEquals("Choose the network" to true, missing(Action.JoinWifi("")))
        assertEquals("The alarms of a deleted group on" to true, missing(Action.AlarmGroupSwitch(2, true)))
    }

    @Test fun stepsInTheFormSayHowTheyHappen() {
        val flip = Action.ConnectDevice("00:11:22:33:44:66", "JBL Flip")
        val bySelf = mapOf(
            Action.Wifi(true, bySelf = true) to "Wi-Fi on", Action.JoinWifi("Guest") to "Join Guest", Action.Bluetooth(false) to "Bluetooth off",
            flip to "Connect JBL Flip", Action.Dnd(true) to "Do Not Disturb on", Action.Ringer(RingerMode.VIBRATE) to "Vibrate only",
            Action.MediaVolume(40) to "Media volume 40%", Action.Brightness(30) to "Brightness 30%", Action.AutoRotate(false) to "Auto-rotate off",
            Action.AlarmGroupSwitch(1, true) to "All Workdays alarms on", Action.TodayBrief to "Show today's plan", Action.OpenApp("com.music") to "Open Music",
        )
        assertEquals(bySelf.mapValues { it.value to "By itself" }, bySelf.mapValues { (a, _) -> row(a) })
        assertEquals("Wi-Fi on" to "One tap from you", row(Action.Wifi(true)) { it is Action.Wifi })
        assertEquals("Open Music" to "One tap from you", row(Action.OpenApp("com.music")) { it is Action.OpenApp })
        assertEquals("Show a message" to "Pack your bag", row(Action.Notify("Pack your bag")))
    }

    @Test fun whatGoesBack() {
        fun back(vararg steps: Action) = RoutineText.putBack(steps.toList(), labels())
        assertEquals("Volume goes back by itself, Wi-Fi with one more tap", back(Action.Wifi(true), Action.ConnectDevice("a", "JBL Flip"), Action.MediaVolume(40)))
        assertEquals("Do Not Disturb and volume go back by themselves", back(Action.Dnd(true), Action.MediaVolume(20)))
        assertEquals("Wi-Fi goes back with one more tap", back(Action.Wifi(false), Action.TodayBrief))
        assertEquals("Sound, brightness and auto-rotate go back by themselves", back(Action.Ringer(RingerMode.SILENT), Action.Brightness(10), Action.AutoRotate(true)))
        assertEquals(
            "Everything else goes back by itself, Wi-Fi with one more tap",
            back(Action.Dnd(true), Action.Ringer(RingerMode.SILENT), Action.MediaVolume(0), Action.Brightness(10), Action.Wifi(false)),
        )
        assertEquals("Everything goes back by itself", back(Action.Dnd(true), Action.Ringer(RingerMode.SILENT), Action.MediaVolume(0), Action.AlarmGroupSwitch(1, false)))
        assertEquals("JBL Flip disconnects, if this connected it", back(Action.ConnectDevice("a", "JBL Flip")))
        assertEquals("nothing to put back", null, back(Action.TodayBrief, Action.JoinWifi("Guest")))
    }

    // ── What it does ────────────────────────────────────────────────────

    @Test fun theNewSteps() {
        assertEquals("Wi-Fi on, connect JBL Flip, media volume 40%", does(Action.Wifi(true), Action.ConnectDevice("a", "JBL Flip"), Action.MediaVolume(40)))
        assertEquals("Join Guest, Bluetooth off, brightness 30%, auto-rotate on", does(Action.JoinWifi("Guest"), Action.Bluetooth(false), Action.Brightness(30), Action.AutoRotate(true)))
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

    // ── While it runs ───────────────────────────────────────────────────

    @Test fun sinceWhen() {
        val now = LocalDateTime.of(2026, 11, 11, 21, 0) // A Wednesday.
        fun since(at: LocalDateTime, is24Hour: Boolean = true) = RoutineText.since(at, now, TimeText(is24Hour, Locale.UK))
        assertEquals("Running since 18:12", since(now.withHour(18).withMinute(12)))
        assertEquals("Running since 6:12 pm", since(now.withHour(18).withMinute(12), is24Hour = false))
        assertEquals("Running since yesterday at 23:00", since(now.minusDays(1).withHour(23)))
        assertEquals("Running since Monday at 18:12", since(now.minusDays(2).withHour(18).withMinute(12)))
        assertEquals("Running since 31 October at 18:12", since(LocalDateTime.of(2026, 10, 31, 18, 12)))
    }

    @Test fun anNfcTagAndTheComputer() {
        assertEquals("You tap an NFC tag" to "Desk", row(Trigger.TagTapped("04:A2", "Desk")))
        assertEquals("You tap an NFC tag" to "Any tag that tells PLANR", row(Trigger.TagTapped()))
        assertEquals("You tap the tag Desk and the charger is plugged in", starts(all(Trigger.TagTapped("04:A2", "Desk"), Trigger.Power(true))))
        assertEquals("Lock the screen" to "On your computer, through ORBTR", row(Action.OnDevice(DeviceCommand.LOCK)))
        assertEquals("Do Not Disturb on, then on your computer, open Spotify", does(Action.Dnd(true), Action.OnDevice(DeviceCommand.OPEN_APP, "Spotify")))
        assertEquals(null, RoutineText.putBack(listOf(Action.OnDevice(DeviceCommand.LOCK)), labels()))
    }
}
