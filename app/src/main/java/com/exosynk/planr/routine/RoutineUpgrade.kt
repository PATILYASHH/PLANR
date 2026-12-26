package com.exosynk.planr.routine

import org.json.JSONArray
import org.json.JSONObject

/**
 * Routines saved by a PLANR that still had Habit (up to 0.8), on the phone or in a backup.
 * What used to start some of them needed Habit's accessibility service, and some steps
 * switched Habit itself. Those routines stay, run by hand, with the steps that still exist.
 */
object RoutineUpgrade {

    private val GONE_TRIGGERS = setOf(
        "charging", "batteryLow", "headphones", "appOpened", "offGridStarted", "offGridEnded", "focusFinished",
    )
    private val GONE_ACTIONS = setOf("offGrid", "focus", "gateway")

    /** True if what started this routine no longer exists. */
    fun lostTrigger(triggerJson: String): Boolean =
        runCatching { JSONObject(triggerJson).optString("type") }.getOrNull() in GONE_TRIGGERS

    /** The routine as this PLANR can run it, or null if it already can. */
    fun convert(r: Routine): Routine? {
        val lostTrigger = lostTrigger(r.trigger)
        val lostStep = types(r.actions).any { it in GONE_ACTIONS }
        if (!lostTrigger && !lostStep) return null
        return r.copy(
            trigger = if (lostTrigger) RoutineCodec.encodeTrigger(Trigger.Manual) else r.trigger,
            // Decoding drops steps this version doesn't know.
            actions = if (lostStep) RoutineCodec.encodeActions(r.parsedActions) else r.actions,
        )
    }

    private fun types(actionsJson: String): List<String> {
        val steps = runCatching { JSONArray(actionsJson) }.getOrNull() ?: return emptyList()
        return (0 until steps.length()).mapNotNull { steps.optJSONObject(it)?.optString("type") }
    }
}
