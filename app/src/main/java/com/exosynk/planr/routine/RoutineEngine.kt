package com.exosynk.planr.routine

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.AlarmScheduler
import com.exosynk.planr.alarm.AlarmTime
import com.exosynk.planr.connect.PlaceNews
import com.exosynk.planr.engine.Notifier
import com.exosynk.planr.phone.Radio
import com.exosynk.planr.phone.Radios
import com.exosynk.planr.phone.WifiJoin
import com.exosynk.planr.ui.components.Snack
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDateTime

/** Something for the engine to do. */
sealed interface RoutineEvent {
    /** The "Run now" button: the steps once, whatever the conditions say. */
    data class Manual(val routineId: Long) : RoutineEvent
    /** The "Stop" button. */
    data class Stop(val routineId: Long) : RoutineEvent
    /** The person answered the question to turn Bluetooth on: what waited for it goes on. */
    data class Tapped(val routineId: Long) : RoutineEvent
    /** [moment] happened, for every routine or only for [routineId]. */
    data class Happened(val moment: Moment, val routineId: Long? = null) : RoutineEvent
    /** Something may have changed: look at the phone, and start and end what should. */
    data object Evaluate : RoutineEvent
}

/**
 * Looks at the phone whenever something may have changed, and starts and ends routines. A running
 * one remembers what it changed and puts it back when it ends, unless the person doesn't want that.
 */
object RoutineEngine {

    /** The phone as it is now. */
    internal var look: (PlanrApp) -> PhoneNow = PhoneNow::read

    private val mutex = Mutex()

    fun post(event: RoutineEvent): Job = PlanrApp.instance.appScope.launch { handleNow(event) }

    suspend fun handleNow(event: RoutineEvent) {
        runCatching { mutex.withLock { handle(PlanrApp.instance, event) } }
    }

    /** Runs a routine now, regardless of its trigger (the "Run" button). */
    fun runNow(routineId: Long) = post(RoutineEvent.Manual(routineId))

    /** Ends it now. It stays off until its conditions have been false once. */
    fun stop(routineId: Long) = post(RoutineEvent.Stop(routineId))

    fun activeIds(app: PlanrApp): Set<Long> = Running(app).since().keys

    /** The routines that are running with when they started, and again each time that changes. */
    fun running(app: PlanrApp): Flow<Map<Long, Long>> = callbackFlow {
        val running = Running(app)
        val stop = running.onChange { trySend(running.since()) }
        send(running.since())
        awaitClose(stop)
    }.distinctUntilChanged()

    private suspend fun handle(app: PlanrApp, event: RoutineEvent) {
        val running = Running(app)
        val routines = app.db.routineDao().getAll()
        val now = look(app)
        if (event is RoutineEvent.Stop) routines.firstOrNull { it.id == event.routineId }?.let { r ->
            running.setStopped(r.id, true)
            end(app, r, byHand = true)
        }
        val started = evaluate(app, routines, now)
        when (event) {
            is RoutineEvent.Manual -> routines.firstOrNull { it.id == event.routineId }?.let { doSteps(app, it, byHand = true) }
            is RoutineEvent.Tapped -> if (Radios.becomes(app, Radio.BLUETOOTH, true)) {
                routines.firstOrNull { it.id == event.routineId }?.let { doSteps(app, it, Steps.waitForBluetooth(it.parsedActions)) }
            }
            is RoutineEvent.Happened -> routines
                .filter { it.enabled && it.id !in started && !running.isStopped(it.id) && (event.routineId == null || event.routineId == it.id) }
                .filter { RoutineLogic.startsAt(it.parsedTrigger, event.moment, now, running.waiting(it.id)) }
                .forEach { doSteps(app, it) }
            is RoutineEvent.Stop, RoutineEvent.Evaluate -> Unit
        }
        Waking.sync(app, routines, now)
        PlaceNews.watch(app, routines)
    }

    /** Ends what shouldn't run any more, then starts what should. Returns the ones that just started. */
    private suspend fun evaluate(app: PlanrApp, routines: List<Routine>, now: PhoneNow): Set<Long> {
        val running = Running(app)
        val (run, rest) = routines.partition { r ->
            val t = r.parsedTrigger
            running.setWaiting(r.id, RoutineLogic.stillWaits(t, now, running.waiting(r.id)))
            r.enabled && RoutineLogic.shouldRun(t, now, running.waiting(r.id))
        }
        rest.forEach { running.setStopped(it.id, false); end(app, it) }
        val new = run.filter { !running.isStopped(it.id) && !running.isRunning(it.id) }
        new.forEach { running.start(it.id) }
        run.filter { running.isHalf(it.id) }.forEach {
            doSteps(app, it)
            running.started(it.id)
        }
        return new.map { it.id }.toSet()
    }

    /** Does the steps. What a running routine changes is written down first, so that it can go back. */
    private suspend fun doSteps(app: PlanrApp, r: Routine, which: List<Action> = r.parsedActions, byHand: Boolean = false) {
        val running = Running(app)
        val steps = Steps(app, r, byHand)
        which.forEach { step ->
            runCatching {
                if (!steps.canDo(step)) return@forEach
                running.before(r.id)?.let { before ->
                    steps.remember(step, before)
                    running.put(r.id, before)
                }
                steps.perform(step)
            }
        }
        app.db.routineDao().markRun(r.id, System.currentTimeMillis())
    }

    /** Ends [r] if it is running, whatever its conditions say now: puts back what it changed and forgets it. */
    suspend fun putBack(app: PlanrApp, r: Routine) = mutex.withLock { end(app, r) }

    private suspend fun end(app: PlanrApp, r: Routine, byHand: Boolean = false) {
        val running = Running(app)
        var before = running.before(r.id) ?: return
        Radio.entries.forEach { Notifier.noTap(app, r.id, it) }
        if (r.undoOnEnd) {
            running.laterThan(r.id).forEach { later ->
                val theirs = running.before(later) ?: return@forEach
                before = Steps.handOver(before, theirs)
                running.put(later, theirs)
                running.put(r.id, before)
            }
            Steps(app, r, byHand).putBack(before)
        }
        // Forgotten only once it's undone: if PLANR is stopped in between, the next look tries again.
        running.forget(r.id)
    }

    /**
     * Saves [r]. "You leave" and its like start to wait before anything can look at it, unless that
     * condition was there before and has nothing left to wait for.
     */
    suspend fun save(app: PlanrApp, r: Routine): Long = mutex.withLock {
        val old = app.db.routineDao().get(r.id)
        val id = app.db.routineDao().upsert(r).let { new -> if (r.id != 0L) r.id else new }
        begin(app, r.copy(id = id), old)
        forgetNetworks(app)
        id
    }

    /** Lets go of the phone for [old] and forgets them, before [change] puts [new] in their place. */
    suspend fun exchange(app: PlanrApp, old: List<Routine>, new: List<Routine> = emptyList(), change: suspend () -> Unit) = mutex.withLock {
        old.forEach { r ->
            end(app, r)
            Running(app).forgetAllOf(r.id)
            Radio.entries.forEach { Notifier.noTap(app, r.id, it) }
        }
        change()
        new.forEach { begin(app, it, old = null) }
        forgetNetworks(app)
    }

    /** Networks that no routine joins any more. */
    private suspend fun forgetNetworks(app: PlanrApp) =
        WifiJoin.tidy(app, app.db.routineDao().getAll().flatMap { it.parsedActions }.filterIsInstance<Action.JoinWifi>().map { it.name }.toSet())

    private fun begin(app: PlanrApp, r: Routine, old: Routine?) {
        val running = Running(app)
        val t = r.parsedTrigger
        val known = old?.takeIf { it.enabled }?.parsedTrigger?.conditions.orEmpty()
        val waited = running.waiting(r.id)
        running.setWaiting(r.id, RoutineLogic.waitsAtFirst(t, look(app)).filter { i -> known.indexOf(t.conditions[i]).let { it < 0 || it in waited } }.toSet())
        if (old?.enabled != r.enabled || old.trigger != r.trigger) running.setStopped(r.id, false)
    }

    /**
     * Wind Down (PLANR up to 0.8) silenced the phone before these routines started, so they remember
     * "it was already on". They now turn it off when they end. True if one of them will.
     */
    suspend fun takeOverSilence(app: PlanrApp): Boolean = mutex.withLock {
        val running = Running(app)
        app.db.routineDao().getAll().filter { r ->
            val before = running.before(r.id)
            if (!r.undoOnEnd || before?.optInt("dnd") != NotificationManager.INTERRUPTION_FILTER_PRIORITY) return@filter false
            running.put(r.id, before.put("dnd", NotificationManager.INTERRUPTION_FILTER_ALL))
            true
        }.isNotEmpty()
    }

    /** Turns Do Not Disturb off, unless the person has chosen another mode since. */
    fun endSilence(app: PlanrApp) {
        val nm = app.getSystemService(NotificationManager::class.java) ?: return
        if (nm.isNotificationPolicyAccessGranted && nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_PRIORITY) {
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
        }
    }
}

/** Wakes the routine engine at time-trigger boundaries (start and, for windows, end). */
object RoutineScheduler {

    suspend fun rescheduleAll(context: Context) {
        val now = LocalDateTime.now()
        PlanrApp.instance.db.routineDao().getAll().forEach { r ->
            val t = r.parsedTrigger
            val at = if (r.enabled) RoutineTime.nextBoundary(t, now) else null
            val pi = pending(context, r.id, at)
            if (at == null) {
                context.getSystemService(AlarmManager::class.java)?.cancel(pi)
            } else {
                AlarmScheduler.setExact(context, AlarmTime.toMillis(at), pi)
            }
        }
        RoutineEngine.post(RoutineEvent.Evaluate)
    }

    fun cancel(context: Context, id: Long) {
        context.getSystemService(AlarmManager::class.java)?.cancel(pending(context, id, null))
    }

    private fun pending(context: Context, id: Long, at: LocalDateTime?): PendingIntent =
        PendingIntent.getBroadcast(
            context, 0,
            Intent(context, RoutineReceiver::class.java)
                .setAction(RoutineReceiver.ACTION_TIME)
                .setData(Uri.parse("planr://routine/$id"))
                .putExtra(RoutineReceiver.EXTRA_ID, id)
                .putExtra(RoutineReceiver.EXTRA_AT, at?.let(AlarmTime::toMillis) ?: 0L),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}

class RoutineReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_LOOK) return stayAwake { RoutineEngine.handleNow(RoutineEvent.Evaluate) }
        if (intent.action == ACTION_NEWS) return stayAwake { PlaceNews.refresh(context); RoutineEngine.handleNow(RoutineEvent.Evaluate) }
        val id = intent.getLongExtra(EXTRA_ID, -1)
        if (id < 0) return
        when (intent.action) {
            ACTION_TIME -> {
                // The phone may be late. An alarm that PLANR 0.9.0 set doesn't say when it was meant.
                val at = intent.getLongExtra(EXTRA_AT, 0).takeIf { it > 0 }?.let(AlarmTime::toLocal) ?: LocalDateTime.now()
                stayAwake {
                    RoutineEngine.handleNow(RoutineEvent.Happened(Moment.Clock(at), id))
                    RoutineScheduler.rescheduleAll(context)
                }
            }
            ACTION_RUN -> stayAwake { RoutineEngine.handleNow(RoutineEvent.Manual(id)) }
            ACTION_TAPPED -> stayAwake { RoutineEngine.handleNow(RoutineEvent.Tapped(id)) }
        }
    }

    companion object {
        const val ACTION_TIME = "com.exosynk.planr.routine.TIME"
        const val ACTION_RUN = "com.exosynk.planr.routine.RUN"
        const val ACTION_TAPPED = "com.exosynk.planr.routine.TAPPED"
        const val ACTION_LOOK = "com.exosynk.planr.routine.LOOK"
        /** CONECTR has news about places. */
        const val ACTION_NEWS = "com.exosynk.planr.routine.NEWS"
        const val EXTRA_ID = "id"
        /** When it was meant to come, in milliseconds. */
        const val EXTRA_AT = "at"
    }
}

/**
 * Keeps the phone awake until [work] is done, but not longer than Android likes: it gives a receiver in the
 * background a minute. A speaker may take eight seconds to connect. The work goes on either way.
 */
internal fun BroadcastReceiver.stayAwake(work: suspend () -> Unit) {
    val pending: BroadcastReceiver.PendingResult? = goAsync()
    val scope = PlanrApp.instance.appScope
    val job = scope.launch { work() }
    scope.launch {
        withTimeoutOrNull(25_000) { job.join() }
        pending?.finish()
    }
}

/** Repository for routine writes (keeps time triggers registered). */
object Routines {
    suspend fun save(context: Context, routine: Routine): Long {
        val id = RoutineEngine.save(PlanrApp.instance, routine)
        RoutineScheduler.rescheduleAll(context)
        return id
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
        RoutineEngine.exchange(app, listOfNotNull(app.db.routineDao().get(id))) { app.db.routineDao().delete(id) }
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
