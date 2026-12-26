package com.exosynk.planr

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What the installed app declares: no more than a planner needs, and everything a planner had. */
@RunWith(RobolectricTestRunner::class)
class ManifestTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    private val installed = context.packageManager.getPackageInfo(
        context.packageName,
        PackageManager.GET_PERMISSIONS or PackageManager.GET_ACTIVITIES or
            PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS,
    )

    private val permissions = installed.requestedPermissions.orEmpty().toList()

    @Test
    fun neverGoesOnline() {
        assertTrue(permissions.none { it == "android.permission.INTERNET" || it == "android.permission.ACCESS_NETWORK_STATE" })
    }

    /** Places come from ExoMaps, through CONECTR. PLANR itself doesn't know where you are. */
    @Test
    fun neverAsksWhereYouAre() {
        assertEquals(emptyList<String>(), permissions.filter { "LOCATION" in it || "NEARBY_WIFI" in it || "BLUETOOTH_SCAN" in it })
    }

    @Test
    fun doesNotAskToWatchThePhone() {
        val watching = setOf("android.permission.PACKAGE_USAGE_STATS", "android.permission.READ_PHONE_STATE")
        assertEquals(emptyList<String>(), permissions.filter { it in watching })
        assertEquals(
            emptyList<String>(),
            installed.services.orEmpty().filter { it.permission == "android.permission.BIND_ACCESSIBILITY_SERVICE" }.map { it.name },
        )
        assertEquals(
            emptyList<String>(),
            installed.receivers.orEmpty().filter { it.permission == "android.permission.BIND_DEVICE_ADMIN" }.map { it.name },
        )
    }

    /** Home screen icons, widgets, tiles, alarms already set and other apps point at these names. */
    @Test
    fun keepsTheNamesOtherThingsPointAt() {
        val declared = (installed.activities.orEmpty().toList() + installed.services.orEmpty() + installed.receivers.orEmpty())
            .map { it.name.removePrefix("com.exosynk.planr") }
        val kept = listOf(
            ".ui.MainActivity", ".smart.ShareActivity", ".alarm.AlarmRingActivity",
            ".alarm.AlarmService", ".alarm.AlarmReceiver", ".reminder.ReminderReceiver", ".routine.RoutineReceiver",
            ".engine.BootReceiver", ".engine.QuickAddTileService",
            ".ui.widget.PlanrWidget", ".ui.widget.TodayWidget", ".ui.widget.QuickAddWidget",
        )
        assertEquals(emptyList<String>(), kept - declared.toSet())
    }

    @Test
    fun offersOneTile() {
        val tiles = context.packageManager.queryIntentServices(Intent("android.service.quicksettings.action.QS_TILE"), 0)
            .map { it.serviceInfo }.filter { it.packageName == context.packageName }
        assertEquals(listOf("com.exosynk.planr.engine.QuickAddTileService"), tiles.map { it.name })
    }
}
