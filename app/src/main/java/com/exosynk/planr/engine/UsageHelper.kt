package com.exosynk.planr.engine

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import java.time.LocalDate
import java.time.ZoneId

/**
 * Today's foreground time per app, computed from raw usage events
 * (more accurate than the aggregated daily buckets).
 */
class UsageHelper(private val context: Context) {

    private val usm = context.getSystemService(UsageStatsManager::class.java)

    @Volatile private var cache: Map<String, Long> = emptyMap()
    @Volatile private var cacheAt = 0L

    fun hasPermission(): Boolean {
        val appOps = context.getSystemService(AppOpsManager::class.java)
        val mode = appOps.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Milliseconds in the foreground today, per package. Cached for [maxAgeMs]. */
    fun todayUsage(maxAgeMs: Long = 30_000L): Map<String, Long> {
        val now = System.currentTimeMillis()
        if (now - cacheAt < maxAgeMs) return cache
        if (!hasPermission()) return emptyMap()
        val start = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val totals = usageBetween(start, now)
        cache = totals
        cacheAt = now
        return totals
    }

    /** Foreground time for one calendar day (uncached; call off the main thread). */
    fun usageOn(day: LocalDate): Map<String, Long> {
        if (!hasPermission()) return emptyMap()
        val zone = ZoneId.systemDefault()
        val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = minOf(day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(), System.currentTimeMillis())
        return usageBetween(start, end)
    }

    /**
     * Foreground time per package in [start, end), from raw usage events. The maths
     * lives in [ForegroundTime]; this only reads and translates the events.
     */
    private fun usageBetween(start: Long, end: Long): Map<String, Long> {
        val raw = runCatching { usm.queryEvents(start, end) }.getOrNull() ?: return emptyMap()
        val events = ArrayList<UsageEvent>()
        val e = UsageEvents.Event()
        while (raw.hasNextEvent()) {
            raw.getNextEvent(e)
            val type = when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> UsageEvent.Type.RESUMED
                UsageEvents.Event.ACTIVITY_PAUSED -> UsageEvent.Type.PAUSED
                UsageEvents.Event.ACTIVITY_STOPPED -> UsageEvent.Type.STOPPED
                UsageEvents.Event.SCREEN_INTERACTIVE -> UsageEvent.Type.SCREEN_ON
                UsageEvents.Event.SCREEN_NON_INTERACTIVE -> UsageEvent.Type.SCREEN_OFF
                UsageEvents.Event.KEYGUARD_SHOWN -> UsageEvent.Type.KEYGUARD_SHOWN
                UsageEvents.Event.KEYGUARD_HIDDEN -> UsageEvent.Type.KEYGUARD_HIDDEN
                UsageEvents.Event.DEVICE_SHUTDOWN -> UsageEvent.Type.SHUTDOWN
                UsageEvents.Event.DEVICE_STARTUP -> UsageEvent.Type.STARTUP
                else -> continue
            }
            events += UsageEvent(type, e.timeStamp, e.packageName, e.className)
        }
        val totals = HashMap(ForegroundTime.totals(events, start, end))
        totals.remove(context.packageName)
        return totals
    }

    fun todayMinutes(packageName: String): Int =
        ((todayUsage()[packageName] ?: 0L) / 60_000L).toInt()
}
