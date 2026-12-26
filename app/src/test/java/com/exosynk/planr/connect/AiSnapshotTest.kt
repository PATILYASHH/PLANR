package com.exosynk.planr.connect

import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.alarm.AlarmGroup
import com.exosynk.planr.alarm.DismissChallenge
import com.exosynk.planr.data.ThemeMode
import com.exosynk.planr.data.ThemeStyle
import com.exosynk.planr.notes.Checklist
import com.exosynk.planr.notes.ChecklistItem
import com.exosynk.planr.notes.Note
import com.exosynk.planr.phone.PairedDevices.Kind
import com.exosynk.planr.phone.PairedDevices.Paired
import com.exosynk.planr.phone.Radio
import com.exosynk.planr.reminder.AlertStyle
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderCategory
import com.exosynk.planr.reminder.Repeat
import com.exosynk.planr.routine.Action
import com.exosynk.planr.routine.DeviceCommand
import com.exosynk.planr.routine.Orbtr
import com.exosynk.planr.routine.Routine
import com.exosynk.planr.routine.Trigger
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.ui.theme.Hue
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

/** What AI apps can read about PLANR. */
class AiSnapshotTest {

    private val zone = ZoneOffset.UTC
    /** A Saturday. */
    private val now = LocalDateTime.of(2026, 12, 26, 12, 0)
    private val t = TimeText(is24Hour = true, Locale.UK)
    private val all = AiChoices(reminders = true, alarms = true, names = true)

    private val leaving = Routine.of(
        "Off to work", Trigger.Several(true, listOf(Trigger.Place("p1", "Home", there = false), Trigger.Time(0, days = 0b0011111, allDay = true))),
        listOf(Action.Wifi(false), Action.ConnectDevice("00:11:22:33:44:55", "Car Audio"), Action.JoinWifi("Office"), Action.TodayBrief), id = 3,
    )
    private val focus = Routine.of("Focus", Trigger.Manual, listOf(Action.Dnd(true)), undo = false, id = 4)
    private val desk = Routine.of(
        "Start work", Trigger.TagTapped("04:A2", "Oak desk"),
        listOf(Action.OnDevice(DeviceCommand.OPEN_LINK, "https://intra.example/me"), Action.OnDevice(DeviceCommand.OPEN_APP, "Payroll"), Action.OnDevice(DeviceCommand.MUTE)), id = 6,
    )
    private val world = AiWorld(
        reminders = listOf(
            Reminder(id = 4, title = "Call the bank", dueAt = 5L, categoryId = 1, createdAt = 0),
            Reminder(id = 5, title = "Water the plants", notes = "All of them", dueAt = 9L, allDay = true, repeat = Repeat.WEEKLY.name, earlyMinutes = 60, alertStyle = AlertStyle.ALARM.name, pinned = true, createdAt = 0),
        ),
        lists = listOf(ReminderCategory(1, "Errands", Hue.ORANGE.stored)),
        alarms = listOf(
            Alarm(id = 5, label = "Wake up", hour = 7, daysMask = 0b0011111, groupId = 1, snoozeMinutes = 10, dismissChallenge = DismissChallenge.MATH.name, skippedAt = LocalDateTime.of(2026, 12, 28, 7, 0).toInstant(zone).toEpochMilli()),
            Alarm(id = 6, hour = 6, minute = 15, date = "2027-01-08", enabled = false, sound = Alarm.SILENT, snoozeEnabled = false, vibrate = false),
        ),
        groups = listOf(AlarmGroup(1, "Workdays")), routines = listOf(leaving, focus), running = mapOf(4L to 1L),
        notes = listOf(
            Note(id = 2, title = "Trip", body = "Pack the bag", createdAt = 1, updatedAt = 9),
            Note(id = 3, title = "Groceries", isChecklist = true, checklist = Checklist.encode(listOf(ChecklistItem("Milk", true), ChecklistItem("Eggs"))), pinned = true, createdAt = 1, updatedAt = 8),
            Note(id = 9, title = "Put away", body = "Old secret", archived = true),
        ),
        style = ThemeStyle.NOIR, mode = ThemeMode.DARK,
        places = listOf(PlaceNews.Place("p1", "Home"), PlaceNews.Place("p2", "Gym")),
        devices = listOf(Paired("00:11:22:33:44:55", "Car Audio", Kind.CAR, connected = false, plays = true), Paired("00:11:22:33:44:66", "Watch 5", Kind.WATCH, connected = true, plays = false)),
        tags = { listOf(Orbtr.Tag("04:A2", "Oak desk", null), Orbtr.Tag("04:B7", null, null)) },
        salt = "pepper", bySelf = { it == Radio.BLUETOOTH },
    )

    private fun build(w: AiWorld = world, c: AiChoices = all, needs: (Routine, Boolean) -> List<String> = { _, _ -> emptyList() }) = AiSnapshot.build(w, c, t, now, zone, needs)
    private fun JSONObject.at(list: String, i: Int): JSONObject = getJSONArray(list).getJSONObject(i)

    /** The same whatever the order of the keys. */
    private fun plain(x: Any?): Any? = when (x) {
        is JSONObject -> x.keys().asSequence().associateWith { plain(x.get(it)) }
        is JSONArray -> (0 until x.length()).map { plain(x.get(it)) }
        is Number -> x.toLong()
        else -> x
    }
    private fun assertSame(expected: String, actual: JSONObject) = assertEquals(plain(JSONObject(expected)), plain(actual))

    @Test fun aConectrThatIsOlderFindsWhatItKnows() {
        val s = build()
        assertEquals("planr-ai", s.getString("format"))
        assertEquals(1, s.getInt("version"))
        assertEquals(now.toInstant(zone).toEpochMilli(), s.getLong("updatedAt"))
        assertSame("""{"id":1,"name":"Errands","colour":"orange"}""", s.at("lists", 0))
        assertSame("""{"id":4,"title":"Call the bank","notes":null,"dueAt":5,"due":"1970-01-01T00:00Z","allDay":false,"listId":1,"completed":false,"repeat":"none"}""", s.at("reminders", 0))
        assertSame("""{"id":2,"title":"Trip","body":"Pack the bag","updatedAt":9}""", s.at("notes", 0))
    }

    @Test fun aReminderSaysMoreOnlyWhenThereIsMore() {
        assertSame(
            """{"id":5,"title":"Water the plants","notes":"All of them","dueAt":9,"due":"1970-01-01","allDay":true,"listId":null,"completed":false,"repeat":"weekly","early":60,"rings":true,"pinned":true}""",
            build().at("reminders", 1),
        )
    }

    /** In India the first of January begins while it is still December in London. An AI app that counts from there would be a day off. */
    @Test fun aReminderIsDueByThePhonesOwnClock() {
        val india = ZoneId.of("Asia/Kolkata")
        fun at(day: Int, hour: Int) = LocalDateTime.of(2027, 1, day, hour, 0).atZone(india).toInstant().toEpochMilli()
        val s = AiSnapshot.build(
            AiWorld(reminders = listOf(Reminder(id = 1, title = "Rent", dueAt = at(1, 0), allDay = true), Reminder(id = 2, title = "Call", dueAt = at(2, 10)), Reminder(id = 3, title = "Someday"))),
            all, t, now, india,
        ) { _, _ -> emptyList() }
        assertEquals("2027-01-01", s.at("reminders", 0).getString("due"))
        assertEquals("2027-01-02T10:00+05:30", s.at("reminders", 1).getString("due"))
        assertFalse(s.at("reminders", 2).has("due"))
    }

    /** It can only be changed there, so an AI app shouldn't suggest it here. */
    @Test fun aDueOfXpencSaysThatItIsOne() {
        val s = build(AiWorld(reminders = listOf(Reminder(id = 1, title = "Rent", externalKey = "xpenc:bill:7"), Reminder(id = 2, title = "Milk"))))
        assertTrue(s.at("reminders", 0).getBoolean("xpenc"))
        assertFalse(s.at("reminders", 1).has("xpenc"))
    }

    @Test fun anAlarmWithEverythingThatCanBeSet() {
        assertSame(
            """{"id":5,"name":"Wake up","time":"07:00","days":[1,2,3,4,5],"on":true,"groupId":1,"next":"2026-12-29T07:00","skips":"2026-12-28T07:00","snooze":10,"snoozeTimes":3,
                "volume":70,"sound":"phone","startQuietly":true,"readAloud":false,"vibrate":true,"pattern":"basic","stopBySums":true,"planAfter":false}""",
            build().at("alarms", 0),
        )
        assertSame(
            """{"id":6,"name":"","time":"06:15","date":"2027-01-08","on":false,"snooze":0,"snoozeTimes":3,"volume":70,"sound":"none","startQuietly":true,"readAloud":false,"vibrate":false,"pattern":"basic","stopBySums":false,"planAfter":false}""",
            build().at("alarms", 1),
        )
        assertSame("""{"id":1,"name":"Workdays","on":true}""", build().at("alarmGroups", 0))
        val off = build(AiWorld(alarms = world.alarms, groups = listOf(AlarmGroup(1, "Workdays", enabled = false))))
        assertFalse("its group is off", off.at("alarms", 0).has("next"))
    }

    @Test fun aSoundOfTheirOwnIsOnlySaidToBeOne() {
        val s = build(AiWorld(alarms = listOf(Alarm(id = 1, sound = "content://media/42"))))
        assertEquals("own", s.at("alarms", 0).getString("sound"))
        assertFalse("content" in s.toString())
    }

    @Test fun aRoutineInWordsAndInParts() {
        assertSame(
            """{"id":3,"name":"Off to work","on":true,"running":false,"when":"You leave Home, Mon to Fri","then":"Wi-Fi off, connect Car Audio, join Office, then show today's plan",
                "match":"all","conditions":[{"type":"place","place":"Home","there":false,"metres":150},{"type":"days","days":[1,2,3,4,5]}],
                "steps":[{"type":"wifi","on":false},{"type":"connect_device","device":"Car Audio"},{"type":"join_wifi","network":"Office","leaveAtEnd":true},{"type":"todays_plan"}],
                "putBack":true,"needs":["Needs the password of Office"]}""",
            build(needs = { r, names -> if (r.id == 3L && names) listOf("Needs the password of Office") else emptyList() }).at("routines", 0),
        )
        assertSame(
            """{"id":4,"name":"Focus","running":true,"when":"You run it","then":"Do Not Disturb on","match":"all","conditions":[{"type":"by_hand"}],"steps":[{"type":"do_not_disturb","on":true}],"putBack":false}""",
            build().at("routines", 1),
        )
    }

    @Test fun hiddenNamesAreNowhere() {
        val s = build(c = all.copy(names = false), needs = { _, names -> listOf(if (names) "Needs the password of Office" else "Needs the password of a network") })
        listOf("Home", "Gym", "Car Audio", "Watch 5", "Office", "00:11", "\"p1\"").forEach { assertFalse(it, it in s.toString()) }
        val r = s.at("routines", 0)
        assertEquals("You leave a place, Mon to Fri", r.getString("when"))
        assertEquals("Wi-Fi off, connect a device, join a Wi-Fi network, then show today's plan", r.getString("then"))
        assertTrue(r.getJSONArray("conditions").getJSONObject(0).getString("place"), Regex("#[0-9a-f]{8}").matches(r.getJSONArray("conditions").getJSONObject(0).getString("place")))
        assertSame("""{"oneTap":["wifi"],"places":{"ready":true},"tags":{"ready":true},"computer":{"ready":true}}""", s.getJSONObject("routineKit"))
        assertFalse(s.getJSONObject("sees").getBoolean("names"))
    }

    /** What a tag is called, and what a computer opens, says as much about somebody as a place does. */
    @Test fun aTagAndAComputerKeepTheirsToo() {
        val w = AiWorld(routines = listOf(desk), tags = { listOf(Orbtr.Tag("04:A2", "Oak desk", null)) }, salt = "pepper")
        val named = build(w).at("routines", 0)
        assertEquals("You tap the tag Oak desk", named.getString("when"))
        assertEquals("On your computer, open the link https://intra.example/me, then on your computer, open Payroll, then on your computer, mute or unmute", named.getString("then"))

        val s = build(w, all.copy(names = false))
        listOf("Oak", "04:A2", "intra", "Payroll").forEach { assertFalse(it, it in s.toString()) }
        val r = s.at("routines", 0)
        assertEquals("You tap a tag", r.getString("when"))
        assertEquals("On your computer, open a link, then on your computer, open an app, then on your computer, mute or unmute", r.getString("then"))
        assertEquals(AiRoutine(w).valueSign("https://intra.example/me"), r.at("steps", 0).getString("value"))
        val any = build(AiWorld(routines = listOf(Routine.of("Any", Trigger.TagTapped(), listOf(Action.TodayBrief)))), all.copy(names = false))
        assertEquals("You tap any tag that tells PLANR", any.at("routines", 0).getString("when"))
    }

    @Test fun whatARoutineCanUseOnThisPhone() {
        assertSame(
            """{"oneTap":["wifi"],"places":{"ready":true,"names":["Home","Gym"]},"devices":[{"name":"Car Audio","playsSound":true},{"name":"Watch 5","playsSound":false}],"networks":["Office"],"tags":{"ready":true,"names":["Oak desk","04:B7"]},"computer":{"ready":true}}""",
            build().getJSONObject("routineKit"),
        )
        val bare = AiWorld(
            placesMissing = PlaceNews.Missing.YES, devicesHidden = "Bluetooth is off, so PLANR can't see your paired devices",
            tagsHidden = "NFC tags need ORBTR", computerMissing = "A computer needs ORBTR",
        )
        assertSame(
            """{"oneTap":["wifi","bluetooth"],"places":{"ready":false,"why":"Places need your yes in ExoMaps first"},"devices":[],"devicesWhy":"Bluetooth is off, so PLANR can't see your paired devices","networks":[],"tags":{"ready":false,"why":"NFC tags need ORBTR"},"computer":{"ready":false,"why":"A computer needs ORBTR"}}""",
            build(bare).getJSONObject("routineKit"),
        )
    }

    @Test fun whatIsOffIsntThere() {
        val s = build(c = AiChoices(reminders = false, alarms = false, names = false))
        listOf("alarms", "alarmGroups", "routines", "routineKit").forEach { assertFalse(it, s.has(it)) }
        listOf("reminders", "lists", "notes").forEach { assertEquals(it, 0, s.getJSONArray(it).length()) }
        listOf("bank", "Errands", "Trip", "Wake", "Focus", "Home").forEach { assertFalse(it, it in s.toString()) }
        assertSame("""{"reminders":false,"alarms":false,"names":false}""", s.getJSONObject("sees"))
        assertTrue("the names alone are of use too", build(c = AiChoices(reminders = false, alarms = false, names = true)).has("routineKit"))
    }

    @Test fun saysWhatMayHappenWithoutAsking() {
        val s = build(c = all.copy(without = setOf(AiKind.ALARMS)))
        val without = s.getJSONArray("without").let { a -> (0 until a.length()).map(a::getString) }
        assertEquals(listOf("add_alarm", "update_alarm", "set_alarm_enabled", "skip_alarm", "add_alarm_group", "update_alarm_group", "set_alarm_group_enabled"), without)
        assertEquals(AiAction.entries.map { it.id }, s.getJSONArray("actions").let { a -> (0 until a.length()).map(a::getString) })
        assertEquals(0, build().getJSONArray("without").length())
    }

    @Test fun theLookAndTheChecklist() {
        val s = build()
        assertSame("""{"theme":"noir","mode":"dark"}""", s.getJSONObject("look"))
        assertSame(
            """{"id":3,"title":"Groceries","body":"☑ Milk\n☐ Eggs","updatedAt":8,"items":[{"text":"Milk","done":true},{"text":"Eggs","done":false}],"pinned":true}""",
            s.at("notes", 1),
        )
        assertEquals("what is archived stays here", 2, s.getJSONArray("notes").length())
    }

    @Test fun aLongNoteSaysThatThereIsMore() {
        val s = build(AiWorld(notes = listOf(Note(id = 1, title = "Long", body = "x".repeat(5_000)), Note(id = 2, title = "Short", body = "x".repeat(4_000)))))
        val byId = (0 until 2).map { s.at("notes", it) }.associateBy { it.getInt("id") }
        assertEquals(4_000, byId[1]!!.getString("body").length)
        assertTrue(byId[1]!!.getBoolean("cut"))
        assertFalse(byId[2]!!.has("cut"))
    }

    @Test fun staysUnderTheCapAndLeavesOutTheOldestNotes() {
        val notes = (1..400).map { Note(id = it.toLong(), title = "n$it", body = "x".repeat(3_000), updatedAt = it.toLong()) }
        val s = build(AiWorld(alarms = world.alarms, routines = world.routines, notes = notes))
        assertTrue(s.toString().length <= PlanrAi.MAX_CHARS)
        assertTrue(s.getJSONArray("notes").length() in 1 until 400)
        assertEquals(400L, s.at("notes", 0).getLong("id"))
        assertEquals(2, s.getJSONArray("routines").length())
    }

    @Test fun ofWhatIsDoneOnlyTheLatest() {
        val done = (1..300L).map { Reminder(id = it, title = "d$it", completed = true, completedAt = it, createdAt = 0) }
        val s = build(AiWorld(reminders = done + Reminder(id = 999, title = "Open", createdAt = 0)))
        assertEquals(201, s.getJSONArray("reminders").length())
        assertEquals("Open", s.at("reminders", 0).getString("title"))
        assertEquals(300L, s.at("reminders", 1).getLong("id"))
    }
}
