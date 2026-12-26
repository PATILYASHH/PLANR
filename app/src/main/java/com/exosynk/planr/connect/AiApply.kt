package com.exosynk.planr.connect

import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.Alarms
import com.exosynk.planr.notes.Notes
import com.exosynk.planr.reminder.Reminders
import com.exosynk.planr.routine.RoutineEngine
import com.exosynk.planr.routine.RoutineEvent
import com.exosynk.planr.routine.Routines
import com.exosynk.planr.ui.MainActivity
import com.exosynk.planr.ui.widget.PlanrWidget
import org.json.JSONObject

/** Does it, through the same functions as PLANR's screens. Returns what the AI app is told about it: the ids. */
suspend fun AiChange.apply(app: PlanrApp): JSONObject {
    val result = JSONObject()
    when (this) {
        is AiChange.SaveReminder -> {
            val list = list?.let { app.db.reminderCategoryDao().upsert(it) }?.also { result.put("listId", it) }
            val r = if (list == null) new else new.copy(categoryId = list)
            // Words, a list or a pin have nothing to do with when it rings, so a snooze goes on.
            val rings = was == null || was.copy(title = r.title, notes = r.notes, categoryId = r.categoryId, pinned = r.pinned) != r
            result.put("reminderId", if (rings) Reminders.save(app, r) else r.id.also { app.db.reminderDao().upsert(r) })
        }
        is AiChange.TickReminder -> {
            if (done) Reminders.complete(app, reminder.id) else Reminders.reopen(app, reminder)
            result.put("reminderId", reminder.id)
        }
        is AiChange.DeleteReminder -> Reminders.delete(app, reminder.id).also { result.put("reminderId", reminder.id) }
        is AiChange.SaveList -> app.db.reminderCategoryDao().upsert(new).let { result.put("listId", if (new.id != 0L) new.id else it) }
        is AiChange.DeleteList -> {
            app.db.reminderDao().uncategorize(list.id)
            app.db.reminderCategoryDao().delete(list.id)
            result.put("listId", list.id)
        }

        is AiChange.SaveAlarm -> {
            val group = group?.let { Alarms.saveGroup(app, it) }?.also { result.put("groupId", it) }
            result.put("alarmId", Alarms.save(app, if (group == null) new else new.copy(groupId = group)))
        }
        is AiChange.SwitchAlarm -> Alarms.setEnabled(app, alarm, on).also { result.put("alarmId", alarm.id) }
        is AiChange.SkipAlarm -> (if (skip) Alarms.skipNext(app, alarm) else Alarms.undoSkip(app, alarm)).also { result.put("alarmId", alarm.id) }
        is AiChange.DeleteAlarm -> Alarms.delete(app, alarm.id).also { result.put("alarmId", alarm.id) }
        is AiChange.SaveGroup -> result.put("groupId", Alarms.saveGroup(app, new))
        is AiChange.SwitchGroup -> Alarms.setGroupEnabled(app, group.id, on).also { result.put("groupId", group.id) }
        is AiChange.DeleteGroup -> Alarms.deleteGroup(app, group.id).also { result.put("groupId", group.id) }

        is AiChange.SaveRoutine -> result.put("routineId", Routines.save(app, new))
        is AiChange.SwitchRoutine -> result.put("routineId", Routines.save(app, routine.copy(enabled = on)))
        is AiChange.RunRoutine -> RoutineEngine.handleNow(RoutineEvent.Manual(routine.id)).also { result.put("routineId", routine.id) }
        is AiChange.StopRoutine -> RoutineEngine.handleNow(RoutineEvent.Stop(routine.id)).also { result.put("routineId", routine.id) }
        is AiChange.DeleteRoutine -> Routines.delete(app, routine.id).also { result.put("routineId", routine.id) }

        is AiChange.SaveNote -> result.put("noteId", Notes.save(new))
        is AiChange.PinNote -> result.put("noteId", Notes.save(note.copy(pinned = on)))
        is AiChange.ArchiveNote -> result.put("noteId", Notes.save(note.copy(archived = on)))
        is AiChange.DeleteNote -> {
            app.db.reminderDao().unlinkNote(note.id)
            app.db.noteDao().delete(note.id)
            result.put("noteId", note.id)
        }

        is AiChange.SetLook -> app.settings.edit { it.copy(themeStyle = style, themeMode = mode) }
    }
    PlanrWidget.refresh(app)
    return result
}

/** Where it can be seen, for [com.exosynk.planr.ui.destinationFor]: the thing itself, or the list it is in. */
fun AiChange.open(result: JSONObject): String = when (this) {
    is AiChange.SaveReminder -> "reminder:${result.getLong("reminderId")}"
    is AiChange.SaveAlarm -> "alarm:${result.getLong("alarmId")}"
    is AiChange.SaveRoutine -> "routine:${result.getLong("routineId")}"
    is AiChange.SaveNote, is AiChange.PinNote, is AiChange.ArchiveNote -> "note:${result.getLong("noteId")}"
    is AiChange.TickReminder, is AiChange.DeleteReminder, is AiChange.SaveList, is AiChange.DeleteList -> MainActivity.OPEN_REMINDERS
    is AiChange.SwitchAlarm, is AiChange.SkipAlarm, is AiChange.DeleteAlarm, is AiChange.SaveGroup, is AiChange.SwitchGroup, is AiChange.DeleteGroup -> MainActivity.OPEN_ALARM
    is AiChange.SwitchRoutine, is AiChange.RunRoutine, is AiChange.StopRoutine, is AiChange.DeleteRoutine -> MainActivity.OPEN_ROUTINES
    is AiChange.DeleteNote -> MainActivity.OPEN_NOTES
    is AiChange.SetLook -> MainActivity.OPEN_TODAY
}
