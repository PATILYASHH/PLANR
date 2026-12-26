package com.exosynk.planr.routine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.ContextCompat
import com.exosynk.planr.PlanrApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.Duration
import java.time.LocalDateTime

/**
 * ORBTR (it was called NFCC), ExoSynk's NFC and multi-device app. PLANR has no internet
 * permission, so ORBTR does two things for it, app to app on the phone:
 *
 * - It tells PLANR when a tag is tapped, with [ACTION_TAG_TAPPED]. PLANR believes it only if ORBTR's
 *   own list of tags ([tags]) says that tag was tapped just now, so another app can't make one up.
 * - It runs a step on a computer paired with this phone ([runIntent]), over its own encrypted link.
 *
 * Android asks the user before PLANR may do either ([READ_TAGS], [RUN_ON_DEVICE]).
 */
object Orbtr {
    const val PACKAGE = "com.nfccontrol.nfcc_mobile"
    const val READ_TAGS = "com.nfccontrol.permission.READ_TAGS"
    const val RUN_ON_DEVICE = "com.nfccontrol.permission.RUN_ON_DEVICE"

    const val ACTION_TAG_TAPPED = "com.exosynk.planr.action.TAG_TAPPED"
    const val EXTRA_UID = "uid"

    const val ACTION_RUN_ON_DEVICE = "com.nfccontrol.action.RUN_ON_DEVICE"
    const val EXTRA_ACTION = "action"
    const val EXTRA_PARAMS = "params"
    const val EXTRA_LABEL = "label"

    /** Where ORBTR can be downloaded. */
    const val DOWNLOAD = "https://github.com/PATILYASHH/ORBTR/releases/latest"

    private const val TAGS = "content://com.nfccontrol.nfcc_mobile.tags/tags"

    /** How far ORBTR's time of the last tap may be from now for a tap to count. */
    private const val FRESH_SECONDS = 120L

    /** A tag that tells PLANR when it is tapped, as ORBTR lists it. */
    data class Tag(val uid: String, val name: String?, val lastTapped: LocalDateTime?)

    fun installed(context: Context): Boolean =
        runCatching { context.packageManager.getPackageInfo(PACKAGE, 0) }.isSuccess

    fun allowed(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    /** The tags that tell PLANR, or none when ORBTR isn't there or may not be asked. */
    fun tags(context: Context): List<Tag> {
        if (!installed(context) || !allowed(context, READ_TAGS)) return emptyList()
        return runCatching {
            context.contentResolver.query(Uri.parse(TAGS), null, null, null, null)?.use { c ->
                val uid = c.getColumnIndex("uid")
                val name = c.getColumnIndex("name")
                val last = c.getColumnIndex("last_tapped")
                if (uid < 0) return@use emptyList()
                buildList {
                    while (c.moveToNext()) {
                        val id = c.getString(uid)?.takeIf { it.isNotBlank() } ?: continue
                        add(
                            Tag(
                                uid = id,
                                name = if (name < 0) null else c.getString(name)?.takeIf { it.isNotBlank() },
                                lastTapped = if (last < 0) null else time(c.getString(last)),
                            )
                        )
                    }
                }
            }.orEmpty()
        }.getOrDefault(emptyList())
    }

    /** ORBTR keeps local times like "2026-12-26T17:30:05.123456". */
    fun time(text: String?): LocalDateTime? = text?.let { runCatching { LocalDateTime.parse(it.trim()) }.getOrNull() }

    /** True if ORBTR's own list says [uid] was tapped just now. */
    fun tappedJustNow(tags: List<Tag>, uid: String, now: LocalDateTime): Boolean {
        val at = tags.firstOrNull { it.uid == uid }?.lastTapped ?: return false
        return Duration.between(at, now).abs().seconds <= FRESH_SECONDS
    }

    /** Asks ORBTR to run [step] on the paired computer. */
    fun runIntent(step: Action.OnDevice): Intent =
        Intent(ACTION_RUN_ON_DEVICE)
            .setPackage(PACKAGE)
            .addCategory(Intent.CATEGORY_DEFAULT)
            .putExtra(EXTRA_ACTION, step.command.id)
            .putExtra(EXTRA_PARAMS, params(step).toString())
            .putExtra(EXTRA_LABEL, step.command.title)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun params(step: Action.OnDevice): JSONObject =
        JSONObject().apply { step.command.param?.let { put(it, step.value) } }
}

/**
 * What PLANR can ask ORBTR to do on a paired computer. [id] is the action's name in ORBTR,
 * [asks] what has to be filled in, and [param] where ORBTR finds it.
 */
enum class DeviceCommand(val id: String, val title: String, val asks: String? = null, val param: String? = null) {
    OPEN_LINK("openUrl", "Open a link", "Link", "url"),
    OPEN_APP("launchApp", "Open an app", "App name", "name"),
    PLAY_PAUSE("mediaPlayPause", "Play or pause"),
    NEXT_TRACK("mediaNext", "Next track"),
    MUTE("toggleMute", "Mute or unmute"),
    LOCK("lockPc", "Lock the screen"),
    SLEEP("sleepPc", "Put it to sleep"),
    SCREENSHOT("screenshot", "Take a screenshot"),
    ;

    companion object {
        fun of(id: String): DeviceCommand? = entries.firstOrNull { it.id == id }

        /** A link ORBTR's computer app will open. */
        fun isLink(text: String): Boolean = text.trim().let {
            (it.startsWith("https://") || it.startsWith("http://")) && it.length > 8 && it.none(Char::isWhitespace)
        }
    }
}

/** ORBTR's broadcast that a tag was tapped. Checked against ORBTR's own list before a routine runs. */
class TagTapReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Orbtr.ACTION_TAG_TAPPED) return
        val uid = intent.getStringExtra(Orbtr.EXTRA_UID)?.trim()?.take(64)?.takeIf { it.isNotEmpty() } ?: return
        val app = context.applicationContext
        val pending = goAsync()
        PlanrApp.instance.appScope.launch(Dispatchers.IO) {
            try {
                if (Orbtr.tappedJustNow(Orbtr.tags(app), uid, LocalDateTime.now())) {
                    RoutineEngine.handleNow(RoutineEvent.Happened(Moment.TagTapped(uid)))
                }
            } finally {
                pending.finish()
            }
        }
    }
}
