package com.exosynk.planr.routine

import android.app.ActivityManager
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioManager
import android.net.Uri
import android.provider.Settings
import androidx.core.content.edit
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.AlarmScheduler
import com.exosynk.planr.alarm.Alarms
import com.exosynk.planr.engine.Notifier
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.today.TodaySummary
import com.exosynk.planr.ui.components.Snack
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.time.LocalDateTime

/** Things that can start (or end) a routine. */
sealed interface RoutineEvent {
    data class Manual(val routineId: Long) : RoutineEvent
    data class AlarmDismissed(val alarmId: Long) : RoutineEvent
    /** ORBTR says the tag [uid] was tapped (already checked against ORBTR's list). */
    data class TagTapped(val uid: String) : RoutineEvent
    /** Time boundary or periodic check: start and end time windows. */
    data object Evaluate : RoutineEvent
    data class TimeStart(val routineId: Long) : RoutineEvent
}

/**
 * Samsung-style "Modes & Routines": when a trigger happens, run the actions. Time windows
 * remember what they changed and put it back when they end, if "undo" is on.
 */
object RoutineEngine {

    private const val PREFS = "routine_state"
    private val mutex = Mutex()

    fun post(event: RoutineEvent) {
        val app = PlanrApp.instance
        app.appScope.launch { runCatching { mutex.withLock { handle(app, event) } } }
    }

    /** Runs a routine now, regardless of its trigger (the "Run" button). */
    fun runNow(routineId: Long) = post(RoutineEvent.Manual(routineId))

    fun activeIds(app: PlanrApp): Set<Long> =
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all.keys
            .filter { it.startsWith("active:") }
            .mapNotNull { it.removePrefix("active:").toLongOrNull() }
            .toSet()

    /** The routines that are running now, and again each time that changes. */
    fun active(app: PlanrApp): Flow<Set<Long>> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(activeIds(app)) }
        prefs(app).registerOnSharedPreferenceChangeListener(listener)
        send(activeIds(app))
        awaitClose { prefs(app).unregisterOnSharedPreferenceChangeListener(listener) }
    }

    private suspend fun handle(app: PlanrApp, event: RoutineEvent) {
        val routines = app.db.routineDao().getAll()
        val enabled = routines.filter { it.enabled }
        when (event) {
            is RoutineEvent.Manual -> routines.firstOrNull { it.id == event.routineId }?.let { run(app, it) }
            is RoutineEvent.TimeStart -> enabled.firstOrNull { it.id == event.routineId }?.let { r ->
                val t = r.parsedTrigger
                if (t is Trigger.Time && !t.isWindow) run(app, r)
            }
            is RoutineEvent.AlarmDismissed -> enabled.filter {
                val t = it.parsedTrigger
                t is Trigger.AlarmDismissed && (t.alarmId == null || t.alarmId == event.alarmId)
            }.forEach { run(app, it) }
            is RoutineEvent.TagTapped -> enabled.filter {
                val t = it.parsedTrigger
                t is Trigger.TagTapped && (t.uid == null || t.uid == event.uid)
            }.forEach { run(app, it) }
            RoutineEvent.Evaluate -> Unit
        }
        evaluateWindows(app, routines)
    }

    /** Starts windows that are open now, and ends running ones that closed, were switched off or are no longer windows. */
    private suspend fun evaluateWindows(app: PlanrApp, routines: List<Routine>) {
        val prefs = prefs(app)
        val now = LocalDateTime.now()
        routines.forEach { r ->
            val t = r.parsedTrigger
            val want = r.enabled && t is Trigger.Time && RoutineTime.isInWindow(t, now)
            val active = prefs.contains(key(r.id))
            if (want && !active) {
                val snapshot = run(app, r)
                prefs.edit(commit = true) { putString(key(r.id), snapshot.toString()) }
            } else if (!want && active) {
                end(app, r)
            }
        }
    }

    /** Ends [r] if it is running, whatever its trigger says now: puts back what it changed and forgets it. */
    suspend fun putBack(app: PlanrApp, r: Routine) = mutex.withLock { end(app, r) }

    private suspend fun end(app: PlanrApp, r: Routine) {
        val saved = prefs(app).getString(key(r.id), null) ?: return
        // Forgotten only once it's undone: if PLANR is stopped in between, the next check tries again.
        if (r.undoOnEnd) runCatching { JSONObject(saved) }.getOrNull()?.let { undo(app, it) }
        prefs(app).edit(commit = true) { remove(key(r.id)) }
    }

    /**
     * Wind Down (PLANR up to 0.8) silenced the phone before these routines started, so they remember
     * "it was already on". They now turn it off when they end. True if one of them will.
     */
    suspend fun takeOverSilence(app: PlanrApp): Boolean = mutex.withLock {
        var willEnd = false
        app.db.routineDao().getAll().filter { it.undoOnEnd }.forEach { r ->
            val saved = prefs(app).getString(key(r.id), null)?.let { runCatching { JSONObject(it) }.getOrNull() }
            if (saved?.optInt("dnd") != NotificationManager.INTERRUPTION_FILTER_PRIORITY) return@forEach
            saved.put("dnd", NotificationManager.INTERRUPTION_FILTER_ALL)
            prefs(app).edit(commit = true) { putString(key(r.id), saved.toString()) }
            willEnd = true
        }
        willEnd
    }

    /** Turns Do Not Disturb off, unless the person has chosen another mode since. */
    fun endSilence(app: PlanrApp) {
        val nm = app.getSystemService(NotificationManager::class.java) ?: return
        if (nm.isNotificationPolicyAccessGranted && nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_PRIORITY) {
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
        }
    }

    private fun prefs(app: PlanrApp) = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun key(id: Long) = "active:$id"

    /** Runs every action; returns what they replaced, for undo. */
    private suspend fun run(app: PlanrApp, r: Routine): JSONObject {
        val snapshot = JSONObject()
        r.parsedActions.forEach { a -> runCatching { perform(app, a, snapshot) } }
        app.db.routineDao().markRun(r.id, System.currentTimeMillis())
        return snapshot
    }

    private suspend fun perform(app: PlanrApp, a: Action, snap: JSONObject) {
        val nm = app.getSystemService(NotificationManager::class.java)
        val am = app.getSystemService(AudioManager::class.java)
        when (a) {
            is Action.Dnd -> if (nm?.isNotificationPolicyAccessGranted == true) {
                if (!snap.has("dnd")) snap.put("dnd", nm.currentInterruptionFilter)
                nm.setInterruptionFilter(
                    if (a.on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL
                )
            }
            is Action.Ringer -> if (am != null) {
                if (!snap.has("ringer")) snap.put("ringer", am.ringerMode)
                am.ringerMode = when (a.mode) {
                    RingerMode.SOUND -> AudioManager.RINGER_MODE_NORMAL
                    RingerMode.VIBRATE -> AudioManager.RINGER_MODE_VIBRATE
                    RingerMode.SILENT -> AudioManager.RINGER_MODE_SILENT
                }
            }
            is Action.MediaVolume -> if (am != null) {
                if (!snap.has("media")) snap.put("media", am.getStreamVolume(AudioManager.STREAM_MUSIC))
                val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                am.setStreamVolume(AudioManager.STREAM_MUSIC, max * a.percent / 100, 0)
            }
            is Action.AlarmGroupSwitch -> {
                val group = app.db.alarmGroupDao().getAll().firstOrNull { it.id == a.groupId } ?: return
                val groups = snap.optJSONObject("groups") ?: JSONObject().also { snap.put("groups", it) }
                if (!groups.has(a.groupId.toString())) groups.put(a.groupId.toString(), group.enabled)
                Alarms.setGroupEnabled(app, a.groupId, a.on)
            }
            is Action.Notify -> Notifier.routine(app, a.text)
            Action.TodayBrief -> LocalDateTime.now().let { Notifier.today(app, TodaySummary.text(TodaySummary.load(it), it, TimeText.of(app))) }
            is Action.OpenApp -> {
                val launch = app.apps.launchIntent(a.packageName)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) ?: return
                if (mayOpenApps(app)) app.startActivity(launch) else Notifier.openApp(app, a.packageName, launch)
            }
            is Action.OnDevice -> when {
                !Orbtr.installed(app) -> Notifier.routine(app, "Install ORBTR to ${a.command.title.lowercase()} on your computer.")
                !Orbtr.allowed(app, Orbtr.RUN_ON_DEVICE) ->
                    Notifier.routine(app, "PLANR may not use ORBTR yet. Open this routine in PLANR and tap Allow.")
                mayOpenApps(app) -> app.startActivity(Orbtr.runIntent(a))
                else -> Notifier.openApp(app, Orbtr.PACKAGE, Orbtr.runIntent(a))
            }
        }
    }

    /**
     * Android lets an app open another one only while it is on screen itself, or with the
     * "display over other apps" permission PLANR's alarms ask for. Otherwise nothing would
     * happen, so a notification to tap takes its place.
     */
    private fun mayOpenApps(app: PlanrApp): Boolean {
        if (Settings.canDrawOverlays(app)) return true
        val me = ActivityManager.RunningAppProcessInfo().also { ActivityManager.getMyMemoryState(it) }
        return me.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }

    private suspend fun undo(app: PlanrApp, snap: JSONObject) {
        val nm = app.getSystemService(NotificationManager::class.java)
        val am = app.getSystemService(AudioManager::class.java)
        runCatching {
            if (snap.has("dnd") && nm?.isNotificationPolicyAccessGranted == true) nm.setInterruptionFilter(snap.getInt("dnd"))
        }
        runCatching { if (snap.has("ringer")) am?.ringerMode = snap.getInt("ringer") }
        runCatching { if (snap.has("media")) am?.setStreamVolume(AudioManager.STREAM_MUSIC, snap.getInt("media"), 0) }
        snap.optJSONObject("groups")?.let { groups ->
            groups.keys().forEach { k ->
                k.toLongOrNull()?.let { id -> runCatching { Alarms.setGroupEnabled(app, id, groups.getBoolean(k)) } }
            }
        }
    }
}

/** Wakes the routine engine at time-trigger boundaries (start and, for windows, end). */
object RoutineScheduler {

    suspend fun rescheduleAll(context: Context) {
        val now = LocalDateTime.now()
        PlanrApp.instance.db.routineDao().getAll().forEach { r ->
            val t = r.parsedTrigger
            val at = if (r.enabled && t is Trigger.Time) RoutineTime.nextBoundary(t, now) else null
            val pi = pending(context, r.id)
            if (at == null) {
                context.getSystemService(AlarmManager::class.java)?.cancel(pi)
            } else {
                AlarmScheduler.setExact(context, com.exosynk.planr.alarm.AlarmTime.toMillis(at), pi)
            }
        }
        RoutineEngine.post(RoutineEvent.Evaluate)
    }

    fun cancel(context: Context, id: Long) {
        context.getSystemService(AlarmManager::class.java)?.cancel(pending(context, id))
    }

    private fun pending(context: Context, id: Long): PendingIntent =
        PendingIntent.getBroadcast(
            context, 0,
            Intent(context, RoutineReceiver::class.java)
                .setAction(RoutineReceiver.ACTION_TIME)
                .setData(Uri.parse("planr://routine/$id"))
                .putExtra(RoutineReceiver.EXTRA_ID, id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}

class RoutineReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_ID, -1)
        if (id < 0) return
        when (intent.action) {
            ACTION_TIME -> {
                RoutineEngine.post(RoutineEvent.TimeStart(id))
                val pending = goAsync()
                PlanrApp.instance.appScope.launch {
                    try { RoutineScheduler.rescheduleAll(context) } finally { pending.finish() }
                }
            }
            ACTION_RUN -> RoutineEngine.runNow(id)
        }
    }

    companion object {
        const val ACTION_TIME = "com.exosynk.planr.routine.TIME"
        const val ACTION_RUN = "com.exosynk.planr.routine.RUN"
        const val EXTRA_ID = "id"
    }
}

/** Repository for routine writes (keeps time triggers registered). */
object Routines {
    suspend fun save(context: Context, routine: Routine): Long {
        val rowId = PlanrApp.instance.db.routineDao().upsert(routine)
        RoutineScheduler.rescheduleAll(context)
        return if (routine.id != 0L) routine.id else rowId
    }

    suspend fun addWithUndo(context: Context, routine: Routine) {
        val id = save(context, routine)
        val app = context.applicationContext
        Snack.show("Added: ${routine.name}", "Undo") { PlanrApp.instance.appScope.launch { delete(app, id) } }
    }

    suspend fun deleteWithUndo(context: Context, id: Long) {
        val routine = PlanrApp.instance.db.routineDao().get(id) ?: return
        delete(context, id)
        val app = context.applicationContext
        Snack.show("Deleted: ${routine.name}", "Undo") { PlanrApp.instance.appScope.launch { save(app, routine) } }
    }

    suspend fun delete(context: Context, id: Long) {
        val app = PlanrApp.instance
        RoutineScheduler.cancel(context, id)
        app.db.routineDao().get(id)?.let { RoutineEngine.putBack(app, it) }
        app.db.routineDao().delete(id)
        RoutineEngine.post(RoutineEvent.Evaluate)
    }

    /** Ready-made routines to start from. */
    fun templates(): List<Routine> = listOf(
        Routine.of(
            "Good morning",
            Trigger.AlarmDismissed(),
            listOf(Action.Dnd(false), Action.Ringer(RingerMode.SOUND), Action.TodayBrief),
            undo = false,
        ),
        Routine.of(
            "Bedtime",
            Trigger.Time(start = 23 * 60, end = 7 * 60),
            listOf(Action.Dnd(true), Action.MediaVolume(20)),
        ),
        Routine.of(
            "Pack for tomorrow",
            Trigger.Time(start = 20 * 60, days = 0b0011111),
            listOf(Action.Notify("Pack your bag")),
            undo = false,
        ),
    )
}
