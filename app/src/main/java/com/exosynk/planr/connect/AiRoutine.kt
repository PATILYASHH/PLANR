package com.exosynk.planr.connect

import com.exosynk.planr.alarm.AlarmGroup
import com.exosynk.planr.data.InstalledApp
import com.exosynk.planr.phone.Radio
import com.exosynk.planr.phone.WifiJoin
import com.exosynk.planr.routine.Action
import com.exosynk.planr.routine.DeviceCommand
import com.exosynk.planr.routine.RingerMode
import com.exosynk.planr.routine.Routine
import com.exosynk.planr.routine.RoutineCodec
import com.exosynk.planr.routine.RoutineText
import com.exosynk.planr.routine.Trigger
import com.exosynk.planr.routine.triggerOf
import com.exosynk.planr.time.EVERY_DAY
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalTime

/**
 * A routine's conditions and steps as AI apps read and write them. Both ways it is the same shape, so an AI app
 * can take a routine, change one part of it and send it back.
 *
 * @param was the routine that is changed. What it uses already is found first, so that its other parts stay what they are.
 */
class AiRoutine(private val w: AiWorld, private val was: Routine? = null) {

    // ── Out ─────────────────────────────────────────────────────────────

    /** @param names whether places, devices and networks are called by their names, or only by a sign. */
    fun conditions(t: Trigger, names: Boolean): JSONArray =
        JSONArray().apply { (if (t == Trigger.Manual) listOf(t) else t.conditions).forEach { put(json(it, names)) } }

    fun steps(list: List<Action>, names: Boolean): JSONArray = JSONArray().apply { list.forEach { put(json(it, names)) } }

    private fun json(t: Trigger, names: Boolean): JSONObject = when (t) {
        is Trigger.Time -> when {
            t.allDay -> of("days").put("days", AiFields.days(t.days))
            t.lasts -> of("time").put("from", clock(t.start)).put("to", clock(t.end))
            else -> of("time").put("at", clock(t.start))
        }.apply { if (t.days != EVERY_DAY) put("days", AiFields.days(t.days)) }
        is Trigger.AlarmDismissed -> of("alarm_stopped").apply { t.alarmId?.let { put("alarmId", it) } }
        is Trigger.Place -> of("place").put("place", if (names) t.name else placeSign(t.id)).put("there", t.there).put("metres", t.metres)
        is Trigger.Bluetooth -> of("device").put("device", if (names) t.name else deviceSign(t.address)).put("connected", t.connected)
        is Trigger.Wifi -> of("wifi").put("network", if (names) t.name else networkSign(t.name)).put("connected", t.connected)
        is Trigger.Power -> of("charger").put("plugged", t.plugged)
        is Trigger.TagTapped -> of("nfc_tag").put("tag", t.uid?.let { if (names) RoutineText.tag(t) else tagSign(it) } ?: ANY_TAG)
        Trigger.Manual, is Trigger.Several -> of("by_hand")
    }

    private fun json(a: Action, names: Boolean): JSONObject = when (a) {
        is Action.Wifi -> of("wifi").put("on", a.on)
        is Action.JoinWifi -> of("join_wifi").put("network", if (names) a.name else networkSign(a.name)).put("leaveAtEnd", a.leave)
        is Action.Bluetooth -> of("bluetooth").put("on", a.on)
        is Action.ConnectDevice -> of("connect_device").put("device", if (names) a.name else deviceSign(a.address))
        is Action.Dnd -> of("do_not_disturb").put("on", a.on)
        is Action.Ringer -> of("sound").put("mode", SOUNDS.entries.first { it.value == a.mode }.key)
        is Action.MediaVolume -> of("media_volume").put("percent", a.percent)
        is Action.Brightness -> of("brightness").put("percent", a.percent)
        is Action.AutoRotate -> of("auto_rotate").put("on", a.on)
        is Action.AlarmGroupSwitch -> of("alarm_group").put("groupId", a.groupId).put("on", a.on).apply { w.groups.firstOrNull { it.id == a.groupId }?.let { put("group", it.name) } }
        is Action.Notify -> of("message").put("text", a.text)
        Action.TodayBrief -> of("todays_plan")
        is Action.OpenApp -> of("open_app").put("app", w.appName(a.packageName))
        // A link or an app on the computer may say more than the AI app should know.
        is Action.OnDevice -> of(ON_COMPUTER).put("command", a.command.id).apply { if (a.command.asks != null) put("value", if (names) a.value else valueSign(a.value)) }
    }

    private fun of(type: String) = JSONObject().put("type", type)
    private fun clock(minuteOfDay: Int) = LocalTime.MIN.plusMinutes(minuteOfDay.toLong()).toString()

    fun placeSign(id: String) = w.sign("place $id")
    fun deviceSign(address: String) = w.sign("device $address")
    fun networkSign(name: String) = w.sign("network $name")
    fun tagSign(uid: String) = w.sign("tag $uid")
    fun valueSign(value: String) = w.sign("value $value")

    // ── In ──────────────────────────────────────────────────────────────

    fun readConditions(a: JSONArray, all: Boolean): Trigger {
        val conditions = AiFields.each(a, "condition", MOST).map(::condition).distinct()
        if (Trigger.Manual in conditions && conditions.size > 1) throw Refused("What you run by hand has no other conditions")
        return triggerOf(conditions, all)
    }

    fun readSteps(a: JSONArray): List<Action> = AiFields.each(a, "step", MOST).map(::step)

    private fun condition(f: AiFields): Trigger = with(f) {
        when (val type = text("type", 40).orMissing("type")) {
            "time" -> {
                val (at, from, to) = listOf("at", "from", "to").map { time(it)?.minuteOfDay }
                if ((at == null) == (from == null) || (from == null) != (to == null)) throw Refused("A time needs \"at\", or \"from\" and \"to\"")
                if (from != null && from == to) throw Refused("The time ends when it begins")
                Trigger.Time(at ?: from!!, to ?: Trigger.NO_END, days("days")?.atLeastOne() ?: EVERY_DAY)
            }
            "days" -> Trigger.Time(0, days = (days("days") ?: 0).atLeastOne(), allDay = true)
            "alarm_stopped" -> Trigger.AlarmDismissed(number("alarmId")?.also { id -> if (w.alarms.none { it.id == id }) throw Refused("That alarm isn't in PLANR any more") })
            "place" -> place(text("place", LONGEST).orMissing("place")).let { p ->
                val metres = number("metres") ?: 150
                if (metres !in RoutineCodec.CLOSEST..RoutineCodec.FARTHEST) throw Refused("The distance goes from 100 m to 1 km")
                Trigger.Place(p.id, p.name, yes("there") ?: true, metres.toInt())
            }
            "device" -> device(text("device", LONGEST).orMissing("device")).let { Trigger.Bluetooth(it.address, it.name, yes("connected") ?: true) }
            "wifi" -> Trigger.Wifi(network(text("network", LONGEST).orMissing("network")), yes("connected") ?: true)
            "charger" -> Trigger.Power(yes("plugged") ?: true)
            "nfc_tag" -> tag(text("tag", LONGEST) ?: ANY_TAG)
            "by_hand" -> Trigger.Manual
            else -> throw Refused("PLANR doesn't know the condition \"$type\"")
        }
    }

    private fun step(f: AiFields): Action = with(f) {
        fun on() = yes("on").orMissing("on")
        when (val type = text("type", 40).orMissing("type")) {
            "wifi" -> Action.Wifi(on(), used<Action.Wifi>().firstOrNull()?.bySelf ?: w.bySelf(Radio.WIFI))
            "join_wifi" -> Action.JoinWifi(network(text("network", LONGEST).orMissing("network")), yes("leaveAtEnd") ?: true)
            "bluetooth" -> Action.Bluetooth(on(), used<Action.Bluetooth>().firstOrNull()?.bySelf ?: w.bySelf(Radio.BLUETOOTH))
            "connect_device" -> device(text("device", LONGEST).orMissing("device")).let { d ->
                if (w.devices.any { it.address == d.address && !it.plays }) throw Refused("Music can't go to ${d.name}")
                Action.ConnectDevice(d.address, d.name)
            }
            "do_not_disturb" -> Action.Dnd(on())
            "sound" -> Action.Ringer(choice("mode", SOUNDS).orMissing("mode"))
            "media_volume" -> Action.MediaVolume(percent("percent").orMissing("percent"))
            "brightness" -> Action.Brightness(percent("percent").orMissing("percent"))
            "auto_rotate" -> Action.AutoRotate(on())
            "alarm_group" -> Action.AlarmGroupSwitch(w.group(this).orMissing("group").id, on())
            "message" -> Action.Notify(text("text", 200).orMissing("text"))
            "todays_plan" -> Action.TodayBrief
            "open_app" -> Action.OpenApp(app(text("app", LONGEST).orMissing("app")))
            ON_COMPUTER -> {
                val said = text("command", 40).orMissing("command")
                val c = DeviceCommand.of(said) ?: throw Refused("ORBTR doesn't know the command \"$said\"")
                if (c.asks == null) Action.OnDevice(c) else Action.OnDevice(c, value(c, whole("value", MOST_VALUE) ?: throw Refused("${c.title} needs \"value\"")))
            }
            else -> throw Refused("PLANR doesn't know the step \"$type\"")
        }
    }

    private val LocalTime.minuteOfDay get() = hour * 60 + minute
    private fun Int.atLeastOne(): Int = if (this == 0) throw Refused("Choose at least one day") else this

    // ── By name ─────────────────────────────────────────────────────────

    private inline fun <reified A : Action> used(r: Routine? = was): List<A> = r?.parsedActions.orEmpty().filterIsInstance<A>()
    private inline fun <reified T : Trigger> asked(r: Routine? = was): List<T> = r?.parsedTrigger?.conditions.orEmpty().filterIsInstance<T>()

    /** The one that is called [said]. Which of two is meant, only the person can tell. */
    private fun <T> find(said: String, all: List<T>, kind: String, id: (T) -> String, sign: (T) -> String, name: (T) -> String): T? {
        val named = all.filter { name(it).isCalled(said) }.distinctBy(id)
        if (named.size > 1) throw Refused("There are ${named.size} $kind called ${name(named[0])}. Choose one yourself in PLANR.")
        return named.singleOrNull() ?: all.firstOrNull { sign(it) == said }
    }

    private fun place(said: String): PlaceNews.Place {
        fun among(all: List<PlaceNews.Place>) = find(said, all, "places", { it.id }, { placeSign(it.id) }) { it.name }
        among(asked<Trigger.Place>().map { PlaceNews.Place(it.id, it.name) })?.let { return it }
        among(w.places)?.let { return it }
        throw Refused(w.whyNoPlaces ?: if (said.isSign) "That place isn't there any more" else "There is no place called $said in ExoMaps")
    }

    private data class Device(val address: String, val name: String)

    private fun device(said: String): Device {
        fun of(r: Routine?) = asked<Trigger.Bluetooth>(r).map { Device(it.address, it.name) } + used<Action.ConnectDevice>(r).map { Device(it.address, it.name) }
        fun among(all: List<Device>) = find(said, all, "devices", { it.address }, { deviceSign(it.address) }) { it.name }
        among(of(was))?.let { return it }
        among(w.devices.map { Device(it.address, it.name) })?.let { return it }
        // While Bluetooth is off, PLANR still knows the ones that its routines use.
        among(w.routines.flatMap(::of))?.let { return it }
        throw Refused(w.devicesHidden ?: if (said.isSign) "That device isn't there any more" else "There is no paired device called $said")
    }

    /** Android doesn't tell which networks the phone knows, so any name may be right. */
    private fun network(said: String): String {
        val known = was?.networks.orEmpty() + w.networks
        (known.firstOrNull { it == said } ?: known.firstOrNull { it.isCalled(said) } ?: known.firstOrNull { networkSign(it) == said })?.let { return it }
        if (said.isSign) throw Refused("That network isn't there any more")
        WifiJoin.wrong(said, password = "")?.let { throw Refused(it.removeSuffix(".")) }
        return said
    }

    private fun tag(said: String): Trigger.TagTapped {
        if (said.isCalled(ANY_TAG)) return Trigger.TagTapped()
        fun of(r: Routine?) = asked<Trigger.TagTapped>(r).filter { it.uid != null }
        fun among(all: List<Trigger.TagTapped>) = find(said, all, "tags", { it.uid.orEmpty() }, { tagSign(it.uid.orEmpty()) }) { RoutineText.tag(it).orEmpty() }
        among(of(was))?.let { return it }
        among(w.tags.map { Trigger.TagTapped(it.uid, it.name.orEmpty()) })?.let { return it }
        // While ORBTR can't be asked, PLANR still knows the ones that its routines use.
        among(w.routines.flatMap(::of))?.let { return it }
        throw Refused(w.tagsHidden ?: if (said.isSign) "That tag isn't there any more" else "There is no tag called $said in ORBTR that tells PLANR")
    }

    /** What [c] opens on the computer: as it was said, or what one of the routines has there already. */
    private fun value(c: DeviceCommand, said: String): String {
        if (said.isSign) {
            val known = (listOfNotNull(was) + w.routines).flatMap { used<Action.OnDevice>(it) }.filter { it.command == c }
            return known.firstOrNull { valueSign(it.value) == said }?.value ?: throw Refused("That ${c.asks.orEmpty().lowercase()} isn't there any more")
        }
        if (c == DeviceCommand.OPEN_LINK && !DeviceCommand.isLink(said)) throw Refused("The link has to begin with https://")
        return said
    }

    private fun app(said: String): String {
        fun among(all: List<InstalledApp>) = find(said, all, "apps", { it.packageName }, { it.packageName }) { it.label }
        val found = among(used<Action.OpenApp>().map { InstalledApp(it.packageName, w.appName(it.packageName)) }) ?: among(w.apps)
        return found?.packageName ?: throw Refused("There is no app called $said on this phone")
    }

    private val String.isSign: Boolean get() = matches(Regex("#[0-9a-f]{8}"))

    companion object {
        /** More of them than anybody can follow. */
        private const val MOST = 20
        private const val LONGEST = 100
        private const val MOST_VALUE = 500
        private const val ANY_TAG = "any"
        private const val ON_COMPUTER = "on_computer"
        private val SOUNDS = mapOf("on" to RingerMode.SOUND, "vibrate" to RingerMode.VIBRATE, "off" to RingerMode.SILENT)

        /** Whether one of the steps that an AI app wrote reaches beyond this phone. It is read just as [readSteps] does. */
        fun usesAComputer(payload: JSONObject): Boolean {
            val steps = payload.optJSONArray("steps") ?: return false
            return (0 until steps.length()).mapNotNull(steps::optJSONObject).any { runCatching { AiFields(it).text("type", 40) }.getOrNull() == ON_COMPUTER }
        }
    }
}

/** The alarm group that is meant with its id or its name. Null if none is. */
internal fun AiWorld.group(f: AiFields): AlarmGroup? {
    f.number("groupId")?.let { id -> return groups.firstOrNull { it.id == id } ?: throw Refused("That alarm group isn't in PLANR any more") }
    val name = f.text("group", 30) ?: return null
    return groups.firstOrNull { it.name.isCalled(name) } ?: throw Refused("There is no alarm group called $name")
}
