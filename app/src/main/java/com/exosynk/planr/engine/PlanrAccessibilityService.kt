package com.exosynk.planr.engine

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.exosynk.planr.data.AppsRepository
import com.exosynk.planr.routine.RoutineEngine
import com.exosynk.planr.routine.RoutineEvent
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.ui.intercept.InterceptActivity
import com.exosynk.planr.ui.lock.LockActivity
import com.exosynk.planr.ui.widget.PlanrWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Watches only window-state changes (which app is in front). It does not read
 * screen content or typed text — see accessibility_service_config.xml.
 */
class PlanrAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var enforcer: Enforcer

    private var lastActionPkg: String? = null
    private var lastActionAt = 0L
    private var lastTickAt = 0L

    private lateinit var shield: OffGridShield
    private var callWatcher: CallWatcher? = null
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    /** True while PLANR's own Off-Grid lock screen is the window in front. */
    private var lockInFront = false
    private var transientPackages: Set<String> = emptySet()

    override fun onServiceConnected() {
        super.onServiceConnected()
        running = true
        instance = this
        val app = application as PlanrApp
        enforcer = Enforcer(app)
        shield = OffGridShield(this)
        transientPackages = AppsRepository.SYSTEM_SAFE + app.apps.inputMethodPackages()
        callWatcher = CallWatcher(this) { ringing, _ ->
            main.post {
                updateShield()
                // A call while the lock screen is up: bring the full call screen forward.
                if (ringing && lockInFront && app.offGrid.isLocked()) CallWatcher.showCallScreen(this)
            }
        }.also { it.start() }

        scope.launch {
            app.db.shieldDao().observeAll().collect { list ->
                enforcer.shields = list.associateBy { it.packageName }
            }
        }
        scope.launch {
            app.db.scheduleDao().observeAll().collect { enforcer.schedules = it }
        }
        // Watchdog: starts scheduled Off-Grid windows and advances Pomodoro
        // phases even when no window changes are happening.
        scope.launch(Dispatchers.Main) {
            var ticks = 0L
            while (true) {
                val ctx = this@PlanrAccessibilityService
                OffGridScheduler.tick(ctx, enforcer.schedules)
                app.focus.advance()
                Routines.tick(ctx, app.settings.current)
                if (ticks % WIDGET_EVERY_TICKS == 0L) PlanrWidget.refresh(ctx)
                if (ticks % STATS_EVERY_TICKS == 0L) app.appScope.launch {
                    runCatching { app.stats.sync() }
                    runCatching { com.exosynk.planr.data.AutoBackup.runIfDue(ctx) }
                    runCatching { com.exosynk.planr.connect.XpencDues.sync(ctx) }
                }
                // Safety net for routine time windows (exact alarms are the primary trigger).
                if (ticks % ROUTINE_EVERY_TICKS == 0L) RoutineEngine.post(RoutineEvent.Evaluate)
                ticks++
                delay(TICK_MS)
            }
        }
        // If the phone rebooted (or the service restarted) mid Off-Grid, re-lock now.
        scope.launch(Dispatchers.Main) {
            app.offGrid.state.collect {
                enforcer.invalidate()
                updateShield()
                if (!OffGridManager.completeIfExpired() && app.offGrid.isLocked()) {
                    OffGridManager.showLock(this@PlanrAccessibilityService)
                }
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        // Shade, toasts and keyboards come and go over the lock screen; ignore them here.
        if (pkg == packageName) {
            lockInFront = event.className?.toString() == LockActivity::class.java.name
        } else if (pkg !in transientPackages) {
            lockInFront = false
        }
        if (::shield.isInitialized) updateShield()
        if (pkg == packageName) return
        if (!::enforcer.isInitialized) return

        OffGridManager.completeIfExpired()
        val now = System.currentTimeMillis()
        if (now - lastTickAt > 5_000L) {
            // Catch scheduled windows right after the screen wakes from Doze.
            lastTickAt = now
            scope.launch(Dispatchers.Main) {
                OffGridScheduler.tick(this@PlanrAccessibilityService, enforcer.schedules)
            }
        }

        when (val decision = enforcer.decide(pkg)) {
            Decision.Allow -> Unit
            Decision.OffGridLock -> {
                if (debounced(pkg, 150)) OffGridManager.showLock(this)
            }
            is Decision.Intercept -> {
                if (debounced(pkg, 1500)) openIntercept(decision)
            }
        }
    }

    /** Avoid firing the same action repeatedly for a burst of events from one app. */
    private fun debounced(pkg: String, windowMs: Long): Boolean {
        val now = System.currentTimeMillis()
        if (pkg == lastActionPkg && now - lastActionAt < windowMs) return false
        lastActionPkg = pkg
        lastActionAt = now
        return true
    }

    private fun openIntercept(d: Decision.Intercept) {
        val intent = Intent(this, InterceptActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(InterceptActivity.EXTRA_PACKAGE, d.packageName)
            putExtra(InterceptActivity.EXTRA_MODE, d.mode.name)
            putExtra(InterceptActivity.EXTRA_SCHEDULE, d.scheduleName)
        }
        startActivity(intent)
    }

    override fun onInterrupt() = Unit

    /** The nav/status-bar shield is up only over the lock screen, and never during a call. */
    private fun updateShield() {
        val app = application as PlanrApp
        val want = lockInFront && app.offGrid.isLocked() && !CallWatcher.isInCall(this)
        if (want) shield.show() else shield.hide()
    }

    override fun onDestroy() {
        running = false
        instance = null
        if (::shield.isInitialized) shield.hide()
        callWatcher?.stop()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TICK_MS = 20_000L
        private const val WIDGET_EVERY_TICKS = 15L // ~5 min
        private const val STATS_EVERY_TICKS = 180L // ~1 h
        private const val ROUTINE_EVERY_TICKS = 3L // ~1 min

        /** The running service, if enabled. Only it may open activities from the background. */
        @Volatile var instance: PlanrAccessibilityService? = null
            private set

        @Volatile var running = false
            private set

        /** True if the user has enabled PLANR in Accessibility settings. */
        fun isEnabled(context: Context): Boolean {
            val expected = ComponentName(context, PlanrAccessibilityService::class.java)
            val enabled = Settings.Secure.getString(
                context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            return enabled.split(':').any {
                ComponentName.unflattenFromString(it) == expected
            }
        }
    }
}
