package com.exosynk.planr

import android.app.Application
import android.content.res.Configuration
import com.exosynk.planr.alarm.AlarmScheduler
import com.exosynk.planr.data.AppsRepository
import com.exosynk.planr.reminder.Reminders
import com.exosynk.planr.routine.RoutineScheduler
import com.exosynk.planr.data.SettingsStore
import com.exosynk.planr.data.db.PlanrDatabase
import com.exosynk.planr.engine.HourlyJob
import com.exosynk.planr.engine.Notifier
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch

/** Application + tiny service locator (no DI framework needed at this size). */
class PlanrApp : Application() {

    lateinit var db: PlanrDatabase
        private set
    lateinit var apps: AppsRepository
        private set
    lateinit var settings: SettingsStore
        private set

    /** Long-lived scope for writes that must outlive a screen. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        com.exosynk.planr.data.CrashLog.install(this)
        instance = this
        db = PlanrDatabase.build(this)
        apps = AppsRepository(this)
        settings = SettingsStore(this)

        Notifier.createChannels(this)
        HourlyJob.schedule(this)
        // Re-register alarms, reminders and routine timers (also covers app updates and data restores).
        appScope.launch(STARTING) { startUp(this@PlanrApp) }
        watchChanges()
        if (settings.current.xpencDues) com.exosynk.planr.connect.XpencDues.watch(this)
        if (com.exosynk.planr.connect.PlanrAi.isOn(this)) com.exosynk.planr.connect.PlanrAi.watch(this)
    }

    /** Light or dark, the size of text, the language: widgets are written for all of these. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        com.exosynk.planr.ui.widget.PlanrWidget.refresh(this)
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
            settings.state,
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

        internal val STARTING = CoroutineName("starting")

        /** An update tidies up first, so that only what this PLANR can still run is registered. */
        suspend fun startUp(app: PlanrApp) {
            runCatching { HabitCleanup.run(app) }
            rescheduleEverything(app)
        }

        suspend fun rescheduleEverything(context: android.content.Context) {
            runCatching { AlarmScheduler.rescheduleAll(context) }
            runCatching { Reminders.rescheduleAll(context) }
            runCatching { RoutineScheduler.rescheduleAll(context) }
        }
    }
}
