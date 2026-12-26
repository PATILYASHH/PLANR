package com.exosynk.planr

import android.Manifest
import android.app.ActivityManager
import android.app.ActivityManager.RunningAppProcessInfo
import android.app.AppOpsManager
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.provider.CalendarContract
import android.provider.CalendarContract.Instances
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.Settings
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.connect.Conectr
import com.exosynk.planr.connect.PlanrAi
import com.exosynk.planr.connect.XpencDues
import com.exosynk.planr.routine.Orbtr
import com.exosynk.planr.ui.components.Snack
import com.exosynk.planr.ui.components.SnackMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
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
import org.robolectric.shadows.ShadowApplicationPackageManager
import org.robolectric.shadows.ShadowNotificationManager
import org.robolectric.shadows.ShadowSettings
import java.io.ByteArrayOutputStream
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/** What else is on the phone: its clock, what it allows, its calendar and CONECTR. */

fun Application.use24Hours(yes: Boolean) {
    Settings.System.putString(contentResolver, Settings.System.TIME_12_24, if (yes) "24" else "12")
}

/** The test phone doesn't know PLANR's icon by itself. */
fun Application.showsItsIcon() = shadowOf(packageManager).setApplicationIcon(packageName, getDrawable(R.mipmap.ic_launcher)!!)

/** Everything an alarm needs from the phone. For a test with the shadow [FullScreenAllowance]. */
fun Application.allowAlarms(yes: Boolean) {
    with(shadowOf(this)) { if (yes) grantPermissions(Manifest.permission.POST_NOTIFICATIONS) else denyPermissions(Manifest.permission.POST_NOTIFICATIONS) }
    FullScreenAllowance.allowed = yes
    ShadowAlarmManager.setCanScheduleExactAlarms(yes)
    ShadowSettings.setCanDrawOverlays(yes)
    shadowOf(getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(packageName, yes)
}

/** What a person answers in Android's settings, under "Modify system settings". */
fun Application.allowChangingSettings(yes: Boolean) =
    shadowOf(getSystemService(AppOpsManager::class.java)).setMode("android:write_settings", Process.myUid(), packageName, if (yes) AppOpsManager.MODE_ALLOWED else AppOpsManager.MODE_ERRORED)

/** Android 14's permission to fill the screen of a locked phone, which Robolectric doesn't know. */
@Implements(NotificationManager::class)
class FullScreenAllowance : ShadowNotificationManager() {
    @Implementation(minSdk = 34) fun canUseFullScreenIntent(): Boolean = allowed

    companion object {
        var allowed = true
    }
}

/** Which kinds of messages get past Do Not Disturb: Android asks whether the app may change that at all, which Robolectric leaves out. */
@Implements(NotificationManager::class)
class FakeChannels : ShadowNotificationManager() {
    @Implementation public override fun createNotificationChannel(channel: NotificationChannel) {
        if (!isNotificationPolicyAccessGranted) channel.setBypassDnd(false)
        super.createNotificationChannel(channel)
    }
}

/**
 * What a person answers when Android asks something for PLANR: whether it may, which file, which
 * folder. For screens shown with it as their LocalActivityResultRegistryOwner.
 */
class Answers(private val answer: (Any?) -> Any?) : ActivityResultRegistryOwner {
    val asked = mutableListOf<Any?>()

    override val activityResultRegistry = object : ActivityResultRegistry() {
        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
            asked += input
            dispatchResult(requestCode, answer(input))
        }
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

/** ORBTR, with the tags in [tags] that tell PLANR. */
class FakeOrbtr : FakeProvider() {
    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor =
        MatrixCursor(arrayOf("uid", "name", "last_tapped")).apply { tags.forEach { addRow(arrayOf(it.uid, it.name, it.lastTapped?.toString())) } }

    companion object {
        var tags = listOf<Orbtr.Tag>()

        /** @param allowed what Android asked for on ORBTR's behalf, and got a yes to. */
        fun install(app: Application, vararg tags: Orbtr.Tag, allowed: List<String> = listOf(Orbtr.READ_TAGS, Orbtr.RUN_ON_DEVICE)) {
            this.tags = tags.toList()
            app.hasApp(Orbtr.PACKAGE, "ORBTR")
            shadowOf(app).grantPermissions(*allowed.toTypedArray())
            Robolectric.buildContentProvider(FakeOrbtr::class.java).create("com.nfccontrol.nfcc_mobile.tags")
        }
    }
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

/** A folder of the phone that PLANR may write to, with what was written into it. */
class FakeFolder : FakeProvider() {
    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor =
        MatrixCursor(projection!!).apply {
            files.keys.forEach { name -> addRow(projection.map { if (it == Document.COLUMN_DOCUMENT_ID || it == Document.COLUMN_DISPLAY_NAME) name else null }) }
        }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method != "android:createDocument") return null
        refuses?.let { throw it }
        val name = extras!!.getString(Document.COLUMN_DISPLAY_NAME)!!
        return Bundle().apply { putParcelable("uri", file(name)) }
    }

    companion object {
        val TREE: Uri = DocumentsContract.buildTreeDocumentUri("com.example.files", "Backups")
        private val files = mutableMapOf<String, ByteArrayOutputStream>()

        /** What it says instead of taking a file. */
        var refuses: Exception? = null

        /** What happens on the phone while a file is written. */
        var whileWriting: () -> Unit = {}

        val names get() = files.keys.toList()

        /** An empty one. What is written to one later replaces what was in it. */
        private fun file(name: String): Uri = DocumentsContract.buildDocumentUriUsingTree(TREE, name).also { uri ->
            files[name] = ByteArrayOutputStream()
            val here = shadowOf(ApplicationProvider.getApplicationContext<Application>().contentResolver)
            here.registerOutputStreamSupplier(uri) { whileWriting(); ByteArrayOutputStream().also { files[name] = it } }
            here.registerInputStreamSupplier(uri) { read(name).byteInputStream() }
        }

        /** Another phone saved [text] as [name]. */
        fun put(name: String, text: String) {
            file(name)
            files.getValue(name).write(text.toByteArray())
        }

        fun read(name: String) = files.getValue(name).toString("UTF-8")

        fun install() {
            files.clear()
            refuses = null
            whileWriting = {}
            Robolectric.buildContentProvider(FakeFolder::class.java).create(TREE.authority)
        }
    }
}

/** Whether PLANR is what the person looks at. */
fun Application.onScreen(yes: Boolean) = shadowOf(getSystemService(ActivityManager::class.java)).setProcesses(
    listOf(RunningAppProcessInfo(packageName, Process.myPid(), arrayOf(packageName)).apply {
        importance = if (yes) RunningAppProcessInfo.IMPORTANCE_FOREGROUND else RunningAppProcessInfo.IMPORTANCE_CACHED
    }),
)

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

/** CONECTR, installed and holding suggestions for PLANR, and what XPENC sent for it. */
class FakeConectr : FakeProvider() {
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? = when (method) {
        "aiRequests" -> Bundle().apply { putString("json", JSONObject().put("signedIn", true).put("requests", JSONArray(waiting)).toString()) }
        "aiAnswer" -> {
            answers += arg!! to extras!!.getString("status")!!
            extras.getString("result")?.let { results[arg] = JSONObject(it) }
            Bundle().apply { putBoolean("ok", true) }
        }
        "aiSnapshot" -> Bundle().apply { snapshots += arg; putBoolean("ok", true) }
        "aiSync" -> Bundle().apply { putBoolean("ok", true) }
        // Its notification carries a word that only it knows.
        "aiConfirmAccept" -> Bundle().apply { putBoolean("ok", extras!!.getString("token") == "token") }
        "dues" -> if (refuses) throw SecurityException("Who are you?") else Bundle().apply { putString("json", dues) }
        "places" -> if (refuses) throw SecurityException("Who are you?") else if (!carriesPlaces) null else Bundle().apply { asked++; putString("json", places); putString("watch", watched.lastOrNull()) }
        "watch" -> if (!carriesPlaces) null else Bundle().apply { watched += arg!!; putBoolean("ok", true) }
        else -> null
    }

    companion object {
        private var waiting = emptyList<JSONObject>()
        val answers = mutableListOf<Pair<String, String>>()

        /** What came with an answer, for the AI app. */
        val results = mutableMapOf<String, JSONObject>()

        /** What PLANR shared, one after the other. Null: it stopped sharing. */
        val snapshots = mutableListOf<String?>()

        /** What XPENC sent for PLANR, or null while it doesn't. */
        var dues: String? = null

        /** It doesn't take this for the real PLANR. */
        var refuses = false

        /** False: one from before it carried places. */
        var carriesPlaces = true

        /** What ExoMaps sent for PLANR, or null while it doesn't. */
        var places: String? = null

        /** What PLANR asked it to have watched, one after the other, and how often PLANR asked for news. */
        val watched = mutableListOf<String>()
        var asked = 0

        /** @param from the AI app, if CONECTR knows its name. */
        fun suggestion(id: String, action: String, payload: JSONObject, summary: String = "Something", from: String? = null) =
            JSONObject().put("id", id).put("action", action).put("payload", payload).put("summary", summary).apply { if (from != null) put("clientName", from) }

        /** Without [talks] it is one from before it knew PLANR. */
        fun installApp(app: Application, talks: Boolean = true) {
            dues = null
            refuses = false
            carriesPlaces = true
            places = null
            watched.clear()
            asked = 0
            answers.clear()
            results.clear()
            snapshots.clear()
            val provider = ProviderInfo().apply { authority = Conectr.AUTHORITY; packageName = Conectr.PACKAGE; name = "PlanrProvider"; exported = true }
            shadowOf(app.packageManager).installPackage(PackageInfo().apply { packageName = Conectr.PACKAGE; if (talks) providers = arrayOf(provider) })
            if (talks) Robolectric.buildContentProvider(FakeConectr::class.java).create(Conectr.AUTHORITY)
        }

        /** With "Share with AI" turned on in PLANR. */
        fun install(app: Application, vararg suggestions: JSONObject) {
            installApp(app)
            brings(*suggestions)
            runBlocking { PlanrAi.setOn(app, true); PlanrAi.takeIn(app) }
        }

        /** What is in its list from now on. PLANR doesn't know until it looks. */
        fun brings(vararg suggestions: JSONObject) {
            waiting = suggestions.toList()
        }

        /** What PLANR remembers of it outlives a test. */
        fun remove(app: Application) = runBlocking { PlanrAi.setOn(app, false); PlanrAi.forget(); XpencDues.clear(app) }
    }
}

/** Which certificate an app is signed with. The test library can't answer that by itself. */
@Implements(className = "android.app.ApplicationPackageManager", isInAndroidSdk = false)
class FakeSignatures : ShadowApplicationPackageManager() {
    @Implementation fun hasSigningCertificate(app: String, certificate: ByteArray, type: Int): Boolean =
        type == PackageManager.CERT_INPUT_SHA256 && signed[app] == certificate.joinToString("") { "%02x".format(it) }

    companion object {
        /** SHA-256 of the certificate, by the app's package. */
        val signed = mutableMapOf<String, String>()
    }
}

/** What PLANR said at the bottom of the screen, where nothing is showing it. Until then its screen goes on. */
fun nextMessage(): SnackMessage = runBlocking {
    withTimeout(5_000) {
        val next = async(Dispatchers.Default) { Snack.messages.first() }
        while (!next.isCompleted) {
            shadowOf(Looper.getMainLooper()).idle()
            delay(5)
        }
        next.await()
    }
}

fun forgetMessages() = runBlocking { while (withTimeoutOrNull(20) { Snack.messages.first() } != null) Unit }
