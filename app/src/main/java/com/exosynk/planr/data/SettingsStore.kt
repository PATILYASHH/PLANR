package com.exosynk.planr.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet

/** The three looks PLANR shares with XPENC. */
enum class ThemeStyle(val title: String, val blurb: String) {
    CLASSIC("Classic", "Clean and monochrome"),
    NOIR("Noir", "Heavy type and ink outlines"),
    GLASS("Glass", "Frosted cards on black"),
}

/** Light or dark, for the looks that have both. */
enum class ThemeMode(val title: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }

data class PlanrSettings(
    val themeStyle: ThemeStyle = ThemeStyle.CLASSIC,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,

    /** Show the phone's calendar events on Today (needs READ_CALENDAR). */
    val deviceCalendar: Boolean = false,

    /** Today's offer to show them was answered, so it isn't made again. */
    val calendarAsked: Boolean = false,

    /** Daily auto-backup to a folder the user picked (SAF tree URI; null = off). */
    val autoBackupFolder: String? = null,

    /**
     * XPENC's dues — Auto rules, loan EMIs, card bills, money lent — passed on
     * by CONECTR, as reminders. On by default: it only reads CONECTR on the
     * phone, and does nothing until both apps are there.
     */
    val xpencDues: Boolean = true,
)

class SettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<PlanrSettings> = _state.asStateFlow()

    val current: PlanrSettings get() = _state.value

    fun edit(transform: (PlanrSettings) -> PlanrSettings) = write(_state.updateAndGet(transform))

    private fun write(s: PlanrSettings) = prefs.edit(commit = true) {
        putString("style", s.themeStyle.name)
        putString("theme", s.themeMode.name)
        putString("backupFolder", s.autoBackupFolder)
        putBoolean("deviceCal", s.deviceCalendar)
        putBoolean("calendarAsked", s.calendarAsked)
        // Not "xpencDues": that was saved off on every install before the default turned on.
        putBoolean("xpencDuesOn", s.xpencDues)
    }

    private fun read(): PlanrSettings {
        val d = PlanrSettings()
        return PlanrSettings(
            themeStyle = ThemeStyle.entries.firstOrNull { it.name == prefs.getString("style", null) } ?: d.themeStyle,
            themeMode = ThemeMode.entries.firstOrNull { it.name == prefs.getString("theme", null) } ?: d.themeMode,
            deviceCalendar = prefs.getBoolean("deviceCal", d.deviceCalendar),
            calendarAsked = prefs.getBoolean("calendarAsked", d.calendarAsked),
            autoBackupFolder = prefs.getString("backupFolder", null),
            xpencDues = prefs.getBoolean("xpencDuesOn", d.xpencDues),
        )
    }

    companion object {
        const val PREFS = "settings"
    }
}
