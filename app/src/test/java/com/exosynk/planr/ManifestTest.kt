package com.exosynk.planr

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.connect.PlaceNews
import com.exosynk.planr.phone.PairedDevices
import com.exosynk.planr.phone.WifiJoin
import com.exosynk.planr.routine.Running
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.xmlpull.v1.XmlPullParser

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
            ".alarm.AlarmService", ".alarm.AlarmReceiver", ".reminder.ReminderReceiver", ".routine.RoutineReceiver", ".routine.TagTapReceiver",
            ".engine.BootReceiver", ".engine.QuickAddTileService",
            ".ui.widget.PlanrWidget", ".ui.widget.TodayWidget", ".ui.widget.QuickAddWidget",
        )
        assertEquals(emptyList<String>(), kept - declared.toSet())
    }

    /**
     * Setting up a new phone from this one copies the files of every app, also of those that are left
     * out of backups. Passwords don't go along, and neither does what is only true for this phone.
     */
    @Test
    fun whatStaysOnThisPhone() {
        WifiJoin.setPassword(context, "Office", "correct horse")
        WifiJoin.askAndroid(context, "Office")
        PairedDevices.heard(context, "00:11:22:33:44:55", true)
        PlaceNews.refresh(context)
        Running(context).start(1)

        val manifest = context.assets.openXmlResourceParser("AndroidManifest.xml")
        while (manifest.name != "application") manifest.next()
        val rules = context.resources.getXml(manifest.getAttributeResourceValue("http://schemas.android.com/apk/res/android", "dataExtractionRules", 0))
        val stays = mutableListOf<String>()
        var on = ""
        while (rules.next() != XmlPullParser.END_DOCUMENT) if (rules.eventType == XmlPullParser.START_TAG) {
            if (rules.depth == 2) on = rules.name
            if (rules.name == "exclude" && on == "device-transfer" && rules.getAttributeValue(null, "domain") == "sharedpref") stays += rules.getAttributeValue(null, "path")
        }
        assertEquals(listOf("wifi_passwords.xml", "wifi_question.xml", "devices_heard.xml", "place_news.xml", "routine_state.xml"), stays)
        assertEquals("a file of that name", stays, stays.filter { File(context.dataDir, "shared_prefs/$it").exists() })
    }

    @Test
    fun offersOneTile() {
        val tiles = context.packageManager.queryIntentServices(Intent("android.service.quicksettings.action.QS_TILE"), 0)
            .map { it.serviceInfo }.filter { it.packageName == context.packageName }
        assertEquals(listOf("com.exosynk.planr.engine.QuickAddTileService"), tiles.map { it.name })
    }
}
