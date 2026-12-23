package com.exosynk.planr

import android.app.Application
import androidx.core.content.edit
import com.exosynk.planr.alarm.AlarmScheduler
import com.exosynk.planr.data.AppsRepository
import com.exosynk.planr.reminder.Reminders
import com.exosynk.planr.routine.RoutineEngine
import com.exosynk.planr.routine.RoutineEvent
import com.exosynk.planr.routine.RoutineScheduler
import com.exosynk.planr.data.DailyCounters
import com.exosynk.planr.data.FocusStore
import com.exosynk.planr.data.OffGridStore
import com.exosynk.planr.data.Progression
import com.exosynk.planr.data.ProgressStore
import com.exosynk.planr.data.SettingsStore
import com.exosynk.planr.data.StatsRepository
import com.exosynk.planr.data.db.PlanrDatabase
import com.exosynk.planr.engine.Notifier
import com.exosynk.planr.engine.UsageHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch

/** Application + tiny service locator (no DI framework needed at this size). */
class PlanrApp : Application() {

    lateinit var db: PlanrDatabase
        private set
    lateinit var offGrid: OffGridStore
        private set
    lateinit var apps: AppsRepository
        private set
    lateinit var usage: UsageHelper
        private set
    lateinit var focus: FocusStore
        private set
    lateinit var settings: SettingsStore
        private set
    lateinit var counters: DailyCounters
        private set
    lateinit var progress: ProgressStore
        private set
    lateinit var stats: StatsRepository
        private set

    /** Long-lived scope for writes that must outlive a screen. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        com.exosynk.planr.data.CrashLog.install(this)
        instance = this
        db = PlanrDatabase.build(this)
        offGrid = OffGridStore(this)
        apps = AppsRepository(this)
        usage = UsageHelper(this)
        focus = FocusStore(this)
        settings = SettingsStore(this)
        counters = DailyCounters(this)
        progress = ProgressStore(this)
        stats = StatsRepository(db, usage)

        Notifier.createChannels(this)
        progress.onUnlocked = { Notifier.achievements(this, it) }
        focus.onFocusBlockDone = { minutes -> progress.update { Progression.focusBlockDone(it, minutes) } }
        focus.onSessionDone = { RoutineEngine.post(RoutineEvent.FocusFinished) }
        seedProgressFromHistory()
        // Re-register alarms, reminders and routine timers (also covers app updates and data restores).
        appScope.launch { rescheduleEverything(this@PlanrApp) }
        watchChanges()
        if (settings.current.xpencDues) com.exosynk.planr.connect.XpencDues.watch(this)
        if (com.exosynk.planr.connect.PlanrAi.isOn(this)) com.exosynk.planr.connect.PlanrAi.watch(this)
    }

    /** Upgrading from v0.2: give credit for Off-Grid sessions completed before XP existed. */
    private fun seedProgressFromHistory() {
        val prefs = getSharedPreferences("progress", MODE_PRIVATE)
        if (prefs.getBoolean("seeded", false)) return
        appScope.launch {
            val sessions = db.offGridDao().getAll().filter { it.endedAt != null }
            if (sessions.isNotEmpty()) {
                progress.update { start ->
                    sessions.fold(start) { s, session ->
                        Progression.offGridFinished(
                            s,
                            completed = !session.endedEarly,
                            minutes = ((session.plannedEndAt - session.startedAt) / 60_000L).toInt(),
                            scheduled = session.scheduleId != null,
                        )
                    }
                }
            }
            prefs.edit { putBoolean("seeded", true) }
        }
    }

    /**
     * Keeps everything in step: whenever saved data changes, widgets refresh at once
     * and the sync folder gets a fresh backup shortly after.
     */
    @OptIn(kotlinx.coroutines.FlowPreview::class)
    private fun watchChanges() {
        val changes = kotlinx.coroutines.flow.merge(
            db.alarmDao().observeAll(), db.alarmGroupDao().observeAll(), db.reminderDao().observeAll(),
            db.reminderCategoryDao().observeAll(), db.noteDao().observeAll(), db.routineDao().observeAll(),
            db.shieldDao().observeAll(), db.scheduleDao().observeAll(), settings.state,
        )
        appScope.launch {
            var first = true
            changes.debounce(1_500).collect {
                // The first emission is just the initial load, not a change.
                if (first) { first = false; return@collect }
                com.exosynk.planr.data.AutoBackup.markDirty(this@PlanrApp)
                com.exosynk.planr.ui.widget.PlanrWidget.refresh(this@PlanrApp)
            }
        }
        appScope.launch {
            changes.debounce(30_000).collect {
                runCatching { com.exosynk.planr.data.AutoBackup.runIfDue(this@PlanrApp) }
                // What AI apps may read, when the user turned that on.
                runCatching { com.exosynk.planr.connect.PlanrAi.publish(this@PlanrApp) }
            }
        }
    }

    companion object {
        lateinit var instance: PlanrApp
            private set

        suspend fun rescheduleEverything(context: android.content.Context) {
            runCatching { AlarmScheduler.rescheduleAll(context) }
            runCatching { Reminders.rescheduleAll(context) }
            runCatching { RoutineScheduler.rescheduleAll(context) }
        }
    }
}
