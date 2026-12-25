package com.exosynk.planr

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.CalendarContract
import android.provider.CalendarContract.Instances
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.Settings
import com.exosynk.planr.connect.Conectr
import com.exosynk.planr.connect.PlanrAi
import com.exosynk.planr.ui.components.Snack
import com.exosynk.planr.ui.components.SnackMessage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.fakes.RoboCursor
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowNotificationManager
import org.robolectric.shadows.ShadowSettings
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/** What else is on the phone: its clock, what it allows, its calendar and CONECTR. */

fun Application.use24Hours(yes: Boolean) {
    Settings.System.putString(contentResolver, Settings.System.TIME_12_24, if (yes) "24" else "12")
}

/** Everything an alarm needs from the phone. For a test with the shadow [FullScreenAllowance]. */
fun Application.allowAlarms(yes: Boolean) {
    with(shadowOf(this)) { if (yes) grantPermissions(Manifest.permission.POST_NOTIFICATIONS) else denyPermissions(Manifest.permission.POST_NOTIFICATIONS) }
    FullScreenAllowance.allowed = yes
    ShadowAlarmManager.setCanScheduleExactAlarms(yes)
    ShadowSettings.setCanDrawOverlays(yes)
    shadowOf(getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(packageName, yes)
}

/** Android 14's permission to fill the screen of a locked phone, which Robolectric doesn't know. */
@Implements(NotificationManager::class)
class FullScreenAllowance : ShadowNotificationManager() {
    @Implementation(minSdk = 34) fun canUseFullScreenIntent(): Boolean = allowed

    companion object {
        var allowed = true
    }
}

abstract class FakeProvider : ContentProvider() {
    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
}

/** The phone's calendar, with what is in [events]. */
class FakeCalendar : FakeProvider() {
    class Event(val id: Long, val title: String, val begin: LocalDateTime, val end: LocalDateTime, val allDay: Boolean = false, val where: String? = null)

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor =
        MatrixCursor(projection!!).apply {
            events.forEach { e ->
                val zone = if (e.allDay) ZoneOffset.UTC else ZoneId.systemDefault()
                fun ms(at: LocalDateTime) = at.atZone(zone).toInstant().toEpochMilli()
                val row = mapOf(
                    Instances.EVENT_ID to e.id, Instances.TITLE to e.title, Instances.BEGIN to ms(e.begin), Instances.END to ms(e.end),
                    Instances.ALL_DAY to (if (e.allDay) 1 else 0), Instances.EVENT_LOCATION to e.where,
                )
                addRow(projection.map { row[it] })
            }
        }

    companion object {
        private var events = emptyList<Event>()

        fun install(app: Application, vararg events: Event) {
            this.events = events.toList()
            shadowOf(app).grantPermissions(Manifest.permission.READ_CALENDAR)
            Robolectric.buildContentProvider(FakeCalendar::class.java).create(CalendarContract.AUTHORITY)
        }
    }
}

/** An app with an icon to start it by. */
fun Application.hasApp(packageName: String, name: String) {
    val apps = shadowOf(packageManager)
    apps.installPackage(PackageInfo().apply {
        this.packageName = packageName
        applicationInfo = ApplicationInfo().apply { this.packageName = packageName; nonLocalizedLabel = name }
    })
    val start = ComponentName(packageName, "$packageName.Start")
    apps.addActivityIfNotPresent(start)
    apps.addIntentFilterForActivity(start, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
}

/** Lets PLANR read the contacts, where looking for [typed] finds [people]. */
fun Application.hasContacts(typed: String, vararg people: Pair<String, String>) {
    shadowOf(this).grantPermissions(Manifest.permission.READ_CONTACTS)
    val found = object : RoboCursor() {
        // A real one is a new one each time it is asked for.
        override fun close() { moveToPosition(-1) }
    }
    found.setColumnNames(listOf(Phone.DISPLAY_NAME, Phone.NUMBER, Phone.TYPE, Phone.LABEL))
    found.setResults(people.map { (name, number) -> arrayOf<Any?>(name, number, Phone.TYPE_MOBILE, null) }.toTypedArray())
    shadowOf(contentResolver).setCursor(Uri.withAppendedPath(Phone.CONTENT_FILTER_URI, Uri.encode(typed)), found)
}

/** CONECTR, installed and holding suggestions for PLANR. */
class FakeConectr : FakeProvider() {
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? = when (method) {
        "aiRequests" -> Bundle().apply { putString("json", JSONObject().put("signedIn", true).put("requests", JSONArray(waiting)).toString()) }
        "aiAnswer" -> {
            answers += arg!! to extras!!.getString("status")!!
            Bundle().apply { putBoolean("ok", true) }
        }
        "aiSnapshot", "aiSync" -> Bundle().apply { putBoolean("ok", true) }
        else -> null
    }

    companion object {
        private var waiting = emptyList<JSONObject>()
        val answers = mutableListOf<Pair<String, String>>()

        fun suggestion(id: String, action: String, payload: JSONObject, summary: String = "Something") =
            JSONObject().put("id", id).put("action", action).put("payload", payload).put("summary", summary)

        /** With "Share with AI" turned on in PLANR. */
        fun install(app: Application, vararg suggestions: JSONObject) {
            waiting = suggestions.toList()
            answers.clear()
            val provider = ProviderInfo().apply { authority = Conectr.AUTHORITY; packageName = Conectr.PACKAGE; name = "PlanrProvider"; exported = true }
            shadowOf(app.packageManager).installPackage(PackageInfo().apply { packageName = Conectr.PACKAGE; providers = arrayOf(provider) })
            Robolectric.buildContentProvider(FakeConectr::class.java).create(Conectr.AUTHORITY)
            runBlocking { PlanrAi.setOn(app, true); PlanrAi.refresh(app) }
        }

        /** What PLANR remembers of it outlives a test. */
        fun remove(app: Application) = runBlocking { PlanrAi.setOn(app, false) }
    }
}

/** What PLANR said at the bottom of the screen, where nothing is showing it. */
fun nextMessage(): SnackMessage = runBlocking { withTimeout(5_000) { Snack.messages.first() } }

fun forgetMessages() = runBlocking { while (withTimeoutOrNull(20) { Snack.messages.first() } != null) Unit }
