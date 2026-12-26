package com.exosynk.planr.routine

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.exosynk.planr.time.EVERY_DAY
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject

/** When a routine runs: one condition, or [Several] together. Some last, others are only a moment. */
sealed interface Trigger {
    /** Run by hand, with a button. It stands alone. */
    data object Manual : Trigger

    /** At [start], in minutes of the day. It lasts if there is an [end], or if it is [allDay]. */
    data class Time(val start: Int, val end: Int = NO_END, val days: Int = EVERY_DAY, val allDay: Boolean = false) : Trigger

    /** When an alarm is stopped ([alarmId] null = any alarm). */
    data class AlarmDismissed(val alarmId: Long? = null) : Trigger

    /** Within [metres] of a place that ExoMaps keeps, or not [there]. An empty [id] is still to be chosen. */
    data class Place(val id: String, val name: String, val there: Boolean = true, val metres: Int = 150) : Trigger

    /** While a paired device is [connected], or isn't. An empty [address] is still to be chosen. */
    data class Bluetooth(val address: String, val name: String, val connected: Boolean = true) : Trigger

    /** While the phone is on the network [name], or isn't. An empty one is still to be chosen. */
    data class Wifi(val name: String, val connected: Boolean = true) : Trigger

    /** While the charger is in, or isn't. */
    data class Power(val plugged: Boolean = true) : Trigger

    /**
     * When an NFC tag is tapped in ORBTR ([uid] null = any tag that tells PLANR). [name] is the
     * tag's name in ORBTR when it was chosen, for when ORBTR can't be asked.
     */
    data class TagTapped(val uid: String? = null, val name: String = "") : Trigger

    /** [all] of the [parts], or any of them. None at all is still to be filled in, and never runs. */
    data class Several(val all: Boolean, val parts: List<Trigger>) : Trigger

    /** Whether it is true for a while, so that a routine can also end, or only happens. */
    val lasts: Boolean
        get() = when (this) {
            Manual, is AlarmDismissed, is TagTapped -> false
            is Time -> allDay || (end != NO_END && end != start)
            is Place, is Bluetooth, is Wifi, is Power -> true
            is Several -> if (all) parts.isNotEmpty() && parts.all { it.lasts } else parts.any { it.lasts }
        }

    /** Each on its own. None if it is run by hand. */
    val conditions: List<Trigger>
        get() = when (this) {
            Manual -> emptyList()
            is Several -> parts
            else -> listOf(this)
        }

    /** False only if one of several is enough. */
    val needsAll: Boolean get() = this !is Several || all

    companion object {
        const val NO_END = -1
    }
}

/** [conditions] as what a routine has. One alone is not a group, and by hand rules out the others. */
fun triggerOf(conditions: List<Trigger>, all: Boolean): Trigger = when {
    Trigger.Manual in conditions -> Trigger.Manual
    conditions.size == 1 -> conditions.single()
    else -> Trigger.Several(all, conditions)
}

enum class RingerMode(val title: String) { SOUND("Sound on"), VIBRATE("Vibrate only"), SILENT("Sound off") }

/** One step of a routine. */
sealed interface Action {
    /** Android lets only a helper switch it [bySelf]. Otherwise it takes one tap. */
    data class Wifi(val on: Boolean, val bySelf: Boolean = false) : Action

    /** The password is kept apart from the routine, by WifiJoin. The phone may [leave] it again when the routine ends. */
    data class JoinWifi(val name: String, val leave: Boolean = true) : Action

    /** As [Wifi]. */
    data class Bluetooth(val on: Boolean, val bySelf: Boolean = false) : Action
    data class ConnectDevice(val address: String, val name: String) : Action
    data class Dnd(val on: Boolean) : Action
    data class Ringer(val mode: RingerMode) : Action
    data class MediaVolume(val percent: Int) : Action

    /** As the phone's own slider has it, which is not half as bright at 50%. */
    data class Brightness(val percent: Int) : Action
    data class AutoRotate(val on: Boolean) : Action
    data class AlarmGroupSwitch(val groupId: Long, val on: Boolean) : Action
    data class Notify(val text: String) : Action

    /** Notification with today's alarms and reminders. */
    data object TodayBrief : Action
    data class OpenApp(val packageName: String) : Action

    /** Hands [command] to ORBTR, which runs it on the computer paired with this phone. */
    data class OnDevice(val command: DeviceCommand, val value: String = "") : Action

    /** Sets something that can be put back when the routine ends, instead of only happening. */
    val isUndoable: Boolean get() = this !is Notify && this != TodayBrief && this !is OpenApp && this !is OnDevice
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
    /** Put back what it changed when it ends. */
    val undoOnEnd: Boolean = true,
    val lastRunAt: Long = 0,
) {
    val parsedTrigger: Trigger get() = RoutineCodec.decodeTrigger(trigger) ?: Trigger.Manual
    val parsedActions: List<Action> get() = RoutineCodec.decodeActions(actions)

    /** Whether PLANR 0.9 knows everything in it. */
    val isKnownTo09: Boolean
        get() {
            fun known(t: Trigger) = t == Trigger.Manual || t is Trigger.AlarmDismissed || (t is Trigger.Time && !t.allDay)
            fun known(a: Action) = when (a) {
                is Action.Wifi, is Action.JoinWifi, is Action.Bluetooth, is Action.ConnectDevice, is Action.Brightness, is Action.AutoRotate,
                is Action.OnDevice -> false
                else -> true
            }
            return known(parsedTrigger) && parsedActions.all(::known)
        }

    /** Whether it is on once it starts with [trigger]. One that was run by hand had no switch, so nobody could see that it was off. */
    fun isOnWith(trigger: Trigger): Boolean = enabled || (trigger != Trigger.Manual && parsedTrigger == Trigger.Manual)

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

/** JSON for conditions and steps. Steps that aren't known are left out. */
object RoutineCodec {

    fun encodeTrigger(t: Trigger): String = json(t).toString()

    private fun json(t: Trigger): JSONObject = JSONObject().apply {
        when (t) {
            Trigger.Manual -> put("type", "manual")
            is Trigger.Time -> {
                put("type", "time").put("start", t.start).put("end", t.end).put("days", t.days)
                if (t.allDay) put("allDay", true)
            }
            is Trigger.AlarmDismissed -> {
                put("type", "alarmDismissed")
                t.alarmId?.let { put("alarmId", it) }
            }
            is Trigger.Place -> put("type", "place").put("id", t.id).put("name", t.name).put("there", t.there).put("metres", t.metres)
            is Trigger.Bluetooth -> put("type", "bluetooth").put("address", t.address).put("name", t.name).put("connected", t.connected)
            is Trigger.Wifi -> put("type", "wifi").put("name", t.name).put("connected", t.connected)
            is Trigger.Power -> put("type", "power").put("plugged", t.plugged)
            is Trigger.TagTapped -> {
                put("type", "tagTapped").put("name", t.name)
                t.uid?.let { put("uid", it) }
            }
            is Trigger.Several -> put("type", "several").put("all", t.all).put("parts", JSONArray().apply { t.parts.forEach { put(json(it)) } })
        }
    }

    /** Null if any of it isn't known: without one of its conditions a routine would start when it shouldn't. */
    fun decodeTrigger(json: String): Trigger? {
        val o = runCatching { JSONObject(json) }.getOrNull() ?: return null
        return when (o.optString("type")) {
            "manual" -> Trigger.Manual
            "several" -> {
                val parts = o.optJSONArray("parts") ?: return null
                Trigger.Several(o.optBoolean("all", true), (0 until parts.length()).map { condition(parts.optJSONObject(it) ?: return null) ?: return null })
            }
            else -> condition(o)
        }
    }

    private fun condition(o: JSONObject): Trigger? = when (o.optString("type")) {
        "time" -> {
            val days = (o.optInt("days", EVERY_DAY) and EVERY_DAY).takeIf { it != 0 } ?: EVERY_DAY
            if (o.optBoolean("allDay")) Trigger.Time(0, days = days, allDay = true) else Trigger.Time(
                start = o.optInt("start", 0).coerceIn(0, 1439),
                end = o.optInt("end", Trigger.NO_END).let { if (it == Trigger.NO_END) it else it.coerceIn(0, 1439) },
                days = days,
            )
        }
        "alarmDismissed" -> Trigger.AlarmDismissed(if (o.has("alarmId")) o.optLong("alarmId") else null)
        "place" -> Trigger.Place(
            o.optString("id").take(LONGEST_ID), o.optString("name").take(LONGEST_NAME),
            o.optBoolean("there", true), o.optInt("metres", 150).coerceIn(CLOSEST, FARTHEST),
        )
        "bluetooth" -> Trigger.Bluetooth(o.optString("address").take(LONGEST_ID), o.optString("name").take(LONGEST_NAME), o.optBoolean("connected", true))
        "wifi" -> Trigger.Wifi(o.optString("name").take(LONGEST_NAME), o.optBoolean("connected", true))
        "power" -> Trigger.Power(o.optBoolean("plugged", true))
        "tagTapped" -> Trigger.TagTapped(
            o.optString("uid").takeIf { o.has("uid") && it.isNotBlank() }?.take(LONGEST_ID),
            o.optString("name").take(LONGEST_NAME),
        )
        else -> null
    }

    fun encodeActions(list: List<Action>): String = JSONArray().apply {
        list.forEach { a ->
            put(JSONObject().apply {
                when (a) {
                    is Action.Wifi -> put("type", "wifi").put("on", a.on).put("bySelf", a.bySelf)
                    is Action.JoinWifi -> put("type", "joinWifi").put("name", a.name).put("leave", a.leave)
                    is Action.Bluetooth -> put("type", "bluetooth").put("on", a.on).put("bySelf", a.bySelf)
                    is Action.ConnectDevice -> put("type", "connectDevice").put("address", a.address).put("name", a.name)
                    is Action.Dnd -> put("type", "dnd").put("on", a.on)
                    is Action.Ringer -> put("type", "ringer").put("mode", a.mode.name)
                    is Action.MediaVolume -> put("type", "mediaVolume").put("percent", a.percent)
                    is Action.Brightness -> put("type", "brightness").put("percent", a.percent)
                    is Action.AutoRotate -> put("type", "autoRotate").put("on", a.on)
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
                "wifi" -> Action.Wifi(o.optBoolean("on", true), o.optBoolean("bySelf"))
                "joinWifi" -> Action.JoinWifi(o.optString("name").take(LONGEST_NAME), o.optBoolean("leave", true))
                "bluetooth" -> Action.Bluetooth(o.optBoolean("on", true), o.optBoolean("bySelf"))
                "connectDevice" -> Action.ConnectDevice(o.optString("address").take(LONGEST_ID), o.optString("name").take(LONGEST_NAME))
                "dnd" -> Action.Dnd(o.optBoolean("on", true))
                "ringer" -> Action.Ringer(
                    runCatching { RingerMode.valueOf(o.optString("mode")) }.getOrDefault(RingerMode.VIBRATE)
                )
                "mediaVolume" -> Action.MediaVolume(o.optInt("percent", 30).coerceIn(0, 100))
                "brightness" -> Action.Brightness(o.optInt("percent", 50).coerceIn(0, 100))
                "autoRotate" -> Action.AutoRotate(o.optBoolean("on", true))
                "alarmGroup" -> Action.AlarmGroupSwitch(o.optLong("groupId"), o.optBoolean("on", true))
                "notify" -> o.optString("text").takeIf { it.isNotBlank() }?.let { Action.Notify(it.take(200)) }
                "todayBrief" -> Action.TodayBrief
                "openApp" -> o.optString("pkg").takeIf { it.isNotBlank() }?.let { Action.OpenApp(it) }
                "onDevice" -> DeviceCommand.of(o.optString("command"))?.let { c ->
                    val value = o.optString("value").trim().take(500)
                    if (c.asks != null && value.isEmpty()) null else Action.OnDevice(c, if (c.asks == null) "" else value)
                }
                else -> null
            }
        }
    }

    /** How close to a place still counts as there, in metres. */
    const val CLOSEST = 100
    const val FARTHEST = 1000

    private const val LONGEST_ID = 100
    private const val LONGEST_NAME = 100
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
