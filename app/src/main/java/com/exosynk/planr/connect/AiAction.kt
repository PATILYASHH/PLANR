package com.exosynk.planr.connect

/** What the person decides on together. Lists belong to the reminders, groups to the alarms. */
enum class AiKind(val title: String) { REMINDERS("Reminders"), ALARMS("Alarms"), ROUTINES("Routines"), NOTES("Notes") }

/**
 * Everything an AI app can suggest. PLANR, CONECTR and its server have agreed on the [id]s, so they never change.
 *
 * @param kind null for what always asks.
 */
enum class AiAction(val kind: AiKind?, val deletes: Boolean = false) {
    ADD_REMINDER(AiKind.REMINDERS),
    UPDATE_REMINDER(AiKind.REMINDERS),
    COMPLETE_REMINDER(AiKind.REMINDERS),
    REOPEN_REMINDER(AiKind.REMINDERS),
    DELETE_REMINDER(AiKind.REMINDERS, deletes = true),
    ADD_LIST(AiKind.REMINDERS),
    UPDATE_LIST(AiKind.REMINDERS),
    DELETE_LIST(AiKind.REMINDERS, deletes = true),

    ADD_ALARM(AiKind.ALARMS),
    UPDATE_ALARM(AiKind.ALARMS),
    SET_ALARM_ENABLED(AiKind.ALARMS),
    SKIP_ALARM(AiKind.ALARMS),
    DELETE_ALARM(AiKind.ALARMS, deletes = true),
    ADD_ALARM_GROUP(AiKind.ALARMS),
    UPDATE_ALARM_GROUP(AiKind.ALARMS),
    SET_ALARM_GROUP_ENABLED(AiKind.ALARMS),
    DELETE_ALARM_GROUP(AiKind.ALARMS, deletes = true),

    ADD_ROUTINE(AiKind.ROUTINES),
    UPDATE_ROUTINE(AiKind.ROUTINES),
    SET_ROUTINE_ENABLED(AiKind.ROUTINES),
    RUN_ROUTINE(AiKind.ROUTINES),
    STOP_ROUTINE(AiKind.ROUTINES),
    DELETE_ROUTINE(AiKind.ROUTINES, deletes = true),

    ADD_NOTE(AiKind.NOTES),
    UPDATE_NOTE(AiKind.NOTES),
    APPEND_NOTE(AiKind.NOTES),
    PIN_NOTE(AiKind.NOTES),
    ARCHIVE_NOTE(AiKind.NOTES),
    DELETE_NOTE(AiKind.NOTES, deletes = true),

    SET_LOOK(kind = null);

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
}
