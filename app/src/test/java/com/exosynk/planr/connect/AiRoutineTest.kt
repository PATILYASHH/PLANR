package com.exosynk.planr.connect

import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.alarm.AlarmGroup
import com.exosynk.planr.data.InstalledApp
import com.exosynk.planr.phone.PairedDevices.Kind
import com.exosynk.planr.phone.PairedDevices.Paired
import com.exosynk.planr.phone.Radio
import com.exosynk.planr.routine.Action
import com.exosynk.planr.routine.DeviceCommand
import com.exosynk.planr.routine.Orbtr
import com.exosynk.planr.routine.RingerMode
import com.exosynk.planr.routine.Routine
import com.exosynk.planr.routine.Trigger
import com.exosynk.planr.time.EVERY_DAY
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Routines as AI apps read and write them. */
class AiRoutineTest {

    private val car = Paired("00:11:22:33:44:55", "Car Audio", Kind.CAR, connected = false, plays = true)
    private val watch = Paired("00:11:22:33:44:66", "Parth’s watch", Kind.WATCH, connected = true, plays = false)

    private fun world(
        routines: List<Routine> = emptyList(),
        places: List<PlaceNews.Place> = listOf(PlaceNews.Place("p1", "Home"), PlaceNews.Place("p2", "Gym  Nord")),
        missing: PlaceNews.Missing? = null,
        devices: List<Paired> = listOf(car, watch),
        hidden: String? = null,
        apps: List<InstalledApp> = listOf(InstalledApp("com.music", "Music")),
        tags: List<Orbtr.Tag> = emptyList(),
        noTags: String? = null,
        bySelf: (Radio) -> Boolean = { false },
    ) = AiWorld(
        alarms = listOf(Alarm(id = 5, label = "Wake up")), groups = listOf(AlarmGroup(1, "Work")), routines = routines,
        places = places, placesMissing = missing, devices = devices, devicesHidden = hidden, tags = { tags }, tagsHidden = noTags, salt = "pepper",
        bySelf = bySelf, appName = { p -> apps.firstOrNull { it.packageName == p }?.label ?: p }, apps = { apps },
    )

    /** The same whatever the order of the keys. */
    private fun plain(x: Any?): Any? = when (x) {
        is JSONObject -> x.keys().asSequence().associateWith { plain(x.get(it)) }
        is JSONArray -> (0 until x.length()).map { plain(x.get(it)) }
        is Number -> x.toLong()
        else -> x
    }

    private fun assertSame(expected: String, actual: JSONArray) = assertEquals(plain(JSONArray(expected)), plain(actual))

    private fun read(conditions: String, all: Boolean = true, w: AiWorld = world(), was: Routine? = null) = AiRoutine(w, was).readConditions(JSONArray(conditions), all)
    private fun steps(steps: String, w: AiWorld = world(), was: Routine? = null) = AiRoutine(w, was).readSteps(JSONArray(steps))
    private fun refused(what: () -> Unit): String = assertThrows(Refused::class.java) { what() }.message!!

    // ── Out and back ────────────────────────────────────────────────────

    private val conditions = listOf(
        Trigger.Time(7 * 60) to """{"type":"time","at":"07:00"}""",
        Trigger.Time(7 * 60 + 5, days = 0b0011111) to """{"type":"time","at":"07:05","days":[1,2,3,4,5]}""",
        Trigger.Time(22 * 60, 6 * 60 + 30, days = 0b1000001) to """{"type":"time","from":"22:00","to":"06:30","days":[1,7]}""",
        Trigger.Time(0, days = 0b1100000, allDay = true) to """{"type":"days","days":[6,7]}""",
        Trigger.AlarmDismissed() to """{"type":"alarm_stopped"}""",
        Trigger.AlarmDismissed(5) to """{"type":"alarm_stopped","alarmId":5}""",
        Trigger.Place("p1", "Home") to """{"type":"place","place":"Home","there":true,"metres":150}""",
        Trigger.Place("p2", "Gym  Nord", there = false, metres = 300) to """{"type":"place","place":"Gym  Nord","there":false,"metres":300}""",
        Trigger.Bluetooth(car.address, "Car Audio") to """{"type":"device","device":"Car Audio","connected":true}""",
        Trigger.Wifi("Office", connected = false) to """{"type":"wifi","network":"Office","connected":false}""",
        Trigger.Power(plugged = false) to """{"type":"charger","plugged":false}""",
        Trigger.Manual to """{"type":"by_hand"}""",
    )

    @Test fun everyConditionGoesOutAndComesBack() {
        conditions.forEach { (t, json) ->
            assertSame("[$json]", AiRoutine(world()).conditions(t, names = true))
            assertEquals(t, read("[$json]"))
        }
        val two = Trigger.Several(false, listOf(conditions[0].first, conditions[6].first))
        assertSame("[${conditions[0].second},${conditions[6].second}]", AiRoutine(world()).conditions(two, names = true))
        assertEquals(two, read("[${conditions[0].second},${conditions[6].second}]", all = false))
    }

    private val actions = listOf(
        Action.Wifi(false) to """{"type":"wifi","on":false}""",
        Action.JoinWifi("Office", leave = false) to """{"type":"join_wifi","network":"Office","leaveAtEnd":false}""",
        Action.Bluetooth(true) to """{"type":"bluetooth","on":true}""",
        Action.ConnectDevice(car.address, "Car Audio") to """{"type":"connect_device","device":"Car Audio"}""",
        Action.Dnd(true) to """{"type":"do_not_disturb","on":true}""",
        Action.Ringer(RingerMode.SOUND) to """{"type":"sound","mode":"on"}""",
        Action.Ringer(RingerMode.VIBRATE) to """{"type":"sound","mode":"vibrate"}""",
        Action.Ringer(RingerMode.SILENT) to """{"type":"sound","mode":"off"}""",
        Action.MediaVolume(30) to """{"type":"media_volume","percent":30}""",
        Action.Brightness(0) to """{"type":"brightness","percent":0}""",
        Action.AutoRotate(false) to """{"type":"auto_rotate","on":false}""",
        Action.AlarmGroupSwitch(1, false) to """{"type":"alarm_group","groupId":1,"group":"Work","on":false}""",
        Action.Notify("Pack your bag") to """{"type":"message","text":"Pack your bag"}""",
        Action.TodayBrief to """{"type":"todays_plan"}""",
        Action.OpenApp("com.music") to """{"type":"open_app","app":"Music"}""",
    )

    @Test fun everyStepGoesOutAndComesBack() {
        assertSame(actions.joinToString(",", "[", "]") { it.second }, AiRoutine(world()).steps(actions.map { it.first }, names = true))
        assertEquals(actions.map { it.first }, steps(actions.joinToString(",", "[", "]") { it.second }))
    }

    // ── What is left out, and what is said another way ──────────────────

    @Test fun whatIsLeftOutIsWhatMostWant() {
        assertEquals(Trigger.Place("p1", "Home", there = true, metres = 150), read("""[{"type":"place","place":"Home"}]"""))
        assertEquals(Trigger.Bluetooth(car.address, "Car Audio", connected = true), read("""[{"type":"device","device":"Car Audio"}]"""))
        assertEquals(Trigger.Wifi("Office", connected = true), read("""[{"type":"wifi","network":"Office"}]"""))
        assertEquals(Trigger.Power(plugged = true), read("""[{"type":"charger"}]"""))
        assertEquals(Trigger.Time(9 * 60, days = EVERY_DAY), read("""[{"type":"time","at":"9:00"}]"""))
        assertEquals(listOf(Action.JoinWifi("Office", leave = true)), steps("""[{"type":"join_wifi","network":"Office"}]"""))
        assertEquals(listOf(Action.AlarmGroupSwitch(1, true)), steps("""[{"type":"alarm_group","group":"work","on":true}]"""))
    }

    @Test fun aNameIsFoundHoweverItIsWritten() {
        assertEquals(Trigger.Place("p2", "Gym  Nord"), read("""[{"type":"place","place":" gym nord "}]"""))
        assertEquals("curly or straight", Trigger.Bluetooth(watch.address, "Parth’s watch"), read("""[{"type":"device","device":"parth's Watch"}]"""))
        val r = Routine.of("Work", Trigger.Wifi("Office 5G"), listOf(Action.Dnd(true)))
        assertEquals("a network that PLANR knows", Trigger.Wifi("Office 5G"), read("""[{"type":"wifi","network":"office 5g"}]""", w = world(listOf(r))))
        assertEquals("one that it doesn't", Trigger.Wifi("Office 5g"), read("""[{"type":"wifi","network":"Office 5g"}]"""))
    }

    /** What the phone lets PLANR do by itself, it does. */
    @Test fun aSwitchNeedsNoTapWhereAndroidAllowsIt() {
        val both = """[{"type":"bluetooth","on":true},{"type":"wifi","on":true}]"""
        assertEquals(listOf(Action.Bluetooth(true, bySelf = true), Action.Wifi(true)), steps(both, world(bySelf = { it == Radio.BLUETOOTH })))
        val was = Routine.of("Car", Trigger.Manual, listOf(Action.Bluetooth(false, bySelf = false), Action.Wifi(false, bySelf = false)))
        assertEquals("the person wants to be asked", listOf(Action.Bluetooth(true), Action.Wifi(true)), steps(both, world(bySelf = { true }), was))
    }

    // ── Names that stay here ────────────────────────────────────────────

    @Test fun aHiddenNameIsASignThatOnlyPlanrUnderstands() {
        val t = Trigger.Several(true, listOf(Trigger.Place("p1", "Home"), Trigger.Bluetooth(car.address, "Car Audio"), Trigger.Wifi("Office")))
        val steps = listOf(Action.JoinWifi("Office"), Action.ConnectDevice(car.address, "Car Audio"))
        val w = world(listOf(Routine.of("Work", t, steps)))
        val out = AiRoutine(w).conditions(t, names = false)
        val outSteps = AiRoutine(w).steps(steps, names = false)
        val text = out.toString() + outSteps.toString()
        listOf("Home", "Car", "Office", "p1", car.address).forEach { assertFalse(text, it in text) }
        assertTrue(text, Regex("""#[0-9a-f]{8}""").findAll(text).count() == 5)
        assertEquals("it can be sent back", t, AiRoutine(w).readConditions(out, true))
        assertEquals(steps, AiRoutine(w).readSteps(outSteps))
        assertFalse("another phone has other signs", AiRoutine(AiWorld(salt = "salt")).conditions(t, names = false).toString() == out.toString())
    }

    @Test fun aSignOfSomethingThatIsGone() {
        assertEquals("That place isn't there any more", refused { read("""[{"type":"place","place":"#00000000"}]""") })
        assertEquals("That device isn't there any more", refused { read("""[{"type":"device","device":"#00000000"}]""") })
        assertEquals("That network isn't there any more", refused { read("""[{"type":"wifi","network":"#00000000"}]""") })
    }

    // ── What isn't there ────────────────────────────────────────────────

    @Test fun saysWhatIsntOnThisPhone() {
        assertEquals("There is no place called Office in ExoMaps", refused { read("""[{"type":"place","place":"Office"}]""") })
        assertEquals("There is no paired device called JBL Flip", refused { read("""[{"type":"device","device":"JBL Flip"}]""") })
        assertEquals("There is no app called Spotify on this phone", refused { steps("""[{"type":"open_app","app":"Spotify"}]""") })
        assertEquals("There is no alarm group called Holidays", refused { steps("""[{"type":"alarm_group","group":"Holidays","on":true}]""") })
        assertEquals("That alarm group isn't in PLANR any more", refused { steps("""[{"type":"alarm_group","groupId":9,"on":true}]""") })
        assertEquals("That alarm isn't in PLANR any more", refused { read("""[{"type":"alarm_stopped","alarmId":9}]""") })
        assertEquals("Music can't go to Parth’s watch", refused { steps("""[{"type":"connect_device","device":"Parth's watch"}]""") })
    }

    @Test fun saysWhyItCantLook() {
        val place = """[{"type":"place","place":"Home"}]"""
        assertEquals("Places need ExoMaps, which isn't on this phone", refused { read(place, w = world(places = emptyList(), missing = PlaceNews.Missing.EXOMAPS)) })
        assertEquals("Places need your yes in ExoMaps first", refused { read(place, w = world(places = emptyList(), missing = PlaceNews.Missing.YES)) })
        assertEquals("Places need a newer CONECTR", refused { read(place, w = world(places = emptyList(), missing = PlaceNews.Missing.NEWER_CONECTR)) })
        val off = "Bluetooth is off, so PLANR can't see your paired devices"
        assertEquals(off, refused { read("""[{"type":"device","device":"Car Audio"}]""", w = world(devices = emptyList(), hidden = off)) })
    }

    @Test fun twoOfTheSameNameAreForThePersonToChoose() {
        val two = world(
            places = listOf(PlaceNews.Place("p1", "Office"), PlaceNews.Place("p2", "office")),
            devices = listOf(car, car.copy(address = "00:11:22:33:44:77")),
            apps = listOf(InstalledApp("a.calendar", "Calendar"), InstalledApp("b.calendar", "Calendar")),
        )
        assertEquals("There are 2 places called Office. Choose one yourself in PLANR.", refused { read("""[{"type":"place","place":"Office"}]""", w = two) })
        assertEquals("There are 2 devices called Car Audio. Choose one yourself in PLANR.", refused { read("""[{"type":"device","device":"Car Audio"}]""", w = two) })
        assertEquals("There are 2 apps called Calendar. Choose one yourself in PLANR.", refused { steps("""[{"type":"open_app","app":"Calendar"}]""", two) })
    }

    /** Changing one part of a routine must not trip over the others. */
    @Test fun whatTheRoutineUsesAlreadyIsFoundFirst() {
        val was = Routine.of(
            "Work", Trigger.Several(true, listOf(Trigger.Place("p2", "Office", metres = 500), Trigger.Bluetooth(car.address, "Car Audio"))),
            listOf(Action.OpenApp("b.calendar"), Action.ConnectDevice(car.address, "Car Audio")),
        )
        val now = world(
            routines = listOf(was), places = listOf(PlaceNews.Place("p1", "Office"), PlaceNews.Place("p2", "Office")),
            devices = emptyList(), hidden = "Bluetooth is off, so PLANR can't see your paired devices",
            apps = listOf(InstalledApp("a.calendar", "Calendar"), InstalledApp("b.calendar", "Calendar")),
        )
        val mine = AiRoutine(now, was)
        assertEquals(was.parsedTrigger, mine.readConditions(mine.conditions(was.parsedTrigger, names = true), true))
        assertEquals(was.parsedActions, mine.readSteps(mine.steps(was.parsedActions, names = true)))
        val twins = world(devices = listOf(car.copy(address = "00:11:22:33:44:77"), car))
        assertEquals("the one of two that it knows", was.parsedActions.last(), AiRoutine(twins, was).readSteps(JSONArray("""[{"type":"connect_device","device":"Car Audio"}]""")).single())
        assertEquals("one that another routine uses", Trigger.Bluetooth(car.address, "Car Audio"), read("""[{"type":"device","device":"Car Audio"}]""", w = now))
    }

    // ── Nonsense ────────────────────────────────────────────────────────

    @Test fun nonsenseIsRefusedInWords() {
        assertEquals("25:00 is not a time", refused { read("""[{"type":"time","at":"25:00"}]""") })
        assertEquals("noon is not a time", refused { read("""[{"type":"time","from":"noon","to":"13:00"}]""") })
        assertEquals("The time ends when it begins", refused { read("""[{"type":"time","from":"09:00","to":"09:00"}]""") })
        assertEquals("A time needs \"at\", or \"from\" and \"to\"", refused { read("""[{"type":"time","from":"09:00"}]""") })
        assertEquals("Days are numbers from 1, Monday, to 7, Sunday", refused { read("""[{"type":"time","at":"09:00","days":[0,1]}]""") })
        assertEquals("Days are numbers from 1, Monday, to 7, Sunday", refused { read("""[{"type":"days","days":["Mon"]}]""") })
        assertEquals("Choose at least one day", refused { read("""[{"type":"days"}]""") })
        assertEquals("Choose at least one day", refused { read("""[{"type":"time","at":"09:00","days":[]}]""") })
        assertEquals("The distance goes from 100 m to 1 km", refused { read("""[{"type":"place","place":"Home","metres":20}]""") })
        assertEquals("The percent goes from 0 to 100", refused { steps("""[{"type":"brightness","percent":300}]""") })
        assertEquals("\"percent\" is missing", refused { steps("""[{"type":"media_volume"}]""") })
        assertEquals("\"percent\" must be a number", refused { steps("""[{"type":"media_volume","percent":"loud"}]""") })
        assertEquals("\"on\" must be true or false", refused { steps("""[{"type":"wifi","on":"yes"}]""") })
        assertEquals("\"on\" is missing", refused { steps("""[{"type":"wifi"}]""") })
        assertEquals("\"place\" is missing", refused { read("""[{"type":"place","place":" "}]""") })
        assertEquals("\"mode\" can be on, vibrate or off", refused { steps("""[{"type":"sound","mode":"loud"}]""") })
        assertEquals("This name is too long for a Wi-Fi network", refused { read("""[{"type":"wifi","network":"${"x".repeat(33)}"}]""") })
        assertEquals("PLANR doesn't know the condition \"weather\"", refused { read("""[{"type":"weather"}]""") })
        assertEquals("PLANR doesn't know the step \"flashlight\"", refused { steps("""[{"type":"flashlight"}]""") })
        assertEquals("A condition is not what PLANR expects", refused { read("""["Home"]""") })
        assertEquals("What you run by hand has no other conditions", refused { read("""[{"type":"by_hand"},{"type":"charger"}]""") })
        assertEquals("20 conditions are the most", refused { read(List(21) { """{"type":"time","at":"10:${10 + it}"}""" }.joinToString(",", "[", "]")) })
        assertEquals("20 steps are the most", refused { steps(List(21) { """{"type":"todays_plan"}""" }.joinToString(",", "[", "]")) })
    }

    @Test fun theSameConditionTwiceCountsOnce() {
        assertEquals(Trigger.Power(), read("""[{"type":"charger"},{"type":"charger","plugged":true}]"""))
    }

    @Test fun aLongMessageIsCut() {
        fun said(text: String) = (steps("""[{"type":"message","text":"$text"}]""").single() as Action.Notify).text
        assertEquals("x".repeat(200), said("x".repeat(500)))
        assertEquals("a picture that takes two places isn't cut in half", "x".repeat(199), said("x".repeat(199) + "🎂🎂"))
    }

    // ── ORBTR: NFC tags and the computer ────────────────────────────────

    @Test fun anNfcTagGoesOutAndComesBack() {
        val desk = Trigger.TagTapped("04:A2", "Desk")
        val mine = Routine.of("Desk", desk, listOf(Action.TodayBrief))
        assertSame("""[{"type":"nfc_tag","tag":"any"}]""", AiRoutine(world()).conditions(Trigger.TagTapped(), names = true))
        assertSame("""[{"type":"nfc_tag","tag":"Desk"}]""", AiRoutine(world()).conditions(desk, names = true))
        assertEquals(Trigger.TagTapped(), read("""[{"type":"nfc_tag"}]"""))
        assertEquals(desk, read("""[{"type":"nfc_tag","tag":"desk"}]""", was = mine))
        val sign = AiRoutine(world()).tagSign("04:A2")
        assertSame("""[{"type":"nfc_tag","tag":"$sign"}]""", AiRoutine(world()).conditions(desk, names = false))
        assertEquals(desk, read("""[{"type":"nfc_tag","tag":"$sign"}]""", was = mine))
    }

    @Test fun aTagIsFoundAmongThoseThatTellPlanr() {
        val kitchen = Orbtr.Tag("04:B7", "Kitchen", null)
        val nameless = Orbtr.Tag("04:C1", null, null)
        val w = world(tags = listOf(kitchen, nameless))
        assertEquals(Trigger.TagTapped("04:B7", "Kitchen"), read("""[{"type":"nfc_tag","tag":" kitchen"}]""", w = w))
        assertEquals(Trigger.TagTapped("04:B7", "Kitchen"), read("""[{"type":"nfc_tag","tag":"${AiRoutine(w).tagSign("04:B7")}"}]""", w = w))
        assertEquals("one without a name is called by its number", Trigger.TagTapped("04:C1"), read("""[{"type":"nfc_tag","tag":"04:c1"}]""", w = w))
        assertEquals(Trigger.TagTapped(), read("""[{"type":"nfc_tag","tag":"Any"}]""", w = w))
        assertEquals("There is no tag called Desk in ORBTR that tells PLANR", refused { read("""[{"type":"nfc_tag","tag":"Desk"}]""", w = w) })
        assertEquals("That tag isn't there any more", refused { read("""[{"type":"nfc_tag","tag":"#00000000"}]""", w = w) })
        val two = world(tags = listOf(kitchen, kitchen.copy(uid = "04:D2")))
        assertEquals("There are 2 tags called Kitchen. Choose one yourself in PLANR.", refused { read("""[{"type":"nfc_tag","tag":"Kitchen"}]""", w = two) })
    }

    /** ORBTR can't be asked: PLANR still knows the ones that its routines use, and says why it knows no others. */
    @Test fun aTagWhileOrbtrCantBeAsked() {
        val desk = Trigger.TagTapped("04:A2", "Desk")
        val w = world(routines = listOf(Routine.of("Work", desk, listOf(Action.TodayBrief))), noTags = "NFC tags need ORBTR, which isn't on this phone")
        assertEquals(desk, read("""[{"type":"nfc_tag","tag":"Desk"}]""", w = w))
        assertEquals("NFC tags need ORBTR, which isn't on this phone", refused { read("""[{"type":"nfc_tag","tag":"Kitchen"}]""", w = w) })
    }

    @Test fun aStepOnTheComputerGoesOutAndComesBack() {
        val lock = Action.OnDevice(DeviceCommand.LOCK)
        val link = Action.OnDevice(DeviceCommand.OPEN_LINK, "https://exosynk.com")
        assertSame(
            """[{"type":"on_computer","command":"lockPc"},{"type":"on_computer","command":"openUrl","value":"https://exosynk.com"}]""",
            AiRoutine(world()).steps(listOf(lock, link), names = true),
        )
        assertEquals(listOf(lock, link), steps("""[{"type":"on_computer","command":"lockPc"},{"type":"on_computer","command":"openUrl","value":"https://exosynk.com"}]"""))
        // Which page it is may say more than the AI app should know.
        val sign = AiRoutine(world()).valueSign("https://exosynk.com")
        assertSame("""[{"type":"on_computer","command":"openUrl","value":"$sign"}]""", AiRoutine(world()).steps(listOf(link), names = false))
        val said = """[{"type":"on_computer","command":"openUrl","value":"$sign"}]"""
        val mine = Routine.of("Work", Trigger.Manual, listOf(link))
        assertEquals(listOf(link), steps(said, was = mine))
        assertEquals("from another routine too", listOf(link), steps(said, world(routines = listOf(mine))))
        assertEquals("That link isn't there any more", refused { steps(said) })
        assertEquals("a sign of a link is no app", "That app name isn't there any more", refused { steps(said.replace("openUrl", "launchApp"), was = mine) })
        assertEquals("Open a link needs \"value\"", refused { steps("""[{"type":"on_computer","command":"openUrl"}]""") })
        assertEquals("The link has to begin with https://", refused { steps("""[{"type":"on_computer","command":"openUrl","value":"file:///etc"}]""") })
        assertEquals("ORBTR doesn't know the command \"formatDisk\"", refused { steps("""[{"type":"on_computer","command":"formatDisk"}]""") })
        assertEquals("\"command\" is missing", refused { steps("""[{"type":"on_computer"}]""") })
    }

    /** Half a link leads somewhere else. */
    @Test fun aLinkIsWholeOrNotThere() {
        fun open(link: String) = steps("""[{"type":"on_computer","command":"openUrl","value":"$link"}]""")
        val longest = "https://a.example/" + "x".repeat(482)
        assertEquals(500, longest.length)
        assertEquals(listOf(Action.OnDevice(DeviceCommand.OPEN_LINK, longest)), open(longest))
        assertEquals("\"value\" is too long", refused { open(longest + "y") })
    }
}
