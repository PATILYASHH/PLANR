package com.exosynk.planr.connect

import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.alarm.AlarmGroup
import com.exosynk.planr.connect.PlanrAi.Suggestion
import com.exosynk.planr.data.ThemeMode
import com.exosynk.planr.data.ThemeStyle
import com.exosynk.planr.notes.Checklist
import com.exosynk.planr.notes.ChecklistItem
import com.exosynk.planr.notes.Note
import com.exosynk.planr.phone.PairedDevices.Kind
import com.exosynk.planr.phone.PairedDevices.Paired
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderCategory
import com.exosynk.planr.routine.Action
import com.exosynk.planr.routine.RingerMode
import com.exosynk.planr.routine.Routine
import com.exosynk.planr.routine.Trigger
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.Hue
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Locale

/** What a suggestion would do, in words, before it is accepted. */
class SuggestionTextTest {

    private val zone = ZoneOffset.UTC
    /** A Friday. */
    private val now = LocalDateTime.of(2026, 12, 25, 9, 41)
    private val t = TimeText(is24Hour = true, Locale.UK)
    private fun ms(at: LocalDateTime) = at.toInstant(zone).toEpochMilli()
    private val tomorrowAtTen = ms(now.toLocalDate().plusDays(1).atTime(10, 0))

    private val cake = Reminder(id = 8, title = "Buy a cake", notes = "From the baker", dueAt = tomorrowAtTen, categoryId = 3)
    private val wake = Alarm(id = 5, label = "Wake up", hour = 7, daysMask = 0b0011111, groupId = 1)
    private val train = Alarm(id = 6, label = "Train", hour = 6, enabled = false)
    private val inTheCar = Routine.of("In the car", Trigger.Bluetooth("00:11:22:33:44:55", "Car Audio"), listOf(Action.MediaVolume(80)), id = 2, enabled = false)
    private val evening = Routine.of("Evening", Trigger.Several(true, listOf(Trigger.Place("p1", "Home"), Trigger.Time(20 * 60, 23 * 60))), listOf(Action.Dnd(true), Action.Brightness(30)), id = 4)
    private val world = AiWorld(
        reminders = listOf(cake), lists = listOf(ReminderCategory(id = 3, name = "Home", color = Hue.BLUE.stored)), alarms = listOf(wake, train), groups = listOf(AlarmGroup(1, "Workdays"), AlarmGroup(2, "Gym", enabled = false)),
        routines = listOf(inTheCar, evening), running = mapOf(4L to ms(now.minusHours(2))),
        notes = listOf(Note(id = 1, title = "Trip", body = "Pack the bag"), Note(id = 2, title = "Groceries", isChecklist = true, checklist = Checklist.encode(listOf(ChecklistItem("Milk", true), ChecklistItem("Eggs"))))),
        places = listOf(PlaceNews.Place("p1", "Home"), PlaceNews.Place("p2", "Office")), devices = listOf(Paired("00:11:22:33:44:55", "Car Audio", Kind.CAR, connected = false, plays = true)),
    )

    private fun said(action: String, payload: String, summary: String = "Something", w: AiWorld = world, done: Boolean = false, needs: (Routine) -> List<String> = { emptyList() }): SuggestionText =
        suggestionText(Suggestion("1", action, JSONObject(payload), summary), w, t, now, zone, done, needs)

    /** "When: You leave Home". What is new stands between stars. */
    private fun Said.plain(): String = (label?.let { "$it: " } ?: "") + (new?.let { text.replaceRange(it, "*${text.substring(it)}*") } ?: text)

    private fun check(kind: String, title: String, vararg lines: String, of: SuggestionText) {
        assertEquals((listOf(kind, title) + lines).joinToString("\n"), (listOf(of.kind, of.title) + of.lines.map { it.plain() }).joinToString("\n"))
        assertNull(of.problem)
    }

    // ── Reminders ───────────────────────────────────────────────────────

    @Test fun aNewReminder() {
        val s = said("add_reminder", """{"title":"Buy a cake","dueAt":$tomorrowAtTen,"listId":3}""")
        check("New reminder", "Buy a cake", "Tomorrow at 10:00, in Home", of = s)
        assertEquals(Glyph.REMINDER to Hue.BLUE, s.icon to s.hue)
        check("New reminder", "Dentist", "Friday 1 January 2027, all day", "Bring the form", of = said("add_reminder", """{"title":"Dentist","date":"2027-01-01","notes":"Bring the form"}"""))
        check(
            "New reminder", "Water the plants", "Tomorrow, all day, weekly, with alarm, in the new list Garden", "Also remind me: 1 day before", "Pin to top: on",
            of = said("add_reminder", """{"title":"Water the plants","date":"2026-12-26","repeat":"weekly","rings":true,"early":1440,"pinned":true,"list":"Garden"}"""),
        )
        check("New reminder", "Read", "Any time", of = said("add_reminder", """{"title":"Read","noDate":true}"""))
    }

    @Test fun aChangeNamesOnlyWhatChanges() {
        check(
            "Change a reminder", "Buy a cake", "New title: *Buy two cakes*", "Tomorrow at 10:00 becomes *today at 17:00*",
            of = said("update_reminder", """{"id":8,"title":"Buy two cakes","dueAt":${ms(now.toLocalDate().atTime(17, 0))}}"""),
        )
        check("Change a reminder", "Buy a cake", "New details: *12 candles*", of = said("update_reminder", """{"id":8,"notes":"12 candles"}"""))
        check("Change a reminder", "Buy a cake", "Removes its details", of = said("update_reminder", """{"id":8,"notes":""}"""))
        check("Change a reminder", "Buy a cake", "Tomorrow at 10:00 becomes *any time*", "List: *No list*", of = said("update_reminder", """{"id":8,"noDate":true,"list":null}"""))
        check("Change a reminder", "Buy a cake", "Repeat: *Every month*", "Alert: *Alarm*", "Also remind me: *10 min before*", of = said("update_reminder", """{"id":8,"repeat":"monthly","rings":true,"early":10}"""))
    }

    @Test fun doneAndNotDoneAndDeleted() {
        val s = said("complete_reminder", """{"id":8}""")
        check("Mark as done", "Buy a cake", "Tomorrow at 10:00, in Home", of = s)
        assertEquals(Glyph.CHECK to Hue.GREEN, s.icon to s.hue)
        val w = AiWorld(reminders = listOf(cake.copy(completed = true, completedAt = ms(now))))
        check("Mark as not done", "Buy a cake", "Tomorrow at 10:00", of = said("reopen_reminder", """{"id":8}""", w = w))
        val gone = said("delete_reminder", """{"id":8}""")
        check("Delete a reminder", "Buy a cake", "Tomorrow at 10:00, in Home", of = gone)
        assertEquals(Glyph.DELETE to Hue.RED, gone.icon to gone.hue)
    }

    @Test fun lists() {
        val s = said("add_list", """{"name":"Garden","colour":"green"}""")
        check("New list", "Garden", "Colour: Green", of = s)
        assertEquals(Glyph.LIST to Hue.GREEN, s.icon to s.hue)
        check("Change a list", "Home", "New name: *Flat*", "Colour: *Red*", of = said("update_list", """{"id":3,"name":"Flat","colour":"red"}"""))
        check("Delete a list", "Home", "Its reminder stays, without a list.", of = said("delete_list", """{"id":3}"""))
    }

    // ── Alarms ──────────────────────────────────────────────────────────

    @Test fun aNewAlarm() {
        val s = said("add_alarm", """{"name":"Early","time":"06:30","days":[1,2,3,4,5]}""")
        check("New alarm", "Early", "06:30, Mon to Fri", of = s)
        assertEquals(Glyph.ALARM to Hue.BLUE, s.icon to s.hue)
        check("New alarm", "Alarm", "Tomorrow at 06:30", of = said("add_alarm", """{"time":"06:30"}"""))
        check(
            "New alarm", "Alarm", "06:30, every day, in the new group Gym class", "Sound: None", "Vibrate: off", "Snooze: off", "To stop it: Solve 3 sums", "Show today's plan after: on",
            "This alarm makes no sound and doesn't vibrate.", "It stays off until you turn it on",
            of = said("add_alarm", """{"time":"06:30","days":[1,2,3,4,5,6,7],"group":"Gym class","sound":"none","vibrate":false,"snooze":0,"stopBySums":true,"planAfter":true,"on":false}"""),
        )
        check("New alarm", "Alarm", "06:30, Mon, in Gym", "The group Gym is off, so this alarm won't ring.", of = said("add_alarm", """{"time":"06:30","days":[1],"group":"gym"}"""))
    }

    @Test fun anotherTime() {
        val s = said("update_alarm", """{"id":5,"time":"06:30"}""")
        check("Change an alarm", "Wake up", "07:00 becomes *06:30*, Mon to Fri", of = s)
        assertEquals(Glyph.ALARM to Hue.BLUE, s.icon to s.hue)
        check("Change an alarm", "Wake up", "07:00, Mon to Fri becomes *07:00, every day*", of = said("update_alarm", """{"id":5,"days":[1,2,3,4,5,6,7]}"""))
        check("Change an alarm", "Wake up", "07:00, Mon to Fri becomes *Monday at 08:00*", of = said("update_alarm", """{"id":5,"time":"08:00","date":"2026-12-28"}"""))
    }

    @Test fun otherSettingsOfAnAlarm() {
        check(
            "Change an alarm", "Wake up", "New name: *Up*", "Sound: *None*", "Volume: *40%*", "Start quietly: *off*", "Say the time and name: *on*", "Vibration pattern: *Waltz*", "Snooze: *10 minutes, once*", "Group: *No group*",
            of = said("update_alarm", """{"id":5,"name":"Up","sound":"none","volume":40,"startQuietly":false,"readAloud":true,"pattern":"waltz","snooze":10,"snoozeTimes":1,"group":null}"""),
        )
        check("Change an alarm", "Train", "Volume: *40%*", "It is off, and stays off", of = said("update_alarm", """{"id":6,"volume":40}"""))
        check("Change an alarm", "Train", "06:00, once becomes *tomorrow at 05:45*", "Turns it on", of = said("update_alarm", """{"id":6,"time":"05:45","on":true}"""))
        check("Change an alarm", "Train", "Tomorrow at 06:00", "Volume: *40%*", "Turns it on", of = said("update_alarm", """{"id":6,"volume":40,"on":true}"""))
    }

    @Test fun turningAnAlarmOnOrOffAndSkipping() {
        check("Turn off an alarm", "Wake up", "07:00, Mon to Fri", "It is on at the moment", of = said("set_alarm_enabled", """{"id":5,"on":false}"""))
        check("Turn on an alarm", "Train", "06:00, once", "It is off at the moment", of = said("set_alarm_enabled", """{"id":6,"on":true}"""))
        check("Skip an alarm once", "Wake up", "Skips Monday at 07:00, only this once", of = said("skip_alarm", """{"id":5}"""))
        val skipping = AiWorld(alarms = listOf(wake.copy(skippedAt = ms(LocalDateTime.of(2026, 12, 28, 7, 0)))))
        check("Don't skip an alarm", "Wake up", "Rings Monday at 07:00 after all", of = said("skip_alarm", """{"id":5,"skip":false}""", w = skipping))
        check("Delete an alarm", "Wake up", "07:00, Mon to Fri, in Workdays", of = said("delete_alarm", """{"id":5}"""))
    }

    @Test fun alarmGroups() {
        check("New alarm group", "Holidays", "One switch turns all alarms of a group on or off.", of = said("add_alarm_group", """{"name":"Holidays"}"""))
        check("Change an alarm group", "Workdays", "New name: *Office days*", of = said("update_alarm_group", """{"id":1,"name":"Office days"}"""))
        check("Turn off an alarm group", "Workdays", "1 alarm is in it", "It is on at the moment", of = said("set_alarm_group_enabled", """{"id":1,"on":false}"""))
        check("Turn on an alarm group", "Gym", "No alarms are in it", "It is off at the moment", of = said("set_alarm_group_enabled", """{"id":2,"on":true}"""))
        check("Delete an alarm group", "Workdays", "Its alarm stays, without a group.", of = said("delete_alarm_group", """{"id":1}"""))
    }

    // ── Routines ────────────────────────────────────────────────────────

    @Test fun aNewRoutine() {
        val s = said(
            "add_routine",
            """{"name":"Leaving home","conditions":[{"type":"place","place":"home","there":false},{"type":"days","days":[1,2,3,4,5]}],"steps":[{"type":"wifi","on":false},{"type":"sound","mode":"on"},{"type":"todays_plan"}]}""",
        )
        check("New routine", "Leaving home", "When: You leave Home, Mon to Fri", "Then: Wi-Fi off, sound on, then show today's plan", of = s)
        assertEquals(Glyph.LEAVE to Hue.ORANGE, s.icon to s.hue)
    }

    @Test fun whatARoutineStillNeedsAndLeaves() {
        val s = said(
            "add_routine", """{"name":"Work","conditions":[{"type":"place","place":"office"}],"steps":[{"type":"join_wifi","network":"Office"},{"type":"do_not_disturb","on":true}],"putBack":false,"on":false}""",
            needs = { listOf("Needs the password of Office", "Not allowed yet: Do Not Disturb") },
        )
        check(
            "New routine", "Work", "When: You arrive at Office", "Then: Join Office, Do Not Disturb on", "When it ends, everything stays as the routine left it", "It stays off until you turn it on",
            "Needs the password of Office", "Not allowed yet: Do Not Disturb", of = s,
        )
        assertEquals(listOf(false, false, false, false, true, true), s.lines.map { it.warns })
        check(
            "New routine", "Plugged in", "When: 21:00, every day", "Then: Do Not Disturb on",
            of = said("add_routine", """{"name":"Plugged in","conditions":[{"type":"time","at":"21:00"}],"steps":[{"type":"do_not_disturb","on":true}],"putBack":false}"""),
        )
    }

    @Test fun aChangedRoutineSaysWhatWasThereBefore() {
        check(
            "Change a routine", "Evening", "New name: *Night*", "When: *You arrive at Home*", "Before: You are at Home, 20:00 to 23:00", "Turns it off",
            of = said("update_routine", """{"id":4,"name":"Night","conditions":[{"type":"place","place":"Home"}],"on":false}"""),
        )
        check(
            "Change a routine", "Evening", "Then: *Sound off*", "Before: Do Not Disturb on, brightness 30%", "Put everything back: *off*",
            of = said("update_routine", """{"id":4,"steps":[{"type":"sound","mode":"off"}],"putBack":false}"""),
        )
    }

    @Test fun switchingAndRunningARoutine() {
        val s = said("set_routine_enabled", """{"id":2,"on":true}""")
        check("Turn on a routine", "In the car", "It is off at the moment", of = s)
        assertEquals(Glyph.CAR to Hue.BLUE, s.icon to s.hue)
        check("Turn off a routine", "Evening", "It is on at the moment", of = said("set_routine_enabled", """{"id":4,"on":false}"""))
        check("Run a routine now", "In the car", "Then: Media volume 80%", of = said("run_routine", """{"id":2}"""))
        check("Stop a routine", "Evening", "Running since 07:41", "Puts everything back", of = said("stop_routine", """{"id":4}"""))
        val leaves = AiWorld(routines = listOf(evening.copy(undoOnEnd = false)), running = mapOf(4L to ms(now.minusHours(2))))
        check("Stop a routine", "Evening", "Running since 07:41", of = said("stop_routine", """{"id":4}""", w = leaves))
        check("Delete a routine", "In the car", "When: Car Audio connects", "Then: Media volume 80%", of = said("delete_routine", """{"id":2}"""))
    }

    @Test fun aStepWithSoundModes() {
        assertEquals("Sound off", com.exosynk.planr.routine.RoutineText.actions(listOf(Action.Ringer(RingerMode.SILENT)), world.labels(t)))
    }

    // ── Notes and the look ──────────────────────────────────────────────

    @Test fun notes() {
        val s = said("add_note", """{"title":"Questions for the dentist","body":"Ask about the tooth"}""")
        check("New note", "Questions for the dentist", "Ask about the tooth", of = s)
        assertEquals(Glyph.NOTE to Hue.PURPLE, s.icon to s.hue)
        assertEquals("a long one is only started", 281, said("add_note", JSONObject().put("title", "Long").put("body", "x".repeat(5000)).toString()).lines.single().text.length)
        check("New note", "Food", "☐ Milk\n☑ Eggs", of = said("add_note", """{"title":"Food","items":["Milk",{"text":"Eggs","done":true}]}"""))
        check("New note", "Empty", of = said("add_note", """{"title":"Empty"}"""))
        check("Change a note", "Trip", "New title: *Rome*", "New: *Pack\nGo*", "Before: Pack the bag", of = said("update_note", """{"id":1,"title":"Rome","body":"Pack\nGo"}"""))
        check("Change a note", "Groceries", "New: *☐ Bread*", "Before: ☑ Milk\n☐ Eggs", of = said("update_note", """{"id":2,"items":["Bread"]}"""))
        check("Change a note", "Trip", "Removes its text", of = said("update_note", """{"id":1,"body":""}"""))
        check("Add to a note", "Trip", "*Buy a map*", of = said("append_note", """{"id":1,"text":"Buy a map"}"""))
        check("Pin a note to the top", "Trip", "Pack the bag", of = said("pin_note", """{"id":1,"on":true}"""))
        check("Archive a note", "Groceries", "☑ Milk\n☐ Eggs", of = said("archive_note", """{"id":2,"on":true}"""))
        check("Delete a note", "Trip", "Pack the bag", of = said("delete_note", """{"id":1}"""))
    }

    @Test fun theLook() {
        val s = said("set_look", """{"theme":"noir","mode":"dark"}""", w = AiWorld(style = ThemeStyle.CLASSIC, mode = ThemeMode.SYSTEM))
        check("Change the look", "Noir, dark", "It is Classic, auto at the moment", of = s)
        check("Change the look", "Glass", "It is Classic, auto at the moment", of = said("set_look", """{"theme":"glass"}"""))
    }

    // ── What can't be done ──────────────────────────────────────────────

    @Test fun saysWhyItCantBeAccepted() {
        val gone = said("complete_reminder", """{"id":99}""", summary = "Mark \"Post\" as done")
        assertEquals("Mark as done" to "Mark \"Post\" as done", gone.kind to gone.title)
        assertEquals("That reminder isn't in PLANR any more", gone.problem)
        val unknown = said("delete_all", "{}", summary = "Delete everything")
        assertEquals("Something else" to "Delete everything", unknown.kind to unknown.title)
        assertEquals("PLANR can't do this one yet", unknown.problem)
        AiAction.entries.forEach { a ->
            val s = said(a.id, "{}")
            assertEquals(a.id, "Something", s.title)
            assertTrue(a.id, s.kind.isNotBlank() && s.problem != null)
        }
    }

    // ── What happened without asking ────────────────────────────────────

    @Test fun toldAfterwards() {
        fun news(action: String, payload: String) = said(action, payload, done = true).run { "$told | ${news()}" }
        assertEquals("added an alarm | Early, 06:30, Mon to Fri", news("add_alarm", """{"name":"Early","time":"06:30","days":[1,2,3,4,5]}"""))
        assertEquals("changed an alarm | Wake up, 07:00 became 06:30, Mon to Fri", news("update_alarm", """{"id":5,"time":"06:30"}"""))
        assertEquals("turned off an alarm | Wake up, 07:00, Mon to Fri", news("set_alarm_enabled", """{"id":5,"on":false}"""))
        assertEquals("turned on a routine | In the car", news("set_routine_enabled", """{"id":2,"on":true}"""))
        assertEquals("ran a routine | In the car. Then: Media volume 80%", news("run_routine", """{"id":2}"""))
        assertEquals("ticked off a reminder | Buy a cake", news("complete_reminder", """{"id":8}"""))
        assertEquals("added to a note | Trip. Buy a map", news("append_note", """{"id":1,"text":"Buy a map"}"""))
        assertEquals("added a routine | Work. When: You arrive at Office. Then: Sound off", news("add_routine", """{"name":"Work","conditions":[{"type":"place","place":"office"}],"steps":[{"type":"sound","mode":"off"}]}"""))
    }

    @Test fun answeredInAWord() {
        fun did(action: String, payload: String) = said(action, payload).did
        assertEquals("Added", did("add_note", """{"title":"x"}"""))
        assertEquals("Changed", did("update_alarm", """{"id":5,"time":"06:30"}"""))
        assertEquals("Done", did("complete_reminder", """{"id":8}"""))
        assertEquals("Turned on", did("set_routine_enabled", """{"id":2,"on":true}"""))
        assertEquals("Turned off", did("set_alarm_enabled", """{"id":5,"on":false}"""))
        assertEquals("Skipped once", did("skip_alarm", """{"id":5}"""))
        assertEquals("Deleted", did("delete_note", """{"id":1}"""))
        assertEquals("Running", did("run_routine", """{"id":2}"""))
        assertEquals("Stopped", did("stop_routine", """{"id":4}"""))
        assertFalse(AiAction.entries.isEmpty())
    }
}
