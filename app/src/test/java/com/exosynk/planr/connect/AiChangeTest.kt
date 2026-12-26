package com.exosynk.planr.connect

import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.alarm.AlarmGroup
import com.exosynk.planr.alarm.DismissChallenge
import com.exosynk.planr.alarm.VibrationPattern
import com.exosynk.planr.connect.AiChange.*
import com.exosynk.planr.data.ThemeMode
import com.exosynk.planr.data.ThemeStyle
import com.exosynk.planr.notes.Checklist
import com.exosynk.planr.notes.ChecklistItem
import com.exosynk.planr.notes.Note
import com.exosynk.planr.reminder.AlertStyle
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderCategory
import com.exosynk.planr.reminder.Repeat
import com.exosynk.planr.routine.Action
import com.exosynk.planr.routine.Routine
import com.exosynk.planr.routine.Trigger
import com.exosynk.planr.ui.theme.Hue
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

/** What a suggestion would change in PLANR, and what PLANR refuses. */
class AiChangeTest {

    private val zone = ZoneOffset.UTC
    /** A Saturday. */
    private val now = LocalDateTime.of(2026, 12, 26, 12, 0)
    private fun ms(at: String) = LocalDateTime.parse(at).toInstant(zone).toEpochMilli()

    private val errands = ReminderCategory(1, "Errands", Hue.BLUE.stored)
    private val xpenc = ReminderCategory(2, "XPENC", Hue.GREEN.stored)
    private val bank = Reminder(id = 4, title = "Call the bank", notes = "Ask for a card", dueAt = ms("2026-12-28T10:00"), categoryId = 1, createdAt = 1)
    private val bill = Reminder(id = 6, title = "Netflix auto-pay", dueAt = ms("2026-12-30T00:00"), allDay = true, categoryId = 2, externalKey = "xpenc:bill:5", createdAt = 1)
    private val milk = Reminder(id = 7, title = "Buy milk", dueAt = ms("2026-12-20T10:00"), completed = true, completedAt = 5, createdAt = 1)
    private val wake = Alarm(id = 5, label = "Wake up", hour = 7, daysMask = 0b0011111, groupId = 1)
    private val train = Alarm(id = 8, label = "Train", hour = 6, minute = 15, date = "2026-12-20", enabled = false)
    private val workdays = AlarmGroup(1, "Workdays")
    private val holidays = AlarmGroup(2, "Holidays", enabled = false)
    private val leaving = Routine.of("Leaving home", Trigger.Several(true, listOf(Trigger.Place("p1", "Home", there = false), Trigger.Time(0, days = 0b0011111, allDay = true))), listOf(Action.Wifi(false), Action.TodayBrief), id = 3, enabled = false)
    private val focus = Routine.of("Focus", Trigger.Manual, listOf(Action.Dnd(true)), undo = false, id = 9)
    private val trip = Note(id = 2, title = "Trip", body = "Pack the bag", createdAt = 1, updatedAt = 100)
    private val food = Note(id = 3, title = "Groceries", isChecklist = true, checklist = Checklist.encode(listOf(ChecklistItem("Milk", true), ChecklistItem("Eggs"))), createdAt = 1, updatedAt = 100)

    private fun world(running: Map<Long, Long> = emptyMap(), alarms: List<Alarm> = listOf(wake, train), notes: List<Note> = listOf(trip, food), routines: List<Routine> = listOf(leaving, focus)) = AiWorld(
        reminders = listOf(bank, bill, milk), lists = listOf(errands, xpenc), alarms = alarms, groups = listOf(workdays, holidays), routines = routines, running = running, notes = notes,
        style = ThemeStyle.CLASSIC, mode = ThemeMode.SYSTEM, places = listOf(PlaceNews.Place("p1", "Home")), salt = "pepper",
    )

    private fun change(action: String, payload: String, w: AiWorld = world()): AiChange = planned(PlanrAi.Suggestion("x", action, JSONObject(payload), "s"), w, now, zone)
    private fun refused(action: String, payload: String, w: AiWorld = world()): String = assertThrows("$action $payload", Refused::class.java) { change(action, payload, w) }.message!!

    private fun reminder(action: String, payload: String) = change(action, payload) as SaveReminder
    private fun alarm(action: String, payload: String, w: AiWorld = world()) = change(action, payload, w) as SaveAlarm
    private fun routine(action: String, payload: String, w: AiWorld = world()) = change(action, payload, w) as SaveRoutine
    private fun note(action: String, payload: String, w: AiWorld = world()) = change(action, payload, w) as SaveNote

    private val same = "It is like that already"

    // ── Reminders ───────────────────────────────────────────────────────

    @Test fun aReminderAtATime() {
        val c = reminder("add_reminder", """{"title":" Dentist ","dueAt":${ms("2026-12-29T09:30")},"allDay":false,"listId":1,"notes":"Bring the card"}""")
        assertNull(c.was)
        assertEquals(Reminder(title = "Dentist", notes = "Bring the card", dueAt = ms("2026-12-29T09:30"), categoryId = 1, createdAt = ms("2026-12-26T12:00")), c.new)
    }

    @Test fun aReminderForAWholeDayWithEverything() {
        val c = reminder("add_reminder", """{"title":"Water the plants","date":"2027-01-01","allDay":true,"repeat":"weekly","early":1440,"rings":true,"pinned":true,"listId":99}""")
        val r = c.new
        assertEquals(ms("2027-01-01T00:00"), r.dueAt)
        assertTrue(r.allDay && r.pinned)
        assertEquals(Repeat.WEEKLY, r.repeatRule)
        assertEquals(1440, r.earlyMinutes)
        assertEquals(AlertStyle.ALARM, r.style)
        assertNull("a list that is gone is no reason to lose it", r.categoryId)
        assertNull(c.list)
    }

    @Test fun aReminderNeedsATitleAndSaysWhen() {
        assertEquals("The reminder needs a title", refused("add_reminder", """{"title":" ","date":"2027-01-01"}"""))
        assertEquals("The reminder needs a time or a date", refused("add_reminder", """{"title":"x"}"""))
        assertEquals("tomorrow is not a date like 2026-12-24", refused("add_reminder", """{"title":"x","date":"tomorrow"}"""))
        assertNull(reminder("add_reminder", """{"title":"x","noDate":true}""").new.dueAt)
        assertEquals("Without a date it can't repeat", refused("add_reminder", """{"title":"x","noDate":true,"repeat":"daily"}"""))
        assertEquals("The year 1970 can't be right", refused("add_reminder", """{"title":"x","dueAt":1798286400}"""))
        assertEquals("The early reminder comes at most a week before", refused("add_reminder", """{"title":"x","date":"2027-01-01","early":20000}"""))
        assertEquals("\"repeat\" can be none, daily, weekdays, weekly, monthly or yearly", refused("add_reminder", """{"title":"x","date":"2027-01-01","repeat":"hourly"}"""))
        assertEquals(120, reminder("add_reminder", """{"title":"${"x".repeat(300)}","date":"2027-01-01"}""").new.title.length)
    }

    @Test fun aListByItsNameIsFoundOrMade() {
        val known = reminder("add_reminder", """{"title":"x","date":"2027-01-01","list":" errands"}""")
        assertEquals(1L, known.new.categoryId)
        assertNull(known.list)
        val new = reminder("add_reminder", """{"title":"x","date":"2027-01-01","list":"Trip"}""")
        assertNull(new.new.categoryId)
        assertEquals("with a colour that no other list has", ReminderCategory(name = "Trip", color = Hue.ORANGE.stored), new.list)
    }

    @Test fun onlyWhatIsGivenChanges() {
        assertEquals(SaveReminder(bank, bank.copy(title = "Call the new bank")), change("update_reminder", """{"id":4,"title":"Call the new bank"}"""))
        assertEquals(bank.copy(notes = ""), reminder("update_reminder", """{"id":4,"notes":""}""").new)
        assertEquals(bank.copy(categoryId = null), reminder("update_reminder", """{"id":4,"listId":null}""").new)
        assertEquals(bank.copy(dueAt = ms("2026-12-31T00:00"), allDay = true), reminder("update_reminder", """{"id":4,"date":"2026-12-31"}""").new)
        assertEquals(bank.copy(dueAt = null), reminder("update_reminder", """{"id":4,"noDate":true}""").new)
        assertEquals("That list isn't in PLANR any more", refused("update_reminder", """{"id":4,"listId":99}"""))
    }

    @Test fun withoutADateNothingRepeats() {
        val daily = bank.copy(repeat = Repeat.DAILY.name, earlyMinutes = 10)
        val w = AiWorld(reminders = listOf(daily))
        assertEquals(daily.copy(dueAt = null, repeat = Repeat.NONE.name, earlyMinutes = 0), (change("update_reminder", """{"id":4,"noDate":true}""", w) as SaveReminder).new)
    }

    @Test fun aNewTimePutsADoneOneBackOnTheList() {
        val c = reminder("update_reminder", """{"id":7,"dueAt":${ms("2026-12-27T10:00")}}""")
        assertEquals(milk.copy(dueAt = ms("2026-12-27T10:00"), completed = false, completedAt = null), c.new)
        assertTrue("another title doesn't", reminder("update_reminder", """{"id":7,"title":"Buy oat milk"}""").new.completed)
    }

    @Test fun whatCantBeChangedAboutAReminder() {
        assertEquals(same, refused("update_reminder", """{"id":4}"""))
        assertEquals(same, refused("update_reminder", """{"id":4,"title":"Call the bank"}"""))
        assertEquals("That reminder isn't in PLANR any more", refused("update_reminder", """{"id":99,"title":"x"}"""))
        assertEquals("XPENC owns that reminder; change it in XPENC", refused("update_reminder", """{"id":6,"title":"x"}"""))
        assertEquals("\"id\" is missing", refused("update_reminder", """{"title":"x"}"""))
        assertEquals("\"id\" must be a number", refused("update_reminder", """{"id":"4","title":"x"}"""))
    }

    @Test fun tickingOffAndBackAndDeleting() {
        assertEquals(TickReminder(bank, done = true), change("complete_reminder", """{"id":4}"""))
        assertEquals("XPENC's can be ticked off here too", TickReminder(bill, done = true), change("complete_reminder", """{"id":6}"""))
        assertEquals("It's already done", refused("complete_reminder", """{"id":7}"""))
        assertEquals(TickReminder(milk, done = false), change("reopen_reminder", """{"id":7}"""))
        assertEquals("It isn't done", refused("reopen_reminder", """{"id":4}"""))
        assertEquals(DeleteReminder(bank), change("delete_reminder", """{"id":4}"""))
    }

    @Test fun lists() {
        assertEquals(SaveList(null, ReminderCategory(name = "Trip", color = Hue.ORANGE.stored)), change("add_list", """{"name":"Trip"}"""))
        assertEquals(Hue.RED.stored, (change("add_list", """{"name":"Trip","colour":"red"}""") as SaveList).new.color)
        assertEquals("The list needs a name", refused("add_list", """{"colour":"red"}"""))
        assertEquals("There is already a list called Errands", refused("add_list", """{"name":"ERRANDS"}"""))
        assertEquals(SaveList(errands, errands.copy(name = "Town")), change("update_list", """{"id":1,"name":"Town"}"""))
        assertEquals("its own name isn't taken", errands.copy(name = "errands"), (change("update_list", """{"id":1,"name":"errands"}""") as SaveList).new)
        assertEquals(same, refused("update_list", """{"id":1,"colour":"blue"}"""))
        val shade = AiWorld(lists = listOf(errands.copy(color = 0xFF1A73E8.toInt())))
        assertEquals("a blue of its own is blue already", same, refused("update_list", """{"id":1,"colour":"blue"}""", shade))
        assertEquals("XPENC's dues come into that list, so it keeps its name", refused("update_list", """{"id":2,"name":"Bills"}"""))
        assertEquals(xpenc.copy(color = Hue.RED.stored), (change("update_list", """{"id":2,"colour":"red"}""") as SaveList).new)
        assertEquals(DeleteList(errands, reminders = 1), change("delete_list", """{"id":1}"""))
        assertEquals("That list isn't in PLANR any more", refused("delete_list", """{"id":9}"""))
    }

    // ── Alarms ──────────────────────────────────────────────────────────

    @Test fun anAlarmOnSomeDays() {
        val c = alarm("add_alarm", """{"name":"Wake up","time":"06:30","days":[1,2,3,4,5]}""")
        assertNull(c.was)
        assertEquals(Alarm(label = "Wake up", hour = 6, minute = 30, daysMask = 0b0011111), c.new)
    }

    @Test fun anAlarmWithEverything() {
        val c = alarm(
            "add_alarm",
            """{"time":"6:05","date":"2026-12-28","group":"holidays","snooze":15,"snoozeTimes":0,"volume":40,"sound":"none","startQuietly":false,"readAloud":true,"vibrate":false,"pattern":"waltz","stopBySums":true,"planAfter":true,"on":false}""",
        )
        assertEquals(
            Alarm(
                hour = 6, minute = 5, date = "2026-12-28", groupId = 2, snoozeMinutes = 15, snoozeRepeat = 0, volume = 40, sound = Alarm.SILENT, gradualVolume = false, readAloud = true, vibrate = false,
                vibrationPattern = VibrationPattern.WALTZ.name, dismissChallenge = DismissChallenge.MATH.name, morningBrief = true, enabled = false,
            ),
            c.new,
        )
        assertNull(c.group)
    }

    @Test fun aGroupByItsNameIsFoundOrMade() {
        assertEquals(AlarmGroup(name = "Gym"), alarm("add_alarm", """{"time":"06:30","days":[1],"group":"Gym"}""").group)
        assertEquals(1L, alarm("add_alarm", """{"time":"06:30","days":[1],"groupId":1}""").new.groupId)
        assertEquals("That alarm group isn't in PLANR any more", refused("add_alarm", """{"time":"06:30","days":[1],"groupId":9}"""))
        assertNull(alarm("update_alarm", """{"id":5,"group":null}""").new.groupId)
    }

    @Test fun anAlarmNeedsATimeThatCanCome() {
        assertEquals("The alarm needs a time", refused("add_alarm", """{"name":"Wake up"}"""))
        assertEquals("That time is over", refused("add_alarm", """{"time":"11:00","date":"2026-12-26"}"""))
        assertEquals("13:00 can still come today", "2026-12-26", alarm("add_alarm", """{"time":"13:00","date":"2026-12-26"}""").new.date)
        assertEquals("An alarm rings on days of the week or on one date, not both", refused("add_alarm", """{"time":"11:00","date":"2026-12-28","days":[1]}"""))
        assertEquals("The volume goes from 5 to 100", refused("add_alarm", """{"time":"11:00","volume":0}"""))
        assertEquals("It can snooze for up to 60 minutes", refused("add_alarm", """{"time":"11:00","snooze":90}"""))
        assertEquals("It can be snoozed up to 10 times", refused("add_alarm", """{"time":"11:00","snoozeTimes":-1}"""))
        assertEquals("Only you can choose a sound of your own, in PLANR", refused("add_alarm", """{"time":"11:00","sound":"own"}"""))
        assertEquals("Only you can choose a sound of your own, in PLANR", refused("update_alarm", """{"id":5,"sound":"own"}""", world(alarms = listOf(wake.copy(sound = Alarm.SILENT)))))
    }

    @Test fun changingAnAlarmLeavesTheRest() {
        assertEquals(SaveAlarm(wake, wake.copy(hour = 6, minute = 30)), change("update_alarm", """{"id":5,"time":"06:30"}"""))
        assertEquals(wake.copy(snoozeEnabled = false), alarm("update_alarm", """{"id":5,"snooze":0}""").new)
        assertEquals(wake.copy(daysMask = 0, date = "2026-12-31"), alarm("update_alarm", """{"id":5,"date":"2026-12-31"}""").new)
        assertEquals(wake.copy(daysMask = 0), alarm("update_alarm", """{"id":5,"days":[]}""").new)
        assertEquals(wake.copy(label = ""), alarm("update_alarm", """{"id":5,"name":""}""").new)
        assertEquals(same, refused("update_alarm", """{"id":5,"time":"07:00","days":[5,4,3,2,1]}"""))
        assertEquals("That alarm isn't in PLANR any more", refused("update_alarm", """{"id":99,"time":"06:30"}"""))
        val own = wake.copy(sound = "content://media/42")
        assertEquals("a sound of their own stays", own.copy(volume = 50), alarm("update_alarm", """{"id":5,"sound":"own","volume":50}""", world(alarms = listOf(own))).new)
    }

    @Test fun aNewTimeForgetsWhatWasSkipped() {
        val skipping = wake.copy(skippedAt = ms("2026-12-28T07:00"))
        val w = world(alarms = listOf(skipping))
        assertEquals(0L, alarm("update_alarm", """{"id":5,"time":"06:30"}""", w).new.skippedAt)
        assertEquals("the volume has nothing to do with it", skipping.skippedAt, alarm("update_alarm", """{"id":5,"volume":50}""", w).new.skippedAt)
        assertEquals(0L, alarm("update_alarm", """{"id":5,"on":false}""", w).new.skippedAt)
    }

    /** It rang last Sunday and is off since. */
    @Test fun anOldAlarmStaysOffUntilThatIsSaid() {
        assertEquals("its date is over, so the next time counts", train.copy(hour = 5, minute = 45, date = null), alarm("update_alarm", """{"id":8,"time":"05:45"}""").new)
        assertEquals(train.copy(date = null, enabled = true), alarm("update_alarm", """{"id":8,"on":true}""").new)
        val today = train.copy(hour = 18, date = "2026-12-26")
        assertEquals("That time is over", refused("update_alarm", """{"id":8,"time":"11:00"}""", world(alarms = listOf(today))))
    }

    @Test fun turningAnAlarmOnAndOff() {
        assertEquals(SwitchAlarm(wake, on = false), change("set_alarm_enabled", """{"id":5,"on":false}"""))
        assertEquals("It is on already", refused("set_alarm_enabled", """{"id":5,"on":true}"""))
        assertEquals("It is off already", refused("set_alarm_enabled", """{"id":8,"on":false}"""))
        assertEquals("\"on\" is missing", refused("set_alarm_enabled", """{"id":8}"""))
        assertEquals(DeleteAlarm(train), change("delete_alarm", """{"id":8}"""))
    }

    @Test fun skippingTheNextRing() {
        val monday = LocalDateTime.parse("2026-12-28T07:00")
        assertEquals(SkipAlarm(wake, monday, skip = true), change("skip_alarm", """{"id":5}"""))
        assertEquals(SkipAlarm(wake, monday, skip = true), change("skip_alarm", """{"id":5,"date":"2026-12-28"}"""))
        assertEquals("a day later it would be another one", "It doesn't ring next on that day", refused("skip_alarm", """{"id":5,"date":"2026-12-25"}"""))
        assertEquals("It isn't skipped", refused("skip_alarm", """{"id":5,"skip":false}"""))
        assertEquals("It rings only once. Turn it off instead.", refused("skip_alarm", """{"id":8}"""))
        val skipping = wake.copy(skippedAt = ms("2026-12-28T07:00"))
        assertEquals("It is skipped already", refused("skip_alarm", """{"id":5}""", world(alarms = listOf(skipping))))
        assertEquals(SkipAlarm(skipping, monday, skip = false), change("skip_alarm", """{"id":5,"skip":false}""", world(alarms = listOf(skipping))))
        assertEquals("It is off already", refused("skip_alarm", """{"id":5}""", world(alarms = listOf(wake.copy(enabled = false)))))
        assertEquals("Its group is off, so it doesn't ring", refused("skip_alarm", """{"id":5}""", world(alarms = listOf(wake.copy(groupId = 2)))))
    }

    @Test fun alarmGroups() {
        assertEquals(SaveGroup(null, AlarmGroup(name = "Gym")), change("add_alarm_group", """{"name":"Gym"}"""))
        assertEquals("The group needs a name", refused("add_alarm_group", """{}"""))
        assertEquals("There is already a group called Workdays", refused("add_alarm_group", """{"name":"workdays"}"""))
        assertEquals(SaveGroup(workdays, workdays.copy(name = "Office")), change("update_alarm_group", """{"id":1,"name":"Office"}"""))
        assertEquals(same, refused("update_alarm_group", """{"id":1}"""))
        assertEquals(SwitchGroup(workdays, on = false, alarms = 1), change("set_alarm_group_enabled", """{"id":1,"on":false}"""))
        assertEquals("It is off already", refused("set_alarm_group_enabled", """{"id":2,"on":false}"""))
        assertEquals(DeleteGroup(workdays, alarms = 1), change("delete_alarm_group", """{"id":1}"""))
        assertEquals("That alarm group isn't in PLANR any more", refused("delete_alarm_group", """{"id":7}"""))
    }

    // ── Routines ────────────────────────────────────────────────────────

    private val atHome = """"conditions":[{"type":"place","place":"home"}]"""
    private val quiet = """"steps":[{"type":"do_not_disturb","on":true}]"""

    @Test fun aNewRoutine() {
        val c = routine("add_routine", """{"name":" At home ",$atHome,$quiet}""")
        assertNull(c.was)
        assertEquals("At home", c.new.name)
        assertEquals(Trigger.Place("p1", "Home"), c.new.parsedTrigger)
        assertEquals(listOf(Action.Dnd(true)), c.new.parsedActions)
        assertTrue(c.new.undoOnEnd && c.new.enabled)
        val any = routine("add_routine", """{"name":"x","match":"any","conditions":[{"type":"place","place":"Home"},{"type":"charger"}],$quiet,"putBack":false,"on":false}""").new
        assertEquals(Trigger.Several(false, listOf(Trigger.Place("p1", "Home"), Trigger.Power())), any.parsedTrigger)
        assertFalse(any.undoOnEnd || any.enabled)
        assertTrue("one that is run by hand has no switch", routine("add_routine", """{"name":"x","conditions":[{"type":"by_hand"}],$quiet,"on":false}""").new.enabled)
    }

    @Test fun aRoutineThatMissesSomething() {
        assertEquals("Give it a name", refused("add_routine", """{$atHome,$quiet}"""))
        assertEquals("Add a condition: when should it run?", refused("add_routine", """{"name":"x",$quiet}"""))
        assertEquals("Add a condition: when should it run?", refused("add_routine", """{"name":"x","conditions":[],$quiet}"""))
        assertEquals("Add a step: what should happen?", refused("add_routine", """{"name":"x",$atHome}"""))
        assertEquals(
            "Two moments can't happen together. Choose Any of these, or give the time an end.",
            refused("add_routine", """{"name":"x","conditions":[{"type":"alarm_stopped"},{"type":"time","at":"07:00"}],$quiet}"""),
        )
        assertEquals("There is no place called Gym in ExoMaps", refused("add_routine", """{"name":"x","conditions":[{"type":"place","place":"Gym"}],$quiet}"""))
    }

    @Test fun changingARoutineLeavesTheRest() {
        assertEquals(leaving.copy(name = "Off to work"), routine("update_routine", """{"id":3,"name":"Off to work"}""").new)
        val steps = routine("update_routine", """{"id":3,$quiet}""").new
        assertEquals(leaving.parsedTrigger, steps.parsedTrigger)
        assertEquals(listOf(Action.Dnd(true)), steps.parsedActions)
        assertEquals("it stays off", false, steps.enabled)
        assertEquals(Trigger.Several(false, leaving.parsedTrigger.conditions), routine("update_routine", """{"id":3,"match":"any"}""").new.parsedTrigger)
        assertEquals(same, refused("update_routine", """{"id":3,"match":"all","putBack":true}"""))
        assertEquals("That routine isn't in PLANR any more", refused("update_routine", """{"id":99,"name":"x"}"""))
        assertEquals("Add a step: what should happen?", refused("update_routine", """{"id":3,"steps":[]}"""))
    }

    /** One that was run by hand had no switch, so nobody could see that it was off. */
    @Test fun aRoutineThatGetsConditionsIsSwitchedOn() {
        val hidden = focus.copy(enabled = false)
        assertTrue(routine("update_routine", """{"id":9,$atHome}""", world(routines = listOf(hidden))).new.enabled)
        assertFalse("unless that is said", routine("update_routine", """{"id":9,$atHome,"on":false}""", world(routines = listOf(hidden))).new.enabled)
    }

    @Test fun switchingAndRunningARoutine() {
        assertEquals(SwitchRoutine(leaving, on = true), change("set_routine_enabled", """{"id":3,"on":true}"""))
        assertEquals("It is off already", refused("set_routine_enabled", """{"id":3,"on":false}"""))
        assertEquals("You run it by hand, so it has no switch", refused("set_routine_enabled", """{"id":9,"on":false}"""))
        assertEquals(RunRoutine(focus), change("run_routine", """{"id":9}"""))
        assertEquals("It isn't running", refused("stop_routine", """{"id":9}"""))
        val w = world(running = mapOf(9L to 1234L))
        assertEquals("It is running already", refused("run_routine", """{"id":9}""", w))
        assertEquals(StopRoutine(focus, since = 1234L), change("stop_routine", """{"id":9}""", w))
        assertEquals(DeleteRoutine(leaving), change("delete_routine", """{"id":3}"""))
    }

    // ── Notes ───────────────────────────────────────────────────────────

    @Test fun aNewNote() {
        val at = ms("2026-12-26T12:00")
        assertEquals(SaveNote(null, Note(title = "Trip", body = "Pack\nGo", createdAt = at, updatedAt = at)), change("add_note", """{"title":"Trip","body":"Pack\nGo"}"""))
        assertEquals("a title is one line", "Trip to Goa", note("add_note", """{"title":"Trip\nto Goa"}""").new.title)
        val list = note("add_note", """{"title":"Food","items":["Milk",{"text":"Eggs","done":true},{"text":" "}]}""").new
        assertTrue(list.isChecklist)
        assertEquals(listOf(ChecklistItem("Milk"), ChecklistItem("Eggs", true)), list.items)
        assertEquals("The note needs a title", refused("add_note", """{"body":"x"}"""))
        assertEquals("A note has text or a checklist, not both", refused("add_note", """{"title":"x","body":"x","items":["x"]}"""))
        assertEquals("200 items are the most", refused("add_note", """{"title":"x","items":[${List(201) { "\"x\"" }.joinToString()}]}"""))
        assertEquals("An item is not what PLANR expects", refused("add_note", """{"title":"x","items":[5]}"""))
    }

    @Test fun changingANote() {
        val at = ms("2026-12-26T12:00")
        assertEquals(trip.copy(title = "Big trip", updatedAt = at), note("update_note", """{"id":2,"title":"Big trip"}""").new)
        assertEquals(trip.copy(body = "New", updatedAt = at), note("update_note", """{"id":2,"body":"New"}""").new)
        val list = note("update_note", """{"id":2,"items":["Bag"]}""").new
        assertEquals("text gives way to a checklist", trip.copy(body = "", isChecklist = true, checklist = Checklist.encode(listOf(ChecklistItem("Bag"))), updatedAt = at), list)
        assertEquals(food.copy(body = "All bought", isChecklist = false, checklist = "", updatedAt = at), note("update_note", """{"id":3,"body":"All bought"}""").new)
        assertEquals(same, refused("update_note", """{"id":2,"body":"Pack the bag"}"""))
        assertEquals("Nothing would be left in it. Delete the note instead.", refused("update_note", """{"id":2,"title":"","body":""}"""))
        assertEquals("That note isn't in PLANR any more", refused("update_note", """{"id":99,"body":"x"}"""))
    }

    /** An AI app that read an older or shorter one would wipe out the rest. */
    @Test fun nobodysWordsAreLost() {
        assertEquals("The note was changed after the AI app read it", refused("update_note", """{"id":2,"body":"New","updatedAt":99}"""))
        assertEquals("New", note("update_note", """{"id":2,"body":"New","updatedAt":100}""").new.body)
        assertEquals("the title has nothing to do with it", "New", note("update_note", """{"id":2,"title":"New","updatedAt":99}""").new.title)
        val long = world(notes = listOf(trip.copy(body = "x".repeat(5_000))))
        assertEquals("AI apps see only the beginning of this note, so they can only add to it", refused("update_note", """{"id":2,"body":"New"}""", long))
        assertTrue(note("append_note", """{"id":2,"text":"New"}""", long).new.body.endsWith("x\nNew"))
    }

    @Test fun addingToANote() {
        val at = ms("2026-12-26T12:00")
        assertEquals(SaveNote(trip, trip.copy(body = "Pack the bag\nBuy a map", updatedAt = at), added = "Buy a map"), change("append_note", """{"id":2,"text":"Buy a map"}"""))
        assertEquals("Pack the bag\nMap\n☑ Tent", note("append_note", """{"id":2,"items":["Map",{"text":"Tent","done":true}]}""").new.body)
        val more = note("append_note", """{"id":3,"text":"Bread\n\n- Butter"}""")
        assertEquals(listOf("Milk", "Eggs", "Bread", "Butter"), more.new.items.map { it.text })
        assertEquals("Bread\nButter", more.added)
        assertEquals("Nothing to add", refused("append_note", """{"id":2,"text":" "}"""))
        val full = world(notes = listOf(trip.copy(body = "x".repeat(19_990))))
        assertEquals("The note would be too long", refused("append_note", """{"id":2,"text":"${"y".repeat(20)}"}""", full))
    }

    @Test fun pinningArchivingAndDeletingANote() {
        assertEquals(PinNote(trip, on = true), change("pin_note", """{"id":2,"on":true}"""))
        assertEquals(same, refused("pin_note", """{"id":2,"on":false}"""))
        assertEquals(ArchiveNote(trip, on = true), change("archive_note", """{"id":2,"on":true}"""))
        assertEquals(same, refused("archive_note", """{"id":2,"on":false}"""))
        assertEquals(DeleteNote(food), change("delete_note", """{"id":3}"""))
    }

    // ── The rest ────────────────────────────────────────────────────────

    @Test fun theLook() {
        assertEquals(SetLook(ThemeStyle.NOIR, ThemeMode.SYSTEM), change("set_look", """{"theme":"noir"}"""))
        assertEquals(SetLook(ThemeStyle.CLASSIC, ThemeMode.DARK), change("set_look", """{"mode":"dark"}"""))
        assertEquals("It looks like that already", refused("set_look", """{"theme":"classic","mode":"auto"}"""))
        assertEquals("\"theme\" can be classic, noir or glass", refused("set_look", """{"theme":"pink"}"""))
    }

    @Test fun whatAnotherPlanrCanDo() {
        assertEquals("PLANR can't do this one yet", refused("order_pizza", """{"id":1}"""))
    }

    @Test fun everyActionIsPlanned() {
        AiAction.entries.forEach { a -> assertFalse(a.id, "yet" in runCatching { change(a.id, "{}") }.exceptionOrNull()!!.message!!) }
    }

    @Test fun theYearsAreNotTheAiAppsToInvent() {
        assertEquals("The year 9999 can't be right", refused("add_reminder", """{"title":"x","date":"9999-01-01"}"""))
        assertEquals("The year 2300 can't be right", refused("add_alarm", """{"time":"07:00","date":"${LocalDate.of(2300, 1, 1)}"}"""))
    }
}
