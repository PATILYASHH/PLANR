package com.exosynk.planr.routine

import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Intent
import android.media.AudioManager
import android.provider.Settings
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.Alarms
import com.exosynk.planr.engine.Notifier
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.today.TodaySummary
import org.json.JSONObject
import java.time.LocalDateTime

/**
 * One step of a routine at a time: what it is about to change, doing it, and the way back.
 * What the phone was like before is kept as JSON, under names PLANR 0.9.0 already used.
 */
object Steps {

    private const val DND = "dnd"
    private const val RINGER = "ringer"
    private const val MEDIA = "media"
    private const val GROUPS = "groups"

    /** Writes into [before] how the phone is where [a] will change it. What is there already stays: it is from the start. */
    suspend fun remember(app: PlanrApp, a: Action, before: JSONObject) {
        when (a) {
            is Action.Dnd -> silence(app)?.let { before.first(DND, it.currentInterruptionFilter) }
            is Action.Ringer -> before.first(RINGER, app.audio.ringerMode)
            is Action.MediaVolume -> before.first(MEDIA, app.audio.getStreamVolume(AudioManager.STREAM_MUSIC))
            is Action.AlarmGroupSwitch -> app.db.alarmGroupDao().getAll().firstOrNull { it.id == a.groupId }
                ?.let { before.of(GROUPS).first(a.groupId.toString(), it.enabled) }
            else -> Unit
        }
    }

    suspend fun perform(app: PlanrApp, a: Action) {
        when (a) {
            is Action.Dnd -> silence(app)?.setInterruptionFilter(
                if (a.on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL,
            )
            is Action.Ringer -> app.audio.ringerMode = when (a.mode) {
                RingerMode.SOUND -> AudioManager.RINGER_MODE_NORMAL
                RingerMode.VIBRATE -> AudioManager.RINGER_MODE_VIBRATE
                RingerMode.SILENT -> AudioManager.RINGER_MODE_SILENT
            }
            is Action.MediaVolume -> app.audio.run { setStreamVolume(AudioManager.STREAM_MUSIC, getStreamMaxVolume(AudioManager.STREAM_MUSIC) * a.percent / 100, 0) }
            is Action.AlarmGroupSwitch -> Alarms.setGroupEnabled(app, a.groupId, a.on)
            is Action.Notify -> Notifier.routine(app, a.text)
            Action.TodayBrief -> LocalDateTime.now().let { Notifier.today(app, TodaySummary.text(TodaySummary.load(it), it, TimeText.of(app))) }
            is Action.OpenApp -> {
                val launch = app.apps.launchIntent(a.packageName)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) ?: return
                if (mayOpenApps(app)) app.startActivity(launch) else Notifier.openApp(app, a.packageName, launch)
            }
            else -> Unit
        }
    }

    /** Puts back what [before] knows. One thing that can't be done doesn't keep the others from it. */
    suspend fun putBack(app: PlanrApp, before: JSONObject) {
        attempt { if (before.has(MEDIA)) app.audio.setStreamVolume(AudioManager.STREAM_MUSIC, before.getInt(MEDIA), 0) }
        attempt { if (before.has(RINGER)) app.audio.ringerMode = before.getInt(RINGER) }
        attempt { if (before.has(DND)) silence(app)?.setInterruptionFilter(before.getInt(DND)) }
        before.optJSONObject(GROUPS)?.let { groups ->
            groups.keys().asSequence().toList().forEach { id -> attempt { Alarms.setGroupEnabled(app, id.toLong(), groups.getBoolean(id)) } }
        }
    }

    /**
     * One routine ends while another that started later still runs: what both changed stays as the
     * later one has it, and [to] now knows how it was before both. Returns what is left to put back.
     */
    fun handOver(from: JSONObject, to: JSONObject): JSONObject {
        val left = JSONObject()
        from.keys().forEach { key ->
            val ours = from.get(key)
            val theirs = to.opt(key)
            when {
                theirs == null -> left.put(key, ours)
                ours is JSONObject && theirs is JSONObject -> handOver(ours, theirs).let { if (it.length() > 0) left.put(key, it) }
                else -> to.put(key, ours)
            }
        }
        return left
    }

    /** Null without the right to touch Do Not Disturb. */
    private fun silence(app: PlanrApp): NotificationManager? =
        app.getSystemService(NotificationManager::class.java)?.takeIf { it.isNotificationPolicyAccessGranted }

    private val PlanrApp.audio: AudioManager get() = getSystemService(AudioManager::class.java)

    private fun JSONObject.first(key: String, value: Any) {
        if (!has(key)) put(key, value)
    }

    private fun JSONObject.of(key: String): JSONObject = optJSONObject(key) ?: JSONObject().also { put(key, it) }

    private inline fun attempt(what: () -> Unit) {
        runCatching(what)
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
}
