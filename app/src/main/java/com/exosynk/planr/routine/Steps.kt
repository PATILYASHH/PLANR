package com.exosynk.planr.routine

import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.provider.Settings
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.Alarms
import com.exosynk.planr.engine.Notifier
import com.exosynk.planr.phone.PairedDevices
import com.exosynk.planr.phone.Radio
import com.exosynk.planr.phone.Radios
import com.exosynk.planr.phone.Screen
import com.exosynk.planr.phone.Sound
import com.exosynk.planr.phone.WifiJoin
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.today.TodaySummary
import org.json.JSONObject
import java.time.LocalDateTime

/**
 * One time that [r] does its steps, or goes back: what a step is about to change, doing it, and the
 * way back. How the phone was before is kept as JSON, under names PLANR 0.9.0 already used.
 * [byHand]: the person pressed a button for it just now.
 */
class Steps(private val app: PlanrApp, private val r: Routine, private val byHand: Boolean = false) {

    private val steps = r.parsedActions

    /** The switches that already wait for a tap. */
    private val asked = mutableSetOf<Radio>()

    /** The speaker that the next volume is for: a step connected it, or the routine runs because it connected. Null: whatever plays. */
    private var speaker: String? = PairedDevices.all(app).firstOrNull { d ->
        d.connected && d.plays && r.parsedTrigger.conditions.any { it is Trigger.Bluetooth && it.connected && it.address == d.address }
    }?.address

    private var speakerIsMissing = false

    /** It turns Do Not Disturb on, so what it says until it ends has to get past that. */
    private var pastDnd = steps.any { it is Action.Dnd && it.on } && silence() != null

    /** Whether there is something to do [a] on. A volume that is meant for a speaker waits for it, and isn't for the phone if it doesn't come. */
    suspend fun canDo(a: Action): Boolean {
        val wanted = speaker
        if (a !is Action.MediaVolume || wanted == null) return true
        return !speakerIsMissing && (Sound.goesTo(app, wanted) || steps.none { it is Action.ConnectDevice && it.address == wanted })
    }

    /** Writes into [before] how the phone is where [a] will change it. What is there already stays: it is from the start. */
    suspend fun remember(a: Action, before: JSONObject) {
        when (a) {
            is Action.Wifi -> Radios.isOn(app, Radio.WIFI)?.let { before.first(WIFI, it) }
            is Action.JoinWifi -> before.of(JOINED).first(a.name, WifiJoin.isSuggested(app, a.name))
            is Action.Bluetooth -> Radios.isOn(app, Radio.BLUETOOTH)?.let { before.first(BLUETOOTH, it) }
            is Action.ConnectDevice -> before.of(DEVICES).first(a.address, PairedDevices.isConnected(app, a.address) == true)
            is Action.Dnd -> silence()?.let { before.first(DND, it.currentInterruptionFilter) }
            is Action.Ringer -> before.first(RINGER, app.audio.ringerMode)
            // PLANR 0.9.0 wrote only a number.
            is Action.MediaVolume -> if (before.opt(MEDIA) !is Int) before.of(MEDIA).first(Sound.output(app), Sound.level(app))
            is Action.Brightness -> if (Screen.allowed(app)) Screen.level(app)?.let { before.first(LIGHT, it.light); before.first(ADAPTS, it.automatic) }
            is Action.AutoRotate -> if (Screen.allowed(app)) Screen.turns(app)?.let { before.first(TURNS, it) }
            is Action.AlarmGroupSwitch -> app.db.alarmGroupDao().getAll().firstOrNull { it.id == a.groupId }
                ?.let { before.of(GROUPS).first(a.groupId.toString(), it.enabled) }
            is Action.Notify, Action.TodayBrief, is Action.OpenApp, is Action.OnDevice -> Unit
        }
    }

    suspend fun perform(a: Action) {
        when (a) {
            is Action.Wifi -> switch(Radio.WIFI, a.on, a.bySelf)
            is Action.JoinWifi -> {
                WifiJoin.join(app, a.name)
                if (Radios.isOn(app, Radio.WIFI) == false) askForATap(Radio.WIFI, true)
            }
            is Action.Bluetooth -> switch(Radio.BLUETOOTH, a.on, a.bySelf)
            is Action.ConnectDevice -> connect(a)
            is Action.Dnd -> silence()?.setInterruptionFilter(
                if (a.on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL,
            )
            is Action.Ringer -> app.audio.ringerMode = when (a.mode) {
                RingerMode.SOUND -> AudioManager.RINGER_MODE_NORMAL
                RingerMode.VIBRATE -> AudioManager.RINGER_MODE_VIBRATE
                RingerMode.SILENT -> AudioManager.RINGER_MODE_SILENT
            }
            is Action.MediaVolume -> Sound.set(app, a.percent)
            is Action.Brightness -> if (Screen.allowed(app)) Screen.set(app, a.percent)
            is Action.AutoRotate -> if (Screen.allowed(app)) Screen.setTurns(app, a.on)
            is Action.AlarmGroupSwitch -> Alarms.setGroupEnabled(app, a.groupId, a.on)
            is Action.Notify -> Notifier.routine(app, a.text, pastDnd)
            Action.TodayBrief -> LocalDateTime.now().let { Notifier.today(app, TodaySummary.text(TodaySummary.load(it), it, TimeText.of(app)), pastDnd) }
            is Action.OpenApp -> {
                val launch = app.apps.launchIntent(a.packageName)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) ?: return
                // Android lets an app open another one only while it is on screen itself, or with the "display over
                // other apps" permission PLANR's alarms ask for. Otherwise a notification to tap takes its place.
                if (Settings.canDrawOverlays(app) || isOnScreen()) app.startActivity(launch) else Notifier.openApp(app, a.packageName, launch, pastDnd)
            }
            is Action.OnDevice -> when {
                // The routine's form says what is missing. Here it only says why nothing happened.
                !Orbtr.installed(app) -> Notifier.routine(app, "Install ORBTR to ${a.command.title.lowercase()} on your computer.", pastDnd)
                !Orbtr.allowed(app, Orbtr.RUN_ON_DEVICE) -> Notifier.routine(app, "${r.name}: PLANR may not use ORBTR yet. Open the routine to allow it.", pastDnd)
                Settings.canDrawOverlays(app) || isOnScreen() -> app.startActivity(Orbtr.runIntent(a))
                else -> Notifier.openApp(app, Orbtr.PACKAGE, Orbtr.runIntent(a), pastDnd)
            }
        }
    }

    private suspend fun connect(a: Action.ConnectDevice) {
        speaker = a.address
        speakerIsMissing = true
        if (PairedDevices.allowed(app) && Radios.isOn(app, Radio.BLUETOOTH) == false) return askForATap(Radio.BLUETOOTH, true)
        Notifier.noTap(app, r.id, Radio.BLUETOOTH)
        speakerIsMissing = !PairedDevices.connect(app, a.address)
        if (speakerIsMissing) Notifier.didNotConnect(app, r, a.name, pastDnd)
    }

    private suspend fun switch(radio: Radio, on: Boolean, bySelf: Boolean) {
        if (Radios.isOn(app, radio) == on || (bySelf && Radios.set(app, radio, on))) Notifier.noTap(app, r.id, radio) else askForATap(radio, on)
    }

    /** Once for each switch. At the press of a button it opens right away, but only one, or the second would hide the first. */
    private fun askForATap(radio: Radio, on: Boolean) {
        if (!asked.add(radio)) return
        if (byHand && asked.size == 1 && isOnScreen()) app.startActivity(OneTapActivity.intent(app, r.id, radio, on)) else Notifier.tapTo(app, r, radio, on, pastDnd)
    }

    /** Puts back what [before] knows. One thing that can't be done doesn't keep the others from it. */
    suspend fun putBack(before: JSONObject) {
        pastDnd = false
        attempt { volumeBack(before) }
        attempt { if (before.has(RINGER)) app.audio.ringerMode = before.getInt(RINGER) }
        attempt { if (before.has(DND)) silence()?.setInterruptionFilter(before.getInt(DND)) }
        before.each(GROUPS) { id, on -> Alarms.setGroupEnabled(app, id.toLong(), on) }
        attempt { if (before.has(LIGHT)) Screen.put(app, Screen.Level(before.getInt(LIGHT), before.optBoolean(ADAPTS))) }
        attempt { if (before.has(TURNS)) Screen.setTurns(app, before.getBoolean(TURNS)) }
        before.each(JOINED) { name, was -> if (!was && steps.none { it is Action.JoinWifi && it.name == name && !it.leave }) WifiJoin.leave(app, name) }
        val played = Sound.output(app)
        before.each(DEVICES) { address, was -> if (!was && PairedDevices.disconnect(app, address)) Sound.leaves(app, played) }
        // Now it may be the phone itself again, if the routine changed both.
        attempt { volumeBack(before) }
        attempt { if (before.has(BLUETOOTH)) switch(Radio.BLUETOOTH, before.getBoolean(BLUETOOTH), steps.any { it is Action.Bluetooth && it.bySelf }) }
        attempt { if (before.has(WIFI)) switch(Radio.WIFI, before.getBoolean(WIFI), steps.any { it is Action.Wifi && it.bySelf }) }
    }

    /** Only for what plays now: no app can change the volume of a speaker that isn't there. */
    private fun volumeBack(before: JSONObject) {
        when (val was = before.opt(MEDIA)) {
            is Int -> { Sound.put(app, was); before.remove(MEDIA) }
            is JSONObject -> Sound.output(app).let { to -> if (was.has(to)) { Sound.put(app, was.getInt(to)); was.remove(to) } }
        }
    }

    /** Null without the right to touch Do Not Disturb. */
    private fun silence(): NotificationManager? =
        app.getSystemService(NotificationManager::class.java)?.takeIf { it.isNotificationPolicyAccessGranted }

    private val PlanrApp.audio: AudioManager get() = getSystemService(AudioManager::class.java)

    /** Whether PLANR is what the person looks at. */
    private fun isOnScreen(): Boolean =
        ActivityManager.RunningAppProcessInfo().also { ActivityManager.getMyMemoryState(it) }.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND

    companion object {
        /** Whether this phone lets PLANR do [a] without a tap. */
        fun isBySelf(c: Context, a: Action): Boolean = when (a) {
            is Action.Wifi -> a.bySelf && Radios.canBySelf(c, Radio.WIFI)
            is Action.Bluetooth -> a.bySelf && Radios.canBySelf(c, Radio.BLUETOOTH)
            is Action.OpenApp, is Action.OnDevice -> Settings.canDrawOverlays(c)
            else -> true
        }

        private const val WIFI = "wifi"
        private const val JOINED = "joined"
        private const val BLUETOOTH = "bluetooth"
        private const val DEVICES = "devices"
        private const val DND = "dnd"
        private const val RINGER = "ringer"
        private const val MEDIA = "media"
        private const val LIGHT = "brightness"
        private const val ADAPTS = "brightnessAuto"
        private const val TURNS = "autoRotate"
        private const val GROUPS = "groups"

        /** What couldn't be done while Bluetooth was off: connecting, and the volumes of what connects. */
        fun waitForBluetooth(steps: List<Action>): List<Action> =
            steps.dropWhile { it !is Action.ConnectDevice }.filter { it is Action.ConnectDevice || it is Action.MediaVolume }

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

        /** What [before] knows about networks that were joined. */
        fun onlyNetworks(before: JSONObject): JSONObject = JSONObject().apply { before.optJSONObject(JOINED)?.let { put(JOINED, it) } }

        private fun JSONObject.first(key: String, value: Any) {
            if (!has(key)) put(key, value)
        }

        private fun JSONObject.of(key: String): JSONObject = optJSONObject(key) ?: JSONObject().also { put(key, it) }

        private inline fun JSONObject.each(key: String, then: (String, Boolean) -> Unit) {
            val all = optJSONObject(key) ?: return
            all.keys().asSequence().toList().forEach { attempt { then(it, all.getBoolean(it)) } }
        }

        private inline fun attempt(what: () -> Unit) {
            runCatching(what)
        }
    }
}
