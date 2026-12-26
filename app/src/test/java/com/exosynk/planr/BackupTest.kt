package com.exosynk.planr

import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.alarm.AlarmGroup
import com.exosynk.planr.data.Backup
import com.exosynk.planr.data.BackupData
import com.exosynk.planr.data.BackupFormatException
import com.exosynk.planr.data.PlannerData
import com.exosynk.planr.data.PlanrSettings
import com.exosynk.planr.data.ThemeMode
import com.exosynk.planr.data.ThemeStyle
import com.exosynk.planr.notes.Note
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderCategory
import com.exosynk.planr.routine.Action
import com.exosynk.planr.routine.RingerMode
import com.exosynk.planr.routine.Routine
import com.exosynk.planr.routine.Trigger
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTest {

    private val planner = PlannerData(
        alarmGroups = listOf(AlarmGroup(1, "Weekdays", enabled = false)),
        alarms = listOf(
            Alarm(id = 4, label = "Wake", hour = 6, minute = 15, daysMask = 0b0011111, groupId = 1, sound = "content://x",
                volume = 55, readAloud = true, dismissChallenge = "MATH", morningBrief = true, snoozeRepeat = 0),
            Alarm(id = 5, hour = 9, date = "2026-12-01", groupId = 99), // unknown group is dropped
        ),
        categories = listOf(ReminderCategory(2, "Work", 0xFF5BD6A0.toInt())),
        reminders = listOf(
            Reminder(id = 7, title = "Call", dueAt = 1000L, repeat = "WEEKLY", earlyMinutes = 15, categoryId = 2,
                alertStyle = "ALARM", noteId = 3, createdAt = 5L),
            Reminder(id = 8, title = "Someday", createdAt = 6L),
        ),
        notes = listOf(Note(id = 3, title = "Ideas", body = "x", color = 2, pinned = true, createdAt = 1, updatedAt = 2)),
        routines = listOf(Routine.of("Night", Trigger.Time(1380, 420), listOf(Action.Dnd(true), Action.AlarmGroupSwitch(1, false)), id = 9)),
    )
    private val look = PlanrSettings(themeStyle = ThemeStyle.NOIR, themeMode = ThemeMode.DARK)
    private val written = Backup.encode(BackupData(look, planner), 1L, "0.9.0")

    @Test fun roundTrip() {
        val data = Backup.decode(written)
        assertEquals(look, data.settings)
        val back = data.planner!!
        assertEquals(planner.alarmGroups, back.alarmGroups)
        assertEquals(planner.alarms[0], back.alarms[0])
        assertEquals(planner.alarms[1].copy(groupId = null), back.alarms[1])
        assertEquals(planner.categories, back.categories)
        assertEquals(planner.reminders, back.reminders)
        assertEquals(planner.notes, back.notes)
        assertEquals(planner.routines, back.routines)
    }

    /** Forms keep what is filled in this way, also of something new. */
    @Test fun oneOfEachIsWrittenAndReadOnItsOwn() {
        val alarm = planner.alarms[0].copy(id = 0)
        assertEquals(alarm, Backup.alarm(Backup.json(alarm)))
        val routine = planner.routines[0].copy(id = 0, enabled = false)
        assertEquals(routine, Backup.routine(Backup.json(routine)))
        val note = planner.notes[0].copy(id = 0, color = 3, archived = true)
        assertEquals(note, Backup.note(Backup.json(note)))
    }

    @Test fun aNewFileHoldsOnlyWhatPlanrPlans() {
        val root = JSONObject(written)
        assertEquals(3, root.getInt("version"))
        assertEquals(emptyList<String>(), listOf("shields", "schedules", "progress", "offGridSessions").filter(root::has))
    }

    /** A real 0.8 backup: everything Habit had, around the things to keep. */
    private val v2 = """
        {"format":"planr-backup","version":2,"appVersion":"0.8.2","exportedAt":5,
         "shields":[{"packageName":"com.x","appLabel":"X","pauseSeconds":8}],
         "schedules":[{"name":"Bedtime","startMinute":1380,"endMinute":420,"mode":"OFFGRID"}],
         "settings":{"gatewayEnabled":true,"gatewayWhitelist":["com.a"],"lockdownEnabled":true,"windDownDnd":true,
                     "themeMode":"LIGHT","dynamicColor":true},
         "progress":{"xp":420,"achievements":{"FIRST_OFFGRID":123}},
         "offGridSessions":[{"startedAt":1000,"plannedEndAt":5000}],
         "reminders":[{"id":7,"title":"Call","dueAt":1000}],
         "routines":[{"id":4,"name":"Desk","enabled":true,"undoOnEnd":true,"trigger":{"type":"charging"},
                      "actions":[{"type":"focus","minutes":25,"cycles":2},{"type":"ringer","mode":"VIBRATE"}]},
                     {"id":5,"name":"Not one of ours","trigger":{"type":"teleport"},"actions":[]}]}
    """.trimIndent()

    @Test fun aBackupFromBeforeTheRedesignKeepsWhatWasPlanned() {
        val data = Backup.decode(v2)
        assertEquals(ThemeMode.LIGHT, data.settings.themeMode)
        assertEquals(listOf(Reminder(id = 7, title = "Call", dueAt = 1000L, createdAt = 0L)), data.planner!!.reminders)
    }

    @Test fun oldRoutinesWhoseStarterIsGoneComeBackAsRunByHand() {
        assertEquals(
            listOf(Routine.of("Desk", Trigger.Manual, listOf(Action.Ringer(RingerMode.VIBRATE)), id = 4)),
            Backup.decode(v2).planner!!.routines,
        )
    }

    /** What a file doesn't say stays as it is on this phone, such as the theme in an old backup. */
    @Test fun whatTheFileDoesNotSayStaysAsItIsHere() {
        val here = PlanrSettings(ThemeStyle.GLASS, ThemeMode.DARK, deviceCalendar = true, autoBackupFolder = "content://mine", xpencDues = false)
        assertEquals(here.copy(themeMode = ThemeMode.LIGHT), Backup.decode(v2, here).settings)
        assertEquals(here.copy(themeStyle = ThemeStyle.NOIR), Backup.decode(written, here).settings)
    }

    @Test fun v1BackupLeavesPlannerAlone() {
        val v1 = "{\"format\":\"planr-backup\",\"version\":1,\"shields\":[]}"
        assertNull(Backup.decode(v1).planner)
    }

    @Test fun rejectsOtherFiles() {
        assertThrows(BackupFormatException::class.java) { Backup.decode("not json") }
        assertThrows(BackupFormatException::class.java) { Backup.decode("{\"format\":\"other\"}") }
    }

    /** An older PLANR would leave out what it doesn't know, and lose it. It is told that the file is newer, but only then. */
    @Test fun aFileIsNewerOnlyWhenSomethingInItIs() {
        fun version(vararg routines: Routine) =
            JSONObject(Backup.encode(BackupData(look, planner.copy(routines = routines.toList())), 1L, "0.9.0")).getInt("version")
        val old = planner.routines[0]
        val starts = Routine.of("Car", Trigger.Bluetooth("00:11:22:33:44:55", "Car Audio"), listOf(Action.Dnd(true)), id = 10)
        val does = Routine.of("Dim", Trigger.Manual, listOf(Action.Brightness(30)), id = 11)
        assertEquals(listOf(3, 4, 4), listOf(version(old), version(old, starts), version(does, old)))
        val written = Backup.encode(BackupData(look, planner.copy(routines = listOf(old, starts, does))), 1L, "0.9.0")
        assertEquals(listOf(old, starts, does), Backup.decode(written).planner!!.routines)
    }

    @Test fun aNewerFileAsksForAnUpdate() {
        val e = assertThrows(BackupFormatException::class.java) { Backup.decode("{\"format\":\"planr-backup\",\"version\":5}") }
        assertEquals("This backup is from a newer PLANR. Update the app first.", e.message)
    }

    @Test fun clampsAndSkipsBadValues() {
        val json = """
            {"format":"planr-backup","version":3,
             "settings":{"themeStyle":"DISCO","themeMode":7},
             "alarms":[{"id":1,"hour":99,"minute":-4,"daysMask":4095,"vibrationPattern":"NOPE"},{"id":0,"hour":6}],
             "reminders":[{"id":1,"title":"  "},{"id":2,"title":"Rent","repeat":"HOURLY","categoryId":44}],
             "notes":[{"id":1,"color":50}]}
        """.trimIndent()
        val data = Backup.decode(json)
        assertEquals(PlanrSettings(), data.settings)
        val p = data.planner!!
        assertEquals(listOf(Alarm(id = 1, hour = 23, minute = 0, daysMask = 0b1111111)), p.alarms)
        assertEquals(listOf(Reminder(id = 2, title = "Rent", createdAt = 0L)), p.reminders)
        assertTrue(p.notes.single().color in 0..7)
    }
}
