package com.exosynk.planr.engine

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.exosynk.planr.R
import com.exosynk.planr.alarm.AlarmReceiver
import com.exosynk.planr.phone.PairedDevices
import com.exosynk.planr.phone.Radio
import com.exosynk.planr.reminder.ContactActions
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderReceiver
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.reminder.Reminders
import com.exosynk.planr.reminder.said
import com.exosynk.planr.routine.OneTapActivity
import com.exosynk.planr.routine.Routine
import com.exosynk.planr.routine.RoutineText
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.ui.MainActivity
import java.time.LocalDateTime

/** Local notifications only — PLANR has no internet permission. */
object Notifier {

    const val CH_ALARMS = "alarms"
    private const val CH_TASKS = "tasks"
    private const val CH_ROUTINES = "routines"
    private const val CH_TAPS = "taps"
    private const val CH_AI = "ai"

    const val RINGING_ID = 900
    private const val ID_MISSED = 901
    private const val ID_TODAY = 902
    fun snoozedId(alarmId: Long) = 10_000 + (alarmId % 100_000).toInt()
    fun reminderId(id: Long) = 200_000 + (id % 100_000).toInt()
    private fun tapId(routineId: Long, radio: Radio) = 400_000 + (routineId % 10_000).toInt() * 10 + radio.ordinal
    private fun aiId(suggestion: String) = 500_000 + (suggestion.hashCode() and 0xffff)
    private fun routineMsgId() = 300_000 + (System.currentTimeMillis() % 10_000).toInt()

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannels(
            listOf(
                // PLANR plays alarm sound and vibration itself, so the channel stays silent.
                NotificationChannel(CH_ALARMS, "Alarms", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Ringing alarms and alarm-style reminders"
                    setSound(null, null)
                    enableVibration(false)
                    lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                },
                NotificationChannel(CH_TASKS, "Reminders", NotificationManager.IMPORTANCE_HIGH)
                    .apply { description = "Reminders you set in PLANR" },
                NotificationChannel(CH_ROUTINES, "Routines", NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = "Messages and summaries from your routines" },
                // Someone waits for this one, and it is of no use later.
                NotificationChannel(CH_TAPS, "One tap from you", NotificationManager.IMPORTANCE_HIGH)
                    .apply { description = "When a routine needs you to turn Wi-Fi or Bluetooth on or off" },
                NotificationChannel(CH_AI, "AI apps", NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = "What an AI app changed without asking you first" },
            )
        )
    }

    /** True if PLANR may post notifications (runtime permission on Android 13+, app setting below). */
    fun canPost(context: Context): Boolean {
        return isAllowed(context) && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    /** Android's question about notifications was answered with yes, or this Android has none. */
    fun isAllowed(context: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun alarmSnoozed(context: Context, alarmId: Long, label: String, untilMs: Long) {
        val time = TimeText.of(context).time(ReminderTime.toLocal(untilMs).toLocalTime())
        post(
            context, snoozedId(alarmId), CH_ALARMS, "$label snoozed", "Rings again at $time",
            open = MainActivity.OPEN_ALARM,
            ongoing = true,
            actions = listOf(
                "Don't ring again" to PendingIntent.getBroadcast(
                    context, 0,
                    Intent(context, AlarmReceiver::class.java)
                        .setAction(AlarmReceiver.ACTION_CANCEL_SNOOZE)
                        .setData(Uri.parse("planr://alarm/$alarmId/cancel-snooze"))
                        .putExtra(AlarmReceiver.EXTRA_ID, alarmId),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            ),
        )
    }

    fun missedAlarm(context: Context, label: String) =
        post(context, ID_MISSED, CH_ALARMS, "Missed alarm", label, open = MainActivity.OPEN_ALARM)

    /** [early]: the extra alert, minutes or a day before it is due. */
    fun reminder(context: Context, r: Reminder, early: Boolean) {
        val rr = ReminderReceiver
        val title = if (early) "Coming up: ${r.title}" else r.title
        val due = r.dueAt?.takeIf { early }?.let(ReminderTime::toLocal)
        val text = if (due != null) {
            "Due " + TimeText.of(context).at(due, r.allDay, LocalDateTime.now(), inSentence = true)
        } else {
            r.notes.ifBlank { "Reminder" }
        }
        post(
            context, reminderId(r.id), CH_TASKS, title, text,
            open = MainActivity.OPEN_REMINDERS,
            actions = listOfNotNull(
                r.contact?.let { c ->
                    ContactActions.intent(context, c)?.let { intent ->
                        c.said to PendingIntent.getActivity(
                            context, reminderId(r.id), intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                        )
                    }
                },
                "Done" to rr.action(context, rr.ACTION_COMPLETE, r.id),
                "Snooze ${Reminders.SNOOZE_MINUTES} min" to rr.action(context, rr.ACTION_SNOOZE, r.id),
            ),
        )
    }

    fun routine(context: Context, text: String) =
        post(context, routineMsgId(), CH_ROUTINES, "PLANR routine", text, open = MainActivity.OPEN_ROUTINES)

    fun today(context: Context, text: String) =
        post(context, ID_TODAY, CH_ROUTINES, "Your day", text, open = MainActivity.OPEN_TODAY)

    /** Android doesn't let PLANR switch [radio], so [r] asks for a tap that opens Android's own switch. */
    fun tapTo(context: Context, r: Routine, radio: Radio, on: Boolean) = post(
        context, tapId(r.id, radio), CH_TAPS, r.name, RoutineText.tapTo(radio, on, r.parsedActions),
        tap = OneTapActivity.intent(context, r.id, radio, on),
    )

    fun noTap(context: Context, routineId: Long, radio: Radio) {
        context.getSystemService(NotificationManager::class.java)?.cancel(tapId(routineId, radio))
    }

    fun didNotConnect(context: Context, r: Routine, device: String) = if (PairedDevices.allowed(context)) {
        post(
            context, routineMsgId(), CH_ROUTINES, "$device didn't connect", "${r.name}: check that it is switched on and near your phone.",
            tap = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    } else {
        post(
            context, routineMsgId(), CH_ROUTINES, "$device didn't connect", "${r.name}: PLANR needs to be allowed to see nearby devices.",
            open = MainActivity.OPEN_ROUTINES,
        )
    }

    /** An AI app did something the person lets it do without asking. [open] shows it. */
    fun aiDid(context: Context, suggestion: String, title: String, text: String, open: String?) = post(context, aiId(suggestion), CH_AI, title, text, open = open)

    /** Background apps can't open other apps, so a routine posts a tap-to-open notification instead. */
    fun openApp(context: Context, packageName: String, launch: Intent) {
        if (!canPost(context)) return
        val label = runCatching {
            context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(packageName, 0)).toString()
        }.getOrDefault(packageName)
        val pi = PendingIntent.getActivity(
            context, packageName.hashCode(), launch,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CH_ROUTINES)
            .setSmallIcon(R.drawable.ic_stat_planr)
            .setContentTitle("Open $label")
            .setContentText("Tap to open, from your routine")
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        runCatching { context.getSystemService(NotificationManager::class.java)?.notify(routineMsgId(), n) }
    }

    private fun post(
        context: Context,
        id: Int,
        channel: String,
        title: String,
        text: String,
        open: String? = null,
        ongoing: Boolean = false,
        actions: List<Pair<String, PendingIntent>> = emptyList(),
        tap: Intent = Intent(context, MainActivity::class.java)
            .apply { if (open != null) putExtra(MainActivity.EXTRA_OPEN, open) }
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    ) {
        if (!canPost(context)) return
        val openPi = PendingIntent.getActivity(
            context, id, tap,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_planr)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openPi)
            .setAutoCancel(!ongoing)
            .setOngoing(ongoing)
            .apply {
                actions.forEach { (label, pi) -> addAction(0, label, pi) }
            }
            .build()
        runCatching { context.getSystemService(NotificationManager::class.java)?.notify(id, n) }
    }
}
