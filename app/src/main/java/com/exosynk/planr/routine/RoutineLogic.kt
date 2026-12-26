package com.exosynk.planr.routine

/** What conditions mean, alone and together. It only thinks; [RoutineEngine] does. */
object RoutineLogic {

    /** Whether [t] is so now. What PLANR doesn't know isn't: neither there nor away, neither connected nor not. */
    fun holds(t: Trigger, now: PhoneNow): Boolean = when (t) {
        is Trigger.Time -> RoutineTime.isInWindow(t, now.time)
        is Trigger.Place -> now.place(t) == t.there
        is Trigger.Bluetooth -> now.device(t.address) == t.connected
        is Trigger.Wifi -> now.network(t.name) == t.connected
        is Trigger.Power -> now.plugged == t.plugged
        is Trigger.AlarmDismissed, is Trigger.TagTapped, Trigger.Manual, is Trigger.Several -> false
    }

    /** Whether the routine should be running. [waiting] are the conditions that don't count yet, see [waitsAtFirst]. */
    fun shouldRun(t: Trigger, now: PhoneNow, waiting: Set<Int> = emptySet()): Boolean {
        val so = t.conditions.mapIndexed { i, c -> i !in waiting && holds(c, now) }
        return if (t.needsAll) so.isNotEmpty() && so.all { it } else so.any { it }
    }

    /** Whether [moment] starts the routine. If it needs all of its conditions, the others have to be true then. */
    fun startsAt(t: Trigger, moment: Moment, now: PhoneNow, waiting: Set<Int> = emptySet()): Boolean {
        val (happens, others) = t.conditions.withIndex().partition { (_, c) -> isIt(c, moment) }
        return happens.isNotEmpty() && (!t.needsAll || others.all { (i, c) -> i !in waiting && holds(c, now) })
    }

    private fun isIt(t: Trigger, moment: Moment): Boolean = when (moment) {
        is Moment.AlarmStopped -> t is Trigger.AlarmDismissed && (t.alarmId == null || t.alarmId == moment.alarmId)
        is Moment.Clock -> t is Trigger.Time && RoutineTime.happensAt(t, moment.at)
        is Moment.TagTapped -> t is Trigger.TagTapped && (t.uid == null || t.uid == moment.uid)
    }

    /**
     * Which conditions don't count yet when a routine is new or was just switched on: "you leave",
     * "disconnects" and "unplugged" only after you have been there, connected or plugged in. Otherwise
     * "Leaving home" would run as soon as it is saved on the way to somewhere.
     */
    fun waitsAtFirst(t: Trigger, now: PhoneNow): Set<Int> = stillWaits(t, now, t.conditions.indices.filter { opposite(t.conditions[it]) != null }.toSet())

    /** What is left of [waiting] now. */
    fun stillWaits(t: Trigger, now: PhoneNow, waiting: Set<Int>): Set<Int> =
        waiting.filter { i -> t.conditions.getOrNull(i)?.let(::opposite)?.let { !holds(it, now) } == true }.toSet()

    /** Whether plugging the charger in or out could change anything now. */
    fun asksForTheCharger(t: Trigger, now: PhoneNow, waiting: Set<Int>): Boolean {
        val chargers = t.conditions.withIndex().filter { it.value is Trigger.Power }
        return chargers.any { it.index in waiting } ||
            (chargers.isNotEmpty() && shouldRun(t, now.copy(plugged = true), waiting) != shouldRun(t, now.copy(plugged = false), waiting))
    }

    /** What has to be true before this can be: null for what can be at once. */
    private fun opposite(t: Trigger): Trigger? = when {
        t is Trigger.Place && !t.there -> t.copy(there = true)
        t is Trigger.Bluetooth && !t.connected -> t.copy(connected = true)
        t is Trigger.Wifi && !t.connected -> t.copy(connected = true)
        t is Trigger.Power && !t.plugged -> t.copy(plugged = true)
        else -> null
    }

    /** Why the conditions of [t] can never be true together. Null if they can. */
    fun clash(t: Trigger): String? =
        if (t.needsAll && t.conditions.count { !it.lasts } > 1) "Two moments can't happen together. Choose Any of these, or give the time an end." else null

    /** What has to be done before [r] can be saved. Null when nothing is missing. */
    fun missing(r: Routine): String? {
        val t = r.parsedTrigger
        val steps = r.parsedActions
        return when {
            r.name.isBlank() -> "Give it a name."
            t != Trigger.Manual && t.conditions.isEmpty() -> "Add a condition: when should it run?"
            t.conditions.any { it is Trigger.Place && it.id.isEmpty() } -> "Choose the place."
            t.conditions.any { it is Trigger.Bluetooth && it.address.isEmpty() } -> "Choose the device."
            t.conditions.any { it is Trigger.Wifi && it.name.isEmpty() } -> "Choose the network."
            clash(t) != null -> clash(t)
            steps.isEmpty() -> "Add a step: what should happen?"
            steps.any { it is Action.ConnectDevice && it.address.isEmpty() } -> "Choose the device."
            steps.any { it is Action.JoinWifi && it.name.isEmpty() } -> "Choose the network."
            else -> null
        }
    }
}
