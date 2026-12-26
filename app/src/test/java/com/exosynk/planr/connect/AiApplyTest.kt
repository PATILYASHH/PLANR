package com.exosynk.planr.connect

import android.app.AlarmManager
import android.app.NotificationManager
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.alarm.AlarmGroup
import com.exosynk.planr.alarm.Alarms
import com.exosynk.planr.connect.AiChange.*
import com.exosynk.planr.data.ThemeMode
import com.exosynk.planr.data.ThemeStyle
import com.exosynk.planr.notes.Note
import com.exosynk.planr.notes.Notes
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderCategory
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.reminder.Reminders
import com.exosynk.planr.routine.Action
import com.exosynk.planr.routine.Routine
import com.exosynk.planr.routine.RoutineEngine
import com.exosynk.planr.routine.RoutineEvent
import com.exosynk.planr.routine.Routines
import com.exosynk.planr.routine.Trigger
import com.exosynk.planr.settle
import com.exosynk.planr.time.EVERY_DAY
import com.exosynk.planr.ui.theme.Hue
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDateTime

/** What was suggested really happens, the same way as from PLANR's own screens. */
@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class)
class AiApplyTest {

    private val app get() = RuntimeEnvironment.getApplication() as PlanrApp
    private val db get() = app.db
    private val phoneAlarms get() = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms

    @Before fun ready() = app.settle()

    private fun done(c: AiChange): JSONObject = runBlocking { c.apply(app) }
    private fun tomorrow(hour: Int) = LocalDateTime.now().toLocalDate().plusDays(1).atTime(hour, 0)
    private fun reminder(id: Long) = runBlocking { db.reminderDao().get(id) }
    private fun alarm(id: Long) = runBlocking { db.alarmDao().get(id) }
    private fun routine(id: Long) = runBlocking { db.routineDao().get(id) }
    private fun note(id: Long) = runBlocking { db.noteDao().get(id) }

    @Test fun aReminderIsSetWithAndroid() {
        val at = ReminderTime.toMillis(tomorrow(9))
        val id = done(SaveReminder(null, Reminder(title = "Dentist", dueAt = at))).getLong("reminderId")
        assertEquals("Dentist", reminder(id)!!.title)
        assertTrue(phoneAlarms.any { it.triggerAtMs == at })
    }

    @Test fun aListIsMadeOnTheWay() {
        val r = done(SaveReminder(null, Reminder(title = "Dentist"), list = ReminderCategory(name = "Health", color = Hue.RED.stored)))
        assertEquals("Health", runBlocking { db.reminderCategoryDao().getAll() }.single { it.id == r.getLong("listId") }.name)
        assertEquals(r.getLong("listId"), reminder(r.getLong("reminderId"))!!.categoryId)
    }

    @Test fun anotherTitleLeavesTheSnoozeAlone() = runBlocking {
        val at = ReminderTime.toMillis(tomorrow(9))
        val id = Reminders.save(app, Reminder(title = "Dentist", dueAt = at))
        Reminders.snooze(app, id)
        val r = reminder(id)!!
        done(SaveReminder(r, r.copy(title = "Dentist, second floor")))
        assertEquals(r.snoozedUntil, reminder(id)!!.snoozedUntil)
        assertEquals("Dentist, second floor", reminder(id)!!.title)
        val now = reminder(id)!!
        done(SaveReminder(now, now.copy(dueAt = at + 3_600_000)))
        assertEquals("another time ends it", 0L, reminder(id)!!.snoozedUntil)
    }

    @Test fun tickingOffBackAndDeleting() = runBlocking {
        val id = Reminders.save(app, Reminder(title = "Milk"))
        assertEquals(id, done(TickReminder(reminder(id)!!, done = true)).getLong("reminderId"))
        assertTrue(reminder(id)!!.completed)
        done(TickReminder(reminder(id)!!, done = false))
        assertFalse(reminder(id)!!.completed)
        done(DeleteReminder(reminder(id)!!))
        assertNull(reminder(id))
    }

    @Test fun aDeletedListLeavesItsReminders() = runBlocking {
        val list = done(SaveList(null, ReminderCategory(name = "Trip", color = Hue.RED.stored))).getLong("listId")
        val id = Reminders.save(app, Reminder(title = "Pack", categoryId = list))
        val kept = db.reminderCategoryDao().getAll().single { it.id == list }
        assertEquals(list, done(SaveList(kept, kept.copy(name = "Rome"))).getLong("listId"))
        assertEquals("Rome", db.reminderCategoryDao().getAll().single { it.id == list }.name)
        done(DeleteList(kept, 1))
        assertTrue(db.reminderCategoryDao().getAll().none { it.id == list })
        assertNull(reminder(id)!!.categoryId)
    }

    @Test fun anAlarmRings() {
        val r = done(SaveAlarm(null, Alarm(label = "Wake up", hour = 6, minute = 30, daysMask = EVERY_DAY), group = AlarmGroup(name = "Workdays")))
        val a = alarm(r.getLong("alarmId"))!!
        assertEquals(r.getLong("groupId"), a.groupId)
        assertTrue(phoneAlarms.any { it.alarmClockInfo != null && it.triggerAtMs == next(a) })
        done(SwitchAlarm(a, on = false))
        assertFalse(alarm(a.id)!!.enabled)
        assertTrue(phoneAlarms.none { it.alarmClockInfo != null })
        done(DeleteAlarm(a))
        assertNull(alarm(a.id))
    }

    private fun next(a: Alarm) = com.exosynk.planr.alarm.AlarmTime.toMillis(com.exosynk.planr.alarm.AlarmTime.next(a, LocalDateTime.now())!!)

    @Test fun skippingAndNotSkipping() = runBlocking {
        val a = alarm(Alarms.save(app, Alarm(hour = 6, daysMask = EVERY_DAY)))!!
        val ring = next(a)
        done(SkipAlarm(a, com.exosynk.planr.alarm.AlarmTime.toLocal(ring), skip = true))
        assertEquals(ring, alarm(a.id)!!.skippedAt)
        done(SkipAlarm(alarm(a.id)!!, com.exosynk.planr.alarm.AlarmTime.toLocal(ring), skip = false))
        assertEquals(0L, alarm(a.id)!!.skippedAt)
    }

    @Test fun aGroupIsSwitchedAndDeleted() = runBlocking {
        val g = AlarmGroup(id = done(SaveGroup(null, AlarmGroup(name = "Gym"))).getLong("groupId"), name = "Gym")
        val a = Alarms.save(app, Alarm(hour = 6, daysMask = EVERY_DAY, groupId = g.id))
        done(SwitchGroup(g, on = false, alarms = 1))
        assertFalse(db.alarmGroupDao().getAll().single { it.id == g.id }.enabled)
        done(DeleteGroup(g, alarms = 1))
        assertTrue(db.alarmGroupDao().getAll().none { it.id == g.id })
        assertNull(alarm(a)!!.groupId)
    }

    @Test fun aRoutineIsSavedRunStoppedAndDeleted() = runBlocking {
        val silence = app.getSystemService(NotificationManager::class.java)
        shadowOf(silence).setNotificationPolicyAccessGranted(true)
        val id = done(SaveRoutine(null, Routine.of("Focus", Trigger.Manual, listOf(Action.Dnd(true))))).getLong("routineId")
        done(RunRoutine(routine(id)!!))
        assertEquals("its steps are done once that is answered", NotificationManager.INTERRUPTION_FILTER_PRIORITY, silence.currentInterruptionFilter)
        silence.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)

        // All day, so it is running.
        val r = routine(id)!!.with(Trigger.Time(0, allDay = true))
        done(SaveRoutine(routine(id), r))
        RoutineEngine.handleNow(RoutineEvent.Evaluate)
        assertEquals(setOf(id), RoutineEngine.activeIds(app))
        done(StopRoutine(r, 0))
        assertTrue(RoutineEngine.activeIds(app).isEmpty())
        assertEquals("what it changed went back", NotificationManager.INTERRUPTION_FILTER_ALL, silence.currentInterruptionFilter)
        done(SwitchRoutine(r, on = false))
        assertFalse(routine(id)!!.enabled)
        done(DeleteRoutine(r))
        assertNull(routine(id))
    }

    @Test fun aNoteIsSavedPinnedArchivedAndDeleted() = runBlocking {
        val id = done(SaveNote(null, Note(title = "Trip"))).getLong("noteId")
        val n = note(id)!!
        val linked = Reminders.save(app, Reminder(title = "Read it", noteId = id))
        done(PinNote(n, on = true))
        assertTrue(note(id)!!.pinned)
        done(ArchiveNote(note(id)!!, on = true))
        assertTrue(note(id)!!.archived)
        done(DeleteNote(n))
        assertNull(note(id))
        assertNull("its reminder stays, without it", reminder(linked)!!.noteId)
    }

    @Test fun theLookChanges() {
        assertEquals(0, done(SetLook(ThemeStyle.NOIR, ThemeMode.DARK)).length())
        assertEquals(ThemeStyle.NOIR to ThemeMode.DARK, app.settings.current.run { themeStyle to themeMode })
    }

    @Test fun nothingAskedForIsKeptTwice() = runBlocking {
        val n = Note(title = "Trip", body = "Pack")
        val id = Notes.save(n)
        done(SaveNote(note(id), note(id)!!.copy(body = "Pack\nGo"), added = "Go"))
        assertEquals(1, db.noteDao().getAll().size)
        assertEquals("Pack\nGo", note(id)!!.body)
    }
}
