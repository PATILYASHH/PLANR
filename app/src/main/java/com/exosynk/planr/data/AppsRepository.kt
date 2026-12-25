package com.exosynk.planr.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

data class InstalledApp(val packageName: String, val label: String)

/** The apps on this phone, for routines that open one. */
class AppsRepository(private val context: Context) {

    private val pm: PackageManager = context.packageManager

    @Volatile private var cachedLaunchable: List<InstalledApp>? = null
    @Volatile private var cachedAt = 0L

    /** Apps with a launcher icon, excluding PLANR itself. Cached for 10 minutes. */
    fun launchableApps(forceRefresh: Boolean = false): List<InstalledApp> {
        val now = System.currentTimeMillis()
        cachedLaunchable?.let { if (!forceRefresh && now - cachedAt < 10 * 60_000L) return it }
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(intent, 0)
            .map { it.activityInfo.packageName }
            .distinct()
            .filter { it != context.packageName }
            .map { InstalledApp(it, labelOf(it)) }
            .sortedBy { it.label.lowercase() }
        cachedLaunchable = apps
        cachedAt = now
        return apps
    }

    fun labelOf(packageName: String): String = runCatching {
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    }.getOrDefault(packageName)

    fun launchIntent(packageName: String): Intent? = pm.getLaunchIntentForPackage(packageName)
}
