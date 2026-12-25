package com.exosynk.planr.ui.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.R
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.today.TodaySummary
import com.exosynk.planr.ui.MainActivity
import kotlinx.coroutines.launch

/** Home-screen widget: what's due today and the next alarm. */
class PlanrWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        refresh(context)
    }

    companion object {
        fun refresh(context: Context) {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext) ?: return
            // The Today and Quick add widgets update alongside this one.
            TodayWidget.refresh(appContext)
            QuickAddWidget.refresh(appContext)
            val ids = runCatching {
                manager.getAppWidgetIds(ComponentName(appContext, PlanrWidget::class.java))
            }.getOrNull()
            if (ids == null || ids.isEmpty()) return
            PlanrApp.instance.appScope.launch {
                val views = build(appContext)
                runCatching { manager.updateAppWidget(ids, views) }
            }
        }

        private suspend fun build(context: Context): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_planr)
            val day = TodaySummary.load()
            val due = day.overdue.size + day.dueToday.size
            views.setTextViewText(R.id.widget_value, if (due > 0) "$due" else context.getString(R.string.widget_nothing_due))
            views.setTextViewText(
                R.id.widget_footer,
                day.nextAlarm?.let { "Next alarm " + TimeText.of(context).time(it.second.toLocalTime()) } ?: "No alarms set",
            )
            val open = PendingIntent.getActivity(
                context, 0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            views.setOnClickPendingIntent(R.id.widget_root, open)
            return views
        }
    }
}
