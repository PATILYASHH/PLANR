package com.exosynk.planr.routine

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import org.json.JSONObject

/**
 * What PLANR remembers about its routines while it isn't running itself: which ones run and since
 * when, how the phone was before each of them, what still waits, and what was stopped by hand.
 */
class Running(private val prefs: SharedPreferences) {

    constructor(context: Context) : this(context.getSharedPreferences(FILE, Context.MODE_PRIVATE))

    /** The routines that run, with when they started. 0 for one that PLANR 0.9.0 started. */
    fun since(): Map<Long, Long> = prefs.all.keys.filter { it.startsWith(ACTIVE) }
        .mapNotNull { it.removePrefix(ACTIVE).toLongOrNull() }
        .associateWith { record(it)?.optLong(SINCE) ?: 0 }

    fun isRunning(id: Long): Boolean = prefs.contains(ACTIVE + id)

    /** The ones that started after [id], the next one first. */
    fun laterThan(id: Long): List<Long> = since().let { all ->
        all.filter { (other, at) -> other != id && at > (all[id] ?: 0) }.entries.sortedBy { it.value }.map { it.key }
    }

    /** [id] starts, always a little later than the others: whoever started last keeps what several change. */
    fun start(id: Long, now: Long = System.currentTimeMillis()) =
        write(ACTIVE + id, JSONObject().put(SINCE, maxOf(now, (since().values.maxOrNull() ?: 0) + 1)).put(HALF, true).toString())

    /** All of its steps are done. */
    fun started(id: Long) = change(id) { it.remove(HALF) }

    /** PLANR was stopped while it did the steps, so some may be missing. */
    fun isHalf(id: Long): Boolean = record(id)?.optBoolean(HALF) == true

    /** How the phone was before [id] changed it. Null when it doesn't run. */
    fun before(id: Long): JSONObject? = if (isRunning(id)) (record(id) ?: JSONObject()).apply { remove(SINCE); remove(HALF) } else null

    fun put(id: Long, before: JSONObject) = change(id) { r ->
        (r.keys().asSequence().toList() - OWN).forEach(r::remove)
        before.keys().forEach { r.put(it, before.get(it)) }
    }

    fun forget(id: Long) = write(ACTIVE + id, null)

    /** The conditions that don't count yet, see [RoutineLogic.waitsAtFirst]. */
    fun waiting(id: Long): Set<Int> = prefs.getString(WAITING + id, null)?.split(',')?.mapNotNull { it.toIntOrNull() }?.toSet().orEmpty()

    fun setWaiting(id: Long, conditions: Set<Int>) = write(WAITING + id, conditions.sorted().joinToString(",").ifEmpty { null })

    /** Stopped by hand, until its conditions have been false once. */
    fun isStopped(id: Long): Boolean = prefs.contains(STOPPED + id)

    fun setStopped(id: Long, on: Boolean) = write(STOPPED + id, if (on) "yes" else null)

    fun forgetAllOf(id: Long) = listOf(ACTIVE, WAITING, STOPPED).forEach { write(it + id, null) }

    /** Calls [then] whenever something here changes, until the returned function is called. */
    fun onChange(then: () -> Unit): () -> Unit {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> then() }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        return { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    private fun record(id: Long): JSONObject? = prefs.getString(ACTIVE + id, null)?.let { runCatching { JSONObject(it) }.getOrNull() }

    private fun change(id: Long, how: (JSONObject) -> Unit) {
        if (isRunning(id)) write(ACTIVE + id, (record(id) ?: JSONObject()).also(how).toString())
    }

    /** On disk before the phone is changed: PLANR may be stopped at any time. */
    private fun write(key: String, value: String?) {
        if (prefs.getString(key, null) != value) prefs.edit(commit = true) { if (value == null) remove(key) else putString(key, value) }
    }

    private companion object {
        const val FILE = "routine_state"
        const val ACTIVE = "active:"
        const val WAITING = "waiting:"
        const val STOPPED = "stopped:"
        const val SINCE = "since"
        const val HALF = "half"
        val OWN = setOf(SINCE, HALF)
    }
}
