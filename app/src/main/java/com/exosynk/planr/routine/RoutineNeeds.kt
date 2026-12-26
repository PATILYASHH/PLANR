package com.exosynk.planr.routine

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.exosynk.planr.alarm.notificationSettings
import com.exosynk.planr.connect.PlaceNews
import com.exosynk.planr.engine.Notifier
import com.exosynk.planr.phone.PairedDevices
import com.exosynk.planr.phone.Radio
import com.exosynk.planr.phone.Radios
import com.exosynk.planr.phone.Screen
import com.exosynk.planr.phone.WifiJoin

/**
 * Something a routine can't do without, and that isn't there. [short] is for its card, [title] and [why] for the form.
 *
 * @param unnamed [short] for who isn't told what places, networks, devices and tags are called.
 */
data class RoutineNeed(val title: String, val why: String, val short: String, val fix: Fix, val unnamed: String = short) {
    val verb: String get() = if (fix == Fix.Places) "Set up" else "Fix"
}

/** How a [RoutineNeed] is put right. */
sealed interface Fix {
    /** Setting up CONECTR and ExoMaps. */
    data object Places : Fix
    /** A page of the phone, or another app. */
    data class Page(val intent: Intent) : Fix
    /** A question that Android asks. */
    enum class Ask : Fix { DEVICES, NOTIFICATIONS, ORBTR_TAGS, ORBTR_RUN }
    /** One of the routine's own conditions or steps, in its form. */
    data class Condition(val index: Int) : Fix
    data class Step(val index: Int) : Fix
}

/** The phone as it is now, seen from what routines need. Each thing is looked at once, and only if a routine uses it. */
class RoutineNeeds(private val c: Context) {

    private val silence by lazy { c.getSystemService(NotificationManager::class.java)?.isNotificationPolicyAccessGranted == true }
    private val devices by lazy { PairedDevices.allowed(c) }
    private val screen by lazy { Screen.allowed(c) }
    private val notifications by lazy { Notifier.canPost(c) }
    private val setUp by lazy { PlaceNews.missing(c) }
    private val heard by lazy { PlaceNews.isFresh(c) }
    private val places by lazy { PlaceNews.places(c).map { it.id }.toSet() }
    private val orbtr by lazy { Orbtr.installed(c) }
    private val tagsAllowed by lazy { Orbtr.allowed(c, Orbtr.READ_TAGS) }
    private val runAllowed by lazy { Orbtr.allowed(c, Orbtr.RUN_ON_DEVICE) }
    private val tags by lazy { Orbtr.tags(c).map { it.uid }.toSet() }
    /** Null while nobody can tell. */
    private val paired by lazy { if (devices && Radios.isOn(c, Radio.BLUETOOTH) == true) PairedDevices.all(c).map { it.address }.toSet() else null }

    /**
     * What keeps [r] from starting comes first, then what its steps miss.
     *
     * @param typed networks whose password is in the form and not saved yet.
     * @param saved the conditions that ExoMaps can have heard of: those in a form are not saved yet.
     */
    fun of(r: Routine, typed: Set<String> = emptySet(), saved: List<Trigger> = r.parsedTrigger.conditions): List<RoutineNeed> {
        val conditions = r.parsedTrigger.conditions
        val steps = r.parsedActions
        return buildList {
            conditions.withIndex().filter { it.value is Trigger.Place || it.value is Trigger.Wifi }.let { if (it.isNotEmpty()) addAll(places(it, saved)) }
            if (!silence && steps.any(Action::needsSilence)) {
                add(allow("Do Not Disturb", "PLANR can turn it on or off, and the sound off, once you allow it.", Fix.Page(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))))
            }
            if (!devices && (conditions.any { it is Trigger.Bluetooth } || steps.any { it is Action.Bluetooth || it is Action.ConnectDevice })) {
                add(allow("Nearby devices", "To see your paired devices, and to connect one.", Fix.Ask.DEVICES))
            }
            conditions.forEachIndexed { i, t -> if (t is Trigger.Bluetooth) unpaired(t.address, t.name, Fix.Condition(i))?.let(::add) }
            steps.forEachIndexed { i, a -> if (a is Action.ConnectDevice) unpaired(a.address, a.name, Fix.Step(i))?.let(::add) }
            val tapped = conditions.withIndex().filter { it.value is Trigger.TagTapped }
            val computer = steps.any { it is Action.OnDevice }
            if ((tapped.isNotEmpty() || computer) && !orbtr) {
                val get = Intent(Intent.ACTION_VIEW, Uri.parse(Orbtr.DOWNLOAD))
                add(RoutineNeed("ORBTR", "ExoSynk's NFC app tells PLANR about tags, and runs steps on your computer.", "Needs ORBTR first", Fix.Page(get)))
            } else {
                if (tapped.isNotEmpty() && !tagsAllowed) add(allow("ORBTR tags", "To see which tags tell PLANR, and when one is tapped.", Fix.Ask.ORBTR_TAGS))
                if (tapped.isNotEmpty() && tagsAllowed) tapped.forEach { (i, t) ->
                    val uid = (t as Trigger.TagTapped).uid
                    if (uid != null && uid !in tags) {
                        val name = RoutineText.tag(t) ?: uid
                        add(RoutineNeed(name, "It doesn't tell PLANR any more. Switch on Tell PLANR for it in ORBTR, or choose another tag.", "$name doesn't tell PLANR any more", Fix.Condition(i), "Its tag doesn't tell PLANR any more"))
                    }
                }
                if (computer && !runAllowed) add(allow("ORBTR on your computer", "To have ORBTR run these steps on the computer paired with this phone.", Fix.Ask.ORBTR_RUN))
            }
            if (!screen && steps.any { it is Action.Brightness || it is Action.AutoRotate }) {
                add(allow("Modify system settings", "For the brightness, and whether the screen turns.", Fix.Page(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, me))))
            }
            if (!notifications && steps.any(::comesAsNotification)) {
                val fix = if (Build.VERSION.SDK_INT >= 33 && !Notifier.isAllowed(c)) Fix.Ask.NOTIFICATIONS else Fix.Page(notificationSettings(c))
                add(allow("Notifications", "What it shows, and what needs one tap from you, comes as a notification.", fix))
            }
            steps.withIndex().filter { (_, a) -> a is Action.JoinWifi && a.name.isNotEmpty() }.let { joins ->
                if (joins.isNotEmpty() && WifiJoin.refused(c)) {
                    val why = "Android won't let PLANR join networks after a \"No thanks\". Allow it under Special app access, Wi-Fi control."
                    add(RoutineNeed("Wi-Fi control", why, "Not allowed any more: Wi-Fi control", Fix.Page(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, me))))
                }
                joins.map { (i, a) -> i to (a as Action.JoinWifi).name }.distinctBy { it.second }.filter { (_, name) -> name !in typed && !WifiJoin.knows(c, name) }.forEach { (i, name) ->
                    add(RoutineNeed("The password of $name", "Passwords stay on the phone they were typed on, so type it once here.", "Needs the password of $name", Fix.Step(i), "Needs the password of a network"))
                }
            }
        }
    }

    private fun places(asked: List<IndexedValue<Trigger>>, saved: List<Trigger>): List<RoutineNeed> {
        // Which apps are there is plain to see. The rest only CONECTR can tell, and nobody is worried with yesterday's news.
        if (!heard && setUp != PlaceNews.Missing.CONECTR && setUp != PlaceNews.Missing.EXOMAPS) return emptyList()
        fun setUp(short: String) = listOf(RoutineNeed("Places", "ExoMaps notices where you are, and CONECTR tells PLANR. You set them up once.", short, Fix.Places))
        when (setUp) {
            PlaceNews.Missing.CONECTR -> return setUp("Needs CONECTR first")
            PlaceNews.Missing.NEWER_CONECTR -> return setUp("Needs a newer CONECTR")
            PlaceNews.Missing.REFUSED -> return setUp("CONECTR doesn't know this PLANR")
            PlaceNews.Missing.EXOMAPS -> return setUp("Needs ExoMaps first")
            PlaceNews.Missing.YES -> return setUp("Needs your yes in ExoMaps")
            null -> Unit
        }
        val (gone, there) = asked.partition { (_, t) -> t is Trigger.Place && t.id.isNotEmpty() && t.id !in places }
        val lost = gone.map { (i, t) ->
            val name = (t as Trigger.Place).name
            RoutineNeed(name, "It isn't in ExoMaps any more. Choose another place.", "$name isn't in ExoMaps any more", Fix.Condition(i), "Its place isn't in ExoMaps any more")
        }
        val waits = there.any { (_, t) -> t in saved && !t.isOpen && !PlaceNews.isWatched(c, t) }
        val open = PlaceNews.openExoMaps(c)
        return lost + if (!waits) emptyList() else listOf(
            RoutineNeed("ExoMaps", "It isn't looking out for this yet. Open it once, and it goes on by itself.", "Open ExoMaps once", if (open == null) Fix.Places else Fix.Page(open)),
        )
    }

    /** What is still to be chosen says so in its own row. */
    private val Trigger.isOpen: Boolean get() = (this is Trigger.Place && id.isEmpty()) || (this is Trigger.Wifi && name.isEmpty())

    private fun unpaired(address: String, name: String, fix: Fix): RoutineNeed? = if (address.isEmpty() || paired?.contains(address) != false) null else
        RoutineNeed(name, "It isn't paired with this phone any more. Pair it again, or choose another device.", "$name isn't paired any more", fix, "Its device isn't paired any more")

    private fun allow(title: String, why: String, fix: Fix) = RoutineNeed(title, why, "Not allowed yet: $title", fix)

    private fun comesAsNotification(a: Action): Boolean = !Steps.isBySelf(c, a) || a is Action.Notify || a == Action.TodayBrief || a is Action.ConnectDevice

    private val me: Uri get() = Uri.fromParts("package", c.packageName, null)
}

/** Android lets an app silence the phone only once that is allowed in its settings. */
internal val Action.needsSilence: Boolean get() = this is Action.Dnd || this == Action.Ringer(RingerMode.SILENT)
