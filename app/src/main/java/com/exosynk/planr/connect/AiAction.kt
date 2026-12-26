package com.exosynk.planr.connect

/** What the person decides on together. Lists belong to the reminders, groups to the alarms. */
enum class AiKind(val title: String) { REMINDERS("Reminders"), ALARMS("Alarms"), ROUTINES("Routines"), NOTES("Notes") }

/**
 * Everything an AI app can suggest. PLANR, CONECTR and its server have agreed on the [id]s, so they never change.
 *
 * @param title what a suggestion is headed with, as far as that is known without looking closer.
 * @param kind null for what always asks.
 */
enum class AiAction(val title: String, val kind: AiKind?, val deletes: Boolean = false) {
    ADD_REMINDER("New reminder", AiKind.REMINDERS),
    UPDATE_REMINDER("Change a reminder", AiKind.REMINDERS),
    COMPLETE_REMINDER("Mark as done", AiKind.REMINDERS),
    REOPEN_REMINDER("Mark as not done", AiKind.REMINDERS),
    DELETE_REMINDER("Delete a reminder", AiKind.REMINDERS, deletes = true),
    ADD_LIST("New list", AiKind.REMINDERS),
    UPDATE_LIST("Change a list", AiKind.REMINDERS),
    DELETE_LIST("Delete a list", AiKind.REMINDERS, deletes = true),

    ADD_ALARM("New alarm", AiKind.ALARMS),
    UPDATE_ALARM("Change an alarm", AiKind.ALARMS),
    SET_ALARM_ENABLED("Turn an alarm on or off", AiKind.ALARMS),
    SKIP_ALARM("Skip an alarm once", AiKind.ALARMS),
    DELETE_ALARM("Delete an alarm", AiKind.ALARMS, deletes = true),
    ADD_ALARM_GROUP("New alarm group", AiKind.ALARMS),
    UPDATE_ALARM_GROUP("Change an alarm group", AiKind.ALARMS),
    SET_ALARM_GROUP_ENABLED("Turn an alarm group on or off", AiKind.ALARMS),
    DELETE_ALARM_GROUP("Delete an alarm group", AiKind.ALARMS, deletes = true),

    ADD_ROUTINE("New routine", AiKind.ROUTINES),
    UPDATE_ROUTINE("Change a routine", AiKind.ROUTINES),
    SET_ROUTINE_ENABLED("Turn a routine on or off", AiKind.ROUTINES),
    RUN_ROUTINE("Run a routine now", AiKind.ROUTINES),
    STOP_ROUTINE("Stop a routine", AiKind.ROUTINES),
    DELETE_ROUTINE("Delete a routine", AiKind.ROUTINES, deletes = true),

    ADD_NOTE("New note", AiKind.NOTES),
    UPDATE_NOTE("Change a note", AiKind.NOTES),
    APPEND_NOTE("Add to a note", AiKind.NOTES),
    PIN_NOTE("Pin a note to the top", AiKind.NOTES),
    ARCHIVE_NOTE("Archive a note", AiKind.NOTES),
    DELETE_NOTE("Delete a note", AiKind.NOTES, deletes = true),

    SET_LOOK("Change the look", kind = null);

    val id: String = name.lowercase()

    companion object {
        /** Null for what this PLANR doesn't know. */
        fun of(id: String): AiAction? = entries.firstOrNull { it.id == id }
    }
}

/**
 * What the person lets AI apps do and see.
 *
 * @param without what may happen without asking.
 * @param reminders whether they see the reminders and notes.
 * @param alarms whether they see the alarms and routines.
 * @param names whether they see what places, networks and devices are called.
 */
data class AiChoices(val without: Set<AiKind> = emptySet(), val reminders: Boolean = true, val alarms: Boolean = false, val names: Boolean = false) {

    /** Deleting always asks, whatever was chosen, and so does the look of the whole app. */
    fun asksFirst(a: AiAction): Boolean = a.deletes || a.kind == null || a.kind !in without

    /** So does what PLANR doesn't know, and a step on a computer: whoever tricks an AI app could have it open any page there. */
    fun asksFirst(s: PlanrAi.Suggestion): Boolean = AiAction.of(s.action)?.let(::asksFirst) != false || AiRoutine.usesAComputer(s.payload)
}
