package com.exosynk.planr.routine

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject

/** What starts a routine. A time window stays true for a while and can undo its actions when it ends. */
sealed interface Trigger {
    /** Run by hand, with a button. */
    data object Manual : Trigger

    /** At [start]; with an [end] it is a window and can undo at the end. Minutes of day. */
    data class Time(val start: Int, val end: Int = NO_END, val days: Int = 0b1111111) : Trigger {
        val isWindow: Boolean get() = end != NO_END && end != start
    }

    /** When an alarm is dismissed ([alarmId] null = any alarm). */
    data class AlarmDismissed(val alarmId: Long? = null) : Trigger

    /**
     * When an NFC tag is tapped in ORBTR ([uid] null = any tag that tells PLANR).
     * [name] is the tag's name in ORBTR when it was picked, for when ORBTR can't be asked.
     */
    data class TagTapped(val uid: String? = null, val name: String = "") : Trigger

    /** True if this trigger describes a condition that later stops being true. */
    val isState: Boolean get() = this is Time && isWindow

    companion object {
        const val NO_END = -1
    }
}

enum class RingerMode(val title: String) { SOUND("Sound on"), VIBRATE("Vibrate only"), SILENT("Sound off") }

/** One step of a routine. */
sealed interface Action {
    data class Dnd(val on: Boolean) : Action
    data class Ringer(val mode: RingerMode) : Action
    data class MediaVolume(val percent: Int) : Action
    data class AlarmGroupSwitch(val groupId: Long, val on: Boolean) : Action
    data class Notify(val text: String) : Action
    /** Notification with today's alarms and reminders. */
    data object TodayBrief : Action
    data class OpenApp(val packageName: String) : Action
    /** Hands [command] to ORBTR, which runs it on a computer paired with this phone. */
    data class OnDevice(val command: DeviceCommand, val value: String = "") : Action

    /** Actions whose previous state can be put back when a state trigger ends. */
    val isUndoable: Boolean
        get() = this is Dnd || this is Ringer || this is MediaVolume || this is AlarmGroupSwitch
}

@Entity(tableName = "routines")
data class Routine(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val enabled: Boolean = true,
    /** JSON, see [RoutineCodec]. */
    val trigger: String,
    /** JSON array, see [RoutineCodec]. */
    val actions: String,
    /** For time windows: restore Do Not Disturb, sound, volume and alarm groups when it ends. */
    val undoOnEnd: Boolean = true,
    val lastRunAt: Long = 0,
) {
    val parsedTrigger: Trigger get() = RoutineCodec.decodeTrigger(trigger) ?: Trigger.Manual
    val parsedActions: List<Action> get() = RoutineCodec.decodeActions(actions)

    fun with(trigger: Trigger = parsedTrigger, actions: List<Action> = parsedActions): Routine =
        copy(trigger = RoutineCodec.encodeTrigger(trigger), actions = RoutineCodec.encodeActions(actions))

    companion object {
        fun of(name: String, trigger: Trigger, actions: List<Action>, undo: Boolean = true, id: Long = 0, enabled: Boolean = true) =
            Routine(
                id = id,
                name = name,
                enabled = enabled,
                trigger = RoutineCodec.encodeTrigger(trigger),
                actions = RoutineCodec.encodeActions(actions),
                undoOnEnd = undo,
            )
    }
}

/** JSON (de)serialization for triggers and actions; unknown entries are dropped. */
object RoutineCodec {

    fun encodeTrigger(t: Trigger): String = JSONObject().apply {
        when (t) {
            Trigger.Manual -> put("type", "manual")
            is Trigger.Time -> put("type", "time").put("start", t.start).put("end", t.end).put("days", t.days)
            is Trigger.AlarmDismissed -> {
                put("type", "alarmDismissed")
                t.alarmId?.let { put("alarmId", it) }
            }
            is Trigger.TagTapped -> {
                put("type", "tagTapped")
                t.uid?.let { put("uid", it) }
                put("name", t.name)
            }
        }
    }.toString()

    fun decodeTrigger(json: String): Trigger? {
        val o = runCatching { JSONObject(json) }.getOrNull() ?: return null
        return when (o.optString("type")) {
            "manual" -> Trigger.Manual
            "time" -> Trigger.Time(
                start = o.optInt("start", 0).coerceIn(0, 1439),
                end = o.optInt("end", Trigger.NO_END).let { if (it == Trigger.NO_END) it else it.coerceIn(0, 1439) },
                days = (o.optInt("days", 0b1111111) and 0b1111111).takeIf { it != 0 } ?: 0b1111111,
            )
            "alarmDismissed" -> Trigger.AlarmDismissed(if (o.has("alarmId")) o.optLong("alarmId") else null)
            "tagTapped" -> Trigger.TagTapped(
                uid = o.optString("uid").takeIf { o.has("uid") && it.isNotBlank() }?.take(64),
                name = o.optString("name").take(60),
            )
            else -> null
        }
    }

    fun encodeActions(list: List<Action>): String = JSONArray().apply {
        list.forEach { a ->
            put(JSONObject().apply {
                when (a) {
                    is Action.Dnd -> put("type", "dnd").put("on", a.on)
                    is Action.Ringer -> put("type", "ringer").put("mode", a.mode.name)
                    is Action.MediaVolume -> put("type", "mediaVolume").put("percent", a.percent)
                    is Action.AlarmGroupSwitch -> put("type", "alarmGroup").put("groupId", a.groupId).put("on", a.on)
                    is Action.Notify -> put("type", "notify").put("text", a.text)
                    Action.TodayBrief -> put("type", "todayBrief")
                    is Action.OpenApp -> put("type", "openApp").put("pkg", a.packageName)
                    is Action.OnDevice -> put("type", "onDevice").put("command", a.command.id).put("value", a.value)
                }
            })
        }
    }.toString()

    fun decodeActions(json: String): List<Action> {
        val arr = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            when (o.optString("type")) {
                "dnd" -> Action.Dnd(o.optBoolean("on", true))
                "ringer" -> Action.Ringer(
                    runCatching { RingerMode.valueOf(o.optString("mode")) }.getOrDefault(RingerMode.VIBRATE)
                )
                "mediaVolume" -> Action.MediaVolume(o.optInt("percent", 30).coerceIn(0, 100))
                "alarmGroup" -> Action.AlarmGroupSwitch(o.optLong("groupId"), o.optBoolean("on", true))
                "notify" -> o.optString("text").takeIf { it.isNotBlank() }?.let { Action.Notify(it.take(200)) }
                "todayBrief" -> Action.TodayBrief
                "openApp" -> o.optString("pkg").takeIf { it.isNotBlank() }?.let { Action.OpenApp(it) }
                "onDevice" -> DeviceCommand.of(o.optString("command"))?.let { c ->
                    val value = o.optString("value").take(500)
                    if (c.asks != null && value.isBlank()) null else Action.OnDevice(c, if (c.asks == null) "" else value)
                }
                else -> null
            }
        }
    }
}

@Dao
interface RoutineDao {
    @Query("SELECT * FROM routines ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<Routine>>

    @Query("SELECT * FROM routines")
    suspend fun getAll(): List<Routine>

    @Query("SELECT * FROM routines WHERE id = :id")
    suspend fun get(id: Long): Routine?

    @Upsert
    suspend fun upsert(routine: Routine): Long

    @Query("UPDATE routines SET lastRunAt = :at WHERE id = :id")
    suspend fun markRun(id: Long, at: Long)

    @Query("DELETE FROM routines WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM routines")
    suspend fun deleteAll()

    @Transaction
    suspend fun replaceAll(routines: List<Routine>) {
        deleteAll()
        routines.forEach { upsert(it) }
    }
}
