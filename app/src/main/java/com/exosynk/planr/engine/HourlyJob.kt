package com.exosynk.planr.engine

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.connect.XpencDues
import com.exosynk.planr.data.AutoBackup
import com.exosynk.planr.routine.RoutineEngine
import com.exosynk.planr.routine.RoutineEvent
import com.exosynk.planr.ui.widget.PlanrWidget
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * What shouldn't wait for PLANR to be opened: the day's backup, XPENC's dues, the widgets,
 * and a second look at routine windows in case an alarm for one never came.
 * Android picks the moment, about once an hour, and remembers the job across restarts.
 */
class HourlyJob : JobService() {

    private var work: Job? = null

    override fun onStartJob(params: JobParameters?): Boolean {
        val app = PlanrApp.instance
        work = app.appScope.launch {
            run(app)
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        work?.cancel()
        return false // the next hour is soon enough
    }

    companion object {
        const val ID = 7001
        private const val HOUR_MS = 60 * 60_000L

        fun schedule(context: Context) {
            val jobs = context.getSystemService(JobScheduler::class.java) ?: return
            // Planning it again would start its hour over.
            if (jobs.getPendingJob(ID) != null) return
            jobs.schedule(
                JobInfo.Builder(ID, ComponentName(context, HourlyJob::class.java))
                    .setPeriodic(HOUR_MS)
                    .setPersisted(true)
                    .build(),
            )
        }

        suspend fun run(app: PlanrApp) {
            RoutineEngine.post(RoutineEvent.Evaluate)
            PlanrWidget.refresh(app)
            runCatching { AutoBackup.runIfDue(app) }
            runCatching { XpencDues.sync(app) }
        }
    }
}
