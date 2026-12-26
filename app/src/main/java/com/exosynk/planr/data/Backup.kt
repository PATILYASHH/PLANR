package com.exosynk.planr.data

import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.alarm.AlarmGroup
import com.exosynk.planr.alarm.DismissChallenge
import com.exosynk.planr.alarm.VibrationPattern
import com.exosynk.planr.notes.Note
import com.exosynk.planr.reminder.AlertStyle
import com.exosynk.planr.reminder.ContactAction
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderCategory
import com.exosynk.planr.reminder.Repeat
import com.exosynk.planr.routine.Routine
import com.exosynk.planr.routine.RoutineCodec
import com.exosynk.planr.routine.RoutineUpgrade
import com.exosynk.planr.routine.Trigger
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** Planner modules (v0.4+). Absent in v1 backups, which then leave them untouched on restore. */
data class PlannerData(
    val alarmGroups: List<AlarmGroup>,
    val alarms: List<Alarm>,
    val categories: List<ReminderCategory>,
    val reminders: List<Reminder>,
    val notes: List<Note>,
    val routines: List<Routine>,
)

/** Everything a backup file holds. */
data class BackupData(val settings: PlanrSettings, val planner: PlannerData? = null)

class BackupFormatException(message: String) : Exception(message)

/**
 * JSON encoding for backup files. Unknown fields are ignored and values are clamped on import.
 *
 * Version 3 is version 2 without what Habit (removed in this version) kept: `shields`, `schedules`,
 * `progress` and `offGridSessions`. Older files still restore; those parts are left out.
 *
 * Version 4 has a routine that PLANR 0.9 doesn't know all of. It would leave that out and so lose it,
 * and says instead that the file is newer. Every other file still says 3, for phones that have 0.9.
 */
object Backup {

    const val FORMAT = "planr-backup"
    const val VERSION = 4

    /** No backup is this large. A file that is isn't read into memory. */
    const val MAX_BYTES = 4 * 1024 * 1024

    /** Who wrote a backup and when; read without touching the rest of the file's meaning. */
    data class Header(val exportedAt: Long, val device: String, val deviceName: String)

    fun header(json: String): Header? {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
        if (root.optString("format") != FORMAT) return null
        return Header(root.optLong("exportedAt", 0L), root.optString("device", ""), root.optString("deviceName", ""))
    }

    fun encode(
        data: BackupData,
        exportedAt: Long,
        appVersion: String,
        device: String = "",
        deviceName: String = "",
    ): String {
        val root = JSONObject()
        root.put("format", FORMAT)
        root.put("version", if (data.planner?.routines.orEmpty().all { it.isKnownTo09 }) 3 else VERSION)
        root.put("appVersion", appVersion)
        root.put("exportedAt", exportedAt)
        if (device.isNotEmpty()) root.put("device", device)
        if (deviceName.isNotEmpty()) root.put("deviceName", deviceName)

        root.put("settings", JSONObject().apply {
            put("themeStyle", data.settings.themeStyle.name)
            put("themeMode", data.settings.themeMode.name)
        })
        data.planner?.let { encodePlanner(root, it) }
        return root.toString(2)
    }

    private fun encodePlanner(root: JSONObject, p: PlannerData) {
        root.put("alarmGroups", JSONArray().apply {
            p.alarmGroups.forEach { put(JSONObject().put("id", it.id).put("name", it.name).put("enabled", it.enabled)) }
        })
        root.put("alarms", JSONArray().apply { p.alarms.forEach { put(json(it)) } })
        root.put("reminderCategories", JSONArray().apply {
            p.categories.forEach { put(JSONObject().put("id", it.id).put("name", it.name).put("color", it.color)) }
        })
        root.put("reminders", JSONArray().apply { p.reminders.forEach { put(json(it)) } })
        root.put("notes", JSONArray().apply { p.notes.forEach { put(json(it)) } })
        root.put("routines", JSONArray().apply { p.routines.forEach { put(json(it)) } })
    }

    private fun decodePlanner(root: JSONObject): PlannerData? {
        if (!root.has("alarms") && !root.has("reminders") && !root.has("notes") && !root.has("routines")) return null
        val groups = root.optJSONArray("alarmGroups").objects().mapNotNull { o ->
            val id = o.optLong("id", 0L).takeIf { it > 0 } ?: return@mapNotNull null
            AlarmGroup(id, o.optString("name", "Group").take(30).ifBlank { "Group" }, o.optBoolean("enabled", true))
        }.distinctBy { it.id }
        val groupIds = groups.map { it.id }.toSet()
        val alarms = root.optJSONArray("alarms").objects().map(::alarm).filter { it.id > 0 }
            .map { a -> a.copy(groupId = a.groupId?.takeIf { it in groupIds }) }
            .distinctBy { it.id }
        val categories = root.optJSONArray("reminderCategories").objects().mapNotNull { o ->
            val id = o.optLong("id", 0L).takeIf { it > 0 } ?: return@mapNotNull null
            ReminderCategory(id, o.optString("name", "List").take(24).ifBlank { "List" }, o.optInt("color", 0xFF7C9CFF.toInt()))
        }.distinctBy { it.id }
        val categoryIds = categories.map { it.id }.toSet()
        val notes = root.optJSONArray("notes").objects().map(::note).filter { it.id > 0 }.distinctBy { it.id }
        val noteIds = notes.map { it.id }.toSet()
        val reminders = root.optJSONArray("reminders").objects().map(::reminder).filter { it.id > 0 && it.title.isNotBlank() }
            .map { r -> r.copy(categoryId = r.categoryId?.takeIf { it in categoryIds }, noteId = r.noteId?.takeIf { it in noteIds }) }
            .distinctBy { it.id }
        val routines = root.optJSONArray("routines").objects().mapNotNull(::routine).filter { it.id > 0 }.distinctBy { it.id }
        return PlannerData(groups, alarms, categories, reminders, notes, routines)
    }

    // ── One of each, also for keeping what is filled into a form ────────

    fun json(a: Alarm): JSONObject = JSONObject().apply {
        put("id", a.id); put("label", a.label); put("hour", a.hour); put("minute", a.minute)
        put("daysMask", a.daysMask); a.date?.let { put("date", it) }; put("enabled", a.enabled)
        a.groupId?.let { put("groupId", it) }; a.sound?.let { put("sound", it) }
        put("volume", a.volume); put("gradualVolume", a.gradualVolume); put("vibrate", a.vibrate)
        put("vibrationPattern", a.vibrationPattern); put("snoozeEnabled", a.snoozeEnabled)
        put("snoozeMinutes", a.snoozeMinutes); put("snoozeRepeat", a.snoozeRepeat)
        put("readAloud", a.readAloud); put("dismissChallenge", a.dismissChallenge)
        put("morningBrief", a.morningBrief)
    }

    fun alarm(o: JSONObject): Alarm {
        val d = Alarm()
        return Alarm(
            id = o.optLong("id", 0L),
            label = o.optString("label", "").take(40),
            hour = o.optInt("hour", 7).coerceIn(0, 23),
            minute = o.optInt("minute", 0).coerceIn(0, 59),
            daysMask = o.optInt("daysMask", 0) and 0b1111111,
            date = o.optString("date", "").takeIf { it.isNotBlank() && runCatching { LocalDate.parse(it) }.isSuccess },
            enabled = o.optBoolean("enabled", true),
            groupId = if (o.has("groupId")) o.optLong("groupId") else null,
            sound = o.optString("sound", "").takeIf { it.isNotBlank() },
            volume = o.optInt("volume", d.volume).coerceIn(5, 100),
            gradualVolume = o.optBoolean("gradualVolume", d.gradualVolume),
            vibrate = o.optBoolean("vibrate", d.vibrate),
            vibrationPattern = o.optString("vibrationPattern").takeIf { v -> VibrationPattern.entries.any { it.name == v } } ?: d.vibrationPattern,
            snoozeEnabled = o.optBoolean("snoozeEnabled", d.snoozeEnabled),
            snoozeMinutes = o.optInt("snoozeMinutes", d.snoozeMinutes).coerceIn(1, 60),
            snoozeRepeat = o.optInt("snoozeRepeat", d.snoozeRepeat).coerceIn(0, 10),
            readAloud = o.optBoolean("readAloud", false),
            dismissChallenge = o.optString("dismissChallenge").takeIf { v -> DismissChallenge.entries.any { it.name == v } } ?: d.dismissChallenge,
            morningBrief = o.optBoolean("morningBrief", false),
        )
    }

    fun json(r: Routine): JSONObject = JSONObject().apply {
        put("id", r.id); put("name", r.name); put("enabled", r.enabled)
        put("trigger", JSONObject(r.trigger)); put("actions", JSONArray(r.actions)); put("undoOnEnd", r.undoOnEnd)
    }

    /** Null for one that starts in a way PLANR has never known. */
    fun routine(o: JSONObject): Routine? {
        val saved = o.optJSONObject("trigger")?.toString() ?: return null
        val trigger = RoutineCodec.decodeTrigger(saved) ?: (if (RoutineUpgrade.lostTrigger(saved)) Trigger.Manual else return null)
        val actions = RoutineCodec.decodeActions(o.optJSONArray("actions")?.toString() ?: "[]")
        return Routine.of(
            o.optString("name", "Routine").take(40).ifBlank { "Routine" }, trigger, actions,
            o.optBoolean("undoOnEnd", true), id = o.optLong("id", 0L), enabled = o.optBoolean("enabled", true),
        )
    }

    fun json(n: Note): JSONObject = JSONObject().apply {
        put("id", n.id); put("title", n.title); put("body", n.body); put("checklist", n.checklist)
        put("isChecklist", n.isChecklist); put("color", n.color); put("pinned", n.pinned)
        put("archived", n.archived); put("createdAt", n.createdAt); put("updatedAt", n.updatedAt)
    }

    fun note(o: JSONObject): Note = Note(
        id = o.optLong("id", 0L),
        title = o.optString("title", "").take(120),
        body = o.optString("body", "").take(20_000),
        checklist = o.optString("checklist", ""),
        isChecklist = o.optBoolean("isChecklist", false),
        color = o.optInt("color", 0).coerceIn(0, 7),
        pinned = o.optBoolean("pinned", false),
        archived = o.optBoolean("archived", false),
        createdAt = o.optLong("createdAt", 0L),
        updatedAt = o.optLong("updatedAt", 0L),
    )

    fun json(r: Reminder): JSONObject = JSONObject().apply {
        put("id", r.id); put("title", r.title); put("notes", r.notes)
        r.dueAt?.let { put("dueAt", it) }; put("allDay", r.allDay); put("repeat", r.repeat)
        put("earlyMinutes", r.earlyMinutes); r.categoryId?.let { put("categoryId", it) }
        put("pinned", r.pinned); put("alertStyle", r.alertStyle); put("completed", r.completed)
        r.completedAt?.let { put("completedAt", it) }; r.noteId?.let { put("noteId", it) }
        put("createdAt", r.createdAt)
        r.contactName?.let { put("contactName", it) }
        r.contactNumber?.let { put("contactNumber", it) }
        r.contactAction?.let { put("contactAction", it) }
        r.externalKey?.let { put("externalKey", it) }
    }

    fun reminder(o: JSONObject): Reminder = Reminder(
        id = o.optLong("id", 0L),
        title = o.optString("title", "").take(120),
        notes = o.optString("notes", "").take(1000),
        dueAt = if (o.has("dueAt")) o.optLong("dueAt") else null,
        allDay = o.optBoolean("allDay", false),
        repeat = o.optString("repeat").takeIf { v -> Repeat.entries.any { it.name == v } } ?: Repeat.NONE.name,
        earlyMinutes = o.optInt("earlyMinutes", 0).coerceIn(0, 7 * 24 * 60),
        categoryId = if (o.has("categoryId")) o.optLong("categoryId") else null,
        pinned = o.optBoolean("pinned", false),
        alertStyle = o.optString("alertStyle").takeIf { v -> AlertStyle.entries.any { it.name == v } } ?: AlertStyle.NOTIFICATION.name,
        completed = o.optBoolean("completed", false),
        completedAt = if (o.has("completedAt")) o.optLong("completedAt") else null,
        noteId = if (o.has("noteId")) o.optLong("noteId") else null,
        createdAt = o.optLong("createdAt", 0L),
        contactName = o.optString("contactName", "").take(80).takeIf { it.isNotBlank() },
        contactNumber = o.optString("contactNumber", "").take(40).takeIf { it.isNotBlank() },
        contactAction = o.optString("contactAction").takeIf { v -> ContactAction.entries.any { it.name == v } },
        externalKey = o.optString("externalKey", "").take(120).takeIf { it.isNotBlank() },
    )

    /**
     * Parses a backup file. What the file doesn't say about settings stays as it is [here].
     * Throws [BackupFormatException] if it isn't a backup.
     */
    fun decode(json: String, here: PlanrSettings = PlanrSettings()): BackupData {
        val root = runCatching { JSONObject(json) }.getOrElse {
            throw BackupFormatException(NOT_OURS)
        }
        if (root.optString("format") != FORMAT) {
            throw BackupFormatException(NOT_OURS)
        }
        if (root.optInt("version", 0) > VERSION) {
            throw BackupFormatException("This backup is from a newer PLANR. Update the app first.")
        }

        val look = root.optJSONObject("settings") ?: JSONObject()
        val settings = here.copy(
            themeStyle = ThemeStyle.entries.firstOrNull { it.name == look.optString("themeStyle") } ?: here.themeStyle,
            themeMode = ThemeMode.entries.firstOrNull { it.name == look.optString("themeMode") } ?: here.themeMode,
        )
        return BackupData(settings, decodePlanner(root))
    }

    private const val NOT_OURS = "This isn't a PLANR backup file."

    private fun JSONArray?.objects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
}

/** Reads and writes backup files against the live stores. */
object BackupManager {

    suspend fun export(app: com.exosynk.planr.PlanrApp): String {
        val data = BackupData(
            settings = app.settings.current,
            planner = PlannerData(
                alarmGroups = app.db.alarmGroupDao().getAll(),
                alarms = app.db.alarmDao().getAll(),
                categories = app.db.reminderCategoryDao().getAll(),
                reminders = app.db.reminderDao().getAll(),
                notes = app.db.noteDao().getAll(),
                routines = app.db.routineDao().getAll(),
            ),
        )
        val version = runCatching {
            app.packageManager.getPackageInfo(app.packageName, 0).versionName
        }.getOrNull() ?: ""
        return Backup.encode(
            data, System.currentTimeMillis(), version,
            device = AutoBackup.deviceId(app),
            deviceName = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".trim(),
        )
    }

    /**
     * Replaces settings and everything planned with the backup's.
     */
    suspend fun restore(app: com.exosynk.planr.PlanrApp, json: String): BackupData {
        val data = Backup.decode(json, here = app.settings.current)
        app.settings.edit { data.settings }
        data.planner?.let { p ->
            // Cancel what's registered for the alarms/reminders being replaced, then register the new set.
            app.db.alarmDao().getAll().forEach { com.exosynk.planr.alarm.AlarmScheduler.cancelAll(app, it.id) }
            app.db.reminderDao().getAll().forEach { com.exosynk.planr.reminder.Reminders.cancel(app, it.id) }
            val routines = app.db.routineDao().getAll()
            routines.forEach { com.exosynk.planr.routine.RoutineScheduler.cancel(app, it.id) }
            com.exosynk.planr.routine.RoutineEngine.exchange(app, routines, p.routines) {
                app.db.alarmGroupDao().replaceAll(p.alarmGroups)
                app.db.alarmDao().replaceAll(p.alarms)
                app.db.reminderCategoryDao().replaceAll(p.categories)
                app.db.noteDao().replaceAll(p.notes)
                app.db.reminderDao().replaceAll(p.reminders)
                app.db.routineDao().replaceAll(p.routines)
            }
            com.exosynk.planr.PlanrApp.rescheduleEverything(app)
        }
        return data
    }
}
