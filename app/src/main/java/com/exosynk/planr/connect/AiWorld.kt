package com.exosynk.planr.connect

import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.alarm.AlarmGroup
import com.exosynk.planr.alarm.said
import com.exosynk.planr.data.InstalledApp
import com.exosynk.planr.data.ThemeMode
import com.exosynk.planr.data.ThemeStyle
import com.exosynk.planr.notes.Note
import com.exosynk.planr.phone.PairedDevices
import com.exosynk.planr.phone.Radio
import com.exosynk.planr.phone.Radios
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderCategory
import com.exosynk.planr.routine.Action
import com.exosynk.planr.routine.Orbtr
import com.exosynk.planr.routine.Routine
import com.exosynk.planr.routine.RoutineLabels
import com.exosynk.planr.routine.Running
import com.exosynk.planr.routine.Trigger
import com.exosynk.planr.time.TimeText
import java.security.MessageDigest
import java.util.Locale

/**
 * PLANR and this phone as they are now, as far as an AI app can see them or suggest something about them.
 *
 * @param running which routines are running, and since when.
 * @param placesMissing what has to be set up before a routine can use a place.
 * @param devicesHidden why PLANR can't see the paired devices now, in words.
 * @param tagsHidden why it can't see which NFC tags tell it, in words.
 * @param computerMissing why a routine can't do anything on a computer yet, in words.
 * @param salt makes this phone's [sign]s different from every other's.
 * @param bySelf whether PLANR can switch it without a tap.
 */
class AiWorld(
    val reminders: List<Reminder> = emptyList(),
    val lists: List<ReminderCategory> = emptyList(),
    val alarms: List<Alarm> = emptyList(),
    val groups: List<AlarmGroup> = emptyList(),
    val routines: List<Routine> = emptyList(),
    val running: Map<Long, Long> = emptyMap(),
    val notes: List<Note> = emptyList(),
    val style: ThemeStyle = ThemeStyle.CLASSIC,
    val mode: ThemeMode = ThemeMode.SYSTEM,
    val places: List<PlaceNews.Place> = emptyList(),
    val placesMissing: PlaceNews.Missing? = null,
    val devices: List<PairedDevices.Paired> = emptyList(),
    val devicesHidden: String? = null,
    tags: () -> List<Orbtr.Tag> = { emptyList() },
    val tagsHidden: String? = null,
    val computerMissing: String? = null,
    private val salt: String = "",
    val bySelf: (Radio) -> Boolean = { false },
    val appName: (String) -> String = { it },
    apps: () -> List<InstalledApp> = { emptyList() },
) {
    /** The networks that PLANR has heard of: those in its routines. Android doesn't tell which ones the phone knows. */
    val networks: List<String> = routines.flatMap { it.networks }.distinct()

    /** Why a routine can't use a place yet, in words. */
    val whyNoPlaces: String? = when (placesMissing) {
        PlaceNews.Missing.CONECTR -> "Places need CONECTR, which isn't on this phone"
        PlaceNews.Missing.NEWER_CONECTR -> "Places need a newer CONECTR"
        PlaceNews.Missing.REFUSED -> "CONECTR doesn't know this PLANR, so it tells it no places"
        PlaceNews.Missing.EXOMAPS -> "Places need ExoMaps, which isn't on this phone"
        PlaceNews.Missing.YES -> "Places need your yes in ExoMaps first"
        null -> null
    }

    /** How its routines are said. How a step happens isn't part of that. */
    fun labels(t: TimeText) = RoutineLabels(
        t, app = appName, alarm = { id -> alarms.firstOrNull { it.id == id }?.said(t) }, group = { id -> groups.firstOrNull { it.id == id }?.name }, bySelf = { true },
    )

    /** Only read when names are shared or a suggestion names one: ORBTR has to be asked. */
    val tags: List<Orbtr.Tag> by lazy(tags)

    /** Only read when a suggestion opens one: there are many, and AI apps never see them. */
    val apps: List<InstalledApp> by lazy(apps)

    /** Stands for something whose name the person keeps to themselves. Only this PLANR knows what it is. */
    fun sign(id: String): String =
        "#" + MessageDigest.getInstance("SHA-256").digest((salt + id).toByteArray()).take(4).joinToString("") { "%02x".format(Locale.ROOT, it) }

    companion object {
        /** Blocking, off the main thread: it asks CONECTR for the places. */
        suspend fun read(app: PlanrApp): AiWorld {
            if (!PlaceNews.isFresh(app)) PlaceNews.refresh(app)
            return AiWorld(
                reminders = app.db.reminderDao().getAll(),
                lists = app.db.reminderCategoryDao().getAll(),
                alarms = app.db.alarmDao().getAll(),
                groups = app.db.alarmGroupDao().getAll(),
                routines = app.db.routineDao().getAll(),
                running = Running(app).since(),
                notes = app.db.noteDao().getAll(),
                style = app.settings.current.themeStyle,
                mode = app.settings.current.themeMode,
                places = PlaceNews.places(app),
                placesMissing = PlaceNews.missing(app),
                devices = PairedDevices.all(app),
                devicesHidden = when {
                    !PairedDevices.allowed(app) -> "PLANR isn't allowed to see your paired devices yet"
                    Radios.isOn(app, Radio.BLUETOOTH) != true -> "Bluetooth is off, so PLANR can't see your paired devices"
                    else -> null
                },
                tags = { Orbtr.tags(app) },
                tagsHidden = when {
                    !Orbtr.installed(app) -> "Tags need ORBTR, which isn't on this phone"
                    !Orbtr.allowed(app, Orbtr.READ_TAGS) -> "PLANR isn't allowed to see ORBTR's tags yet"
                    else -> null
                },
                computerMissing = when {
                    !Orbtr.installed(app) -> "Steps on a computer need ORBTR, which isn't on this phone"
                    !Orbtr.allowed(app, Orbtr.RUN_ON_DEVICE) -> "PLANR isn't allowed to use ORBTR for a computer yet"
                    else -> null
                },
                salt = PlanrAi.salt(app),
                bySelf = { Radios.canBySelf(app, it) },
                appName = app.apps::labelOf,
                apps = { app.apps.launchableApps() },
            )
        }
    }
}

/** Every network it asks for or joins. */
internal val Routine.networks: List<String>
    get() = parsedTrigger.conditions.filterIsInstance<Trigger.Wifi>().map { it.name } + parsedActions.filterIsInstance<Action.JoinWifi>().map { it.name }
