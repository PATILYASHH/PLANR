package com.exosynk.planr

import android.app.NotificationManager
import android.content.Context
import androidx.core.content.edit
import com.exosynk.planr.data.SettingsStore
import com.exosynk.planr.routine.RoutineEngine
import com.exosynk.planr.routine.RoutineUpgrade
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The first start after updating from a PLANR that still had Habit (up to 0.8): ends what
 * Habit left switched on, keeps its routines as far as they can still run, and deletes what
 * it saved. The database drops its own tables. Runs once.
 */
object HabitCleanup {

    internal const val DONE = "habitGone"

    private val FILES = listOf("offgrid", "offgrid_scheduler", "focus", "progress", "daily_counters", WIND_DOWN)
    private val SETTINGS = listOf(
        "gw", "gwList", "gwPause", "gwPass", "emQuota", "emMin",
        "ld", "ldStart", "ldEnd", "ldDays", "ldSettings",
        "wd", "wdStart", "wdEnd", "wdDnd", "eye",
        "dynamic", "xpencDues",
    )
    private val CHANNELS = listOf("reminders", "progress")

    private const val WIND_DOWN = "routines"
    private val mutex = Mutex()

    suspend fun run(app: PlanrApp) = mutex.withLock {
        val settings = app.getSharedPreferences(SettingsStore.PREFS, Context.MODE_PRIVATE)
        if (settings.getBoolean(DONE, false)) return@withLock

        keepRoutines(app)
        endWindDown(app)
        FILES.forEach { app.deleteSharedPreferences(it) }
        app.getSystemService(NotificationManager::class.java)?.let { nm -> CHANNELS.forEach(nm::deleteNotificationChannel) }
        settings.edit(commit = true) {
            SETTINGS.forEach { remove(it) }
            putBoolean(DONE, true)
        }
    }

    private suspend fun keepRoutines(app: PlanrApp) {
        app.db.routineDao().getAll().forEach { old ->
            val new = RoutineUpgrade.convert(old) ?: return@forEach
            // Nothing would end it any more, so end it now if it's running.
            if (RoutineUpgrade.lostTrigger(old.trigger)) RoutineEngine.putBack(app, old)
            app.db.routineDao().upsert(new)
        }
    }

    /** Wind Down turned Do Not Disturb on until morning, and nothing is left to turn it off. */
    private suspend fun endWindDown(app: PlanrApp) {
        if (!app.getSharedPreferences(WIND_DOWN, Context.MODE_PRIVATE).getBoolean("dndByUs", false)) return
        if (!RoutineEngine.takeOverSilence(app)) RoutineEngine.endSilence(app)
    }
}
