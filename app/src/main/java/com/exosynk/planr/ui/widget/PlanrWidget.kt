package com.exosynk.planr.ui.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.RemoteViews
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.today.TodaySummary
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDateTime

/** One of PLANR's widgets. Whatever happens to one, all of them are written anew. */
abstract class Widget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = write(context)

    /** Placed, or made larger or smaller. */
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle?) = write(context)

    /** Keeps PLANR running until they are written. */
    protected fun write(context: Context) {
        val busy: PendingResult? = goAsync()
        PlanrWidget.refresh(context).invokeOnCompletion { busy?.finish() }
    }
}

/** The small one: what's next today. */
class PlanrWidget : Widget() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_NEXT) write(context) else super.onReceive(context, intent)
    }

    companion object {
        /** The day has moved on. */
        private const val ACTION_NEXT = "com.exosynk.planr.widget.NEXT"
        private val writing = Mutex()

        /** Writes every PLANR widget on the home screen. */
        fun refresh(context: Context): Job {
            val app = context.applicationContext as PlanrApp
            return app.appScope.launch {
                val manager = AppWidgetManager.getInstance(app) ?: return@launch
                fun placed(widget: Class<out Widget>): IntArray = runCatching { manager.getAppWidgetIds(ComponentName(app, widget)) }.getOrNull() ?: IntArray(0)
                fun put(ids: IntArray, width: Int, height: Int, views: (Int, Int) -> RemoteViews) =
                    ids.forEach { runCatching { manager.updateAppWidget(it, manager.sized(it, width, height, views)) } }

                put(placed(QuickAddWidget::class.java), 250, 70) { w, h -> quickAddWidget(app, w, h) }
                val small = placed(PlanrWidget::class.java)
                val today = placed(TodayWidget::class.java)
                if (small.isEmpty() && today.isEmpty()) return@launch
                // One after the other, so that what is read last is also what is written last.
                writing.withLock {
                    val now = LocalDateTime.now()
                    val day = TodaySummary.load(now)
                    put(small, 180, 110) { w, h -> nextUpWidget(app, day, now, w, h) }
                    put(today, 250, 180) { w, h -> todayWidget(app, day, now, w, h) }
                    planNext(app, changesAt(day, now))
                }
            }
        }

        /** Again when the next thing begins or the day ends. A sleeping phone isn't woken for it. */
        private fun planNext(app: PlanrApp, at: LocalDateTime) {
            val again = PendingIntent.getBroadcast(
                app, 0, Intent(app, PlanrWidget::class.java).setAction(ACTION_NEXT), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            app.getSystemService(AlarmManager::class.java)?.setWindow(AlarmManager.RTC, ReminderTime.toMillis(at), 10 * 60_000L, again)
        }
    }
}

/** For the size it has on the phone held upright, and on its side. Until the home screen tells, its smallest. */
private fun AppWidgetManager.sized(id: Int, width: Int, height: Int, views: (Int, Int) -> RemoteViews): RemoteViews {
    val sizes = getAppWidgetOptions(id)
    fun of(key: String, otherwise: Int) = sizes?.getInt(key)?.takeIf { it > 0 } ?: otherwise
    return RemoteViews(
        views(of(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, width), of(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, height)),
        views(of(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, width), of(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, height)),
    )
}
