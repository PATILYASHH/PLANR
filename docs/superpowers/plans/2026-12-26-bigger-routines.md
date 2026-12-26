# Bigger Routines Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A routine has several conditions, switches more of the phone, says when it runs, can be stopped, and puts everything back.

**Architecture:** What a routine means (what holds, when it runs, when it ends, what is missing, how it reads) is pure code over a small picture of the phone, `PhoneNow`. The engine reads that picture, compares it with what is running, and changes the phone through one small object per thing (Wi-Fi, Bluetooth, screen). Everything that wakes PLANR (alarm clock, Bluetooth, charger, later CONECTR) only says "look again".

**Tech Stack:** Kotlin 2.2.10, Jetpack Compose Material 3, Room 2.7.0 (no schema change), AlarmManager, JobScheduler. Tests: JUnit 4, Robolectric.

**Spec:** `docs/superpowers/specs/2026-12-26-routines-places-ai-design.md`, sections "Routines: when", "Routines: then", "Routines: the screens", "Data and backups", "New permissions". Places, AI apps and PLANR Switches have plans of their own; this one leaves the doors they need.

## Global Constraints

- Android 11 (API 30) and later; no new runtime libraries; no internet permission and no location permission, ever (`ManifestTest`).
- No database change: conditions and steps stay in the `trigger` and `actions` columns. A routine with one old condition and old steps is written byte for byte as in 0.9.0.
- These class names stay: `MainActivity`, `ShareActivity`, `AlarmRingActivity`, `AlarmService`, `AlarmReceiver`, `ReminderReceiver`, `RoutineReceiver`, `BootReceiver`, `QuickAddTileService`, `PlanrWidget`, `TodayWidget`, `QuickAddWidget`.
- New JSON names never reuse Habit's: not `charging`, `batteryLow`, `headphones`, `appOpened`, `offGrid*`, `focus*`, `gateway`.
- Targets at least 48 dp; text 4.5:1; every control named; titles are headings; nothing only by colour or swipe; times follow the phone's 12 or 24-hour setting.
- Words on screen come from the approved preview, exactly.
- `VERSION` doesn't change. Every commit passes `./gradlew testDebugUnitTest`.

## Review Focus

1. **Saved while the opposite is true:** "Leaving home" saved while out, "Car disconnects" saved without the car: nothing starts until you were there or connected once. (Test in task 2.)
2. **Two running routines and one phone:** the first ends while the second still wants its volume, Wi-Fi or speaker: the phone stays as the second wants it, and ends up as it was before both. (Test in task 4.)
3. **The phone restarts while a routine runs:** Bluetooth connections are forgotten, the routine ends and puts things back; it isn't "running" forever. (Test in task 3.)
4. **PLANR is stopped half way through ending a routine:** it is tried again, not lost. (Test in task 4.)
5. **A step's permission is taken away later** (Nearby devices, Modify system settings, notifications): the other steps still run, and the card says what is missing. (Tests in tasks 5 and 7.)

## Files

| Area | Files (under `app/src/main/java/com/exosynk/planr/`) | Responsibility |
|---|---|---|
| Model | `routine/Routine.kt` | Conditions and steps, and their JSON |
| Meaning | `routine/RoutineLogic.kt`, `RoutineTime.kt` | What holds, runs, ends, is missing or can't be; the next moment that matters |
| Phone | `routine/PhoneNow.kt` | What is true now: time, Bluetooth, charger, place, network |
| Memory | `routine/Running.kt` | What runs since when, what it changed; what waits; what was stopped |
| Doing | `routine/RoutineEngine.kt`, `Steps.kt` | Starting, ending, putting back; one step at a time |
| Parts of the phone | `phone/Radios.kt`, `phone/PairedDevices.kt`, `phone/WifiJoin.kt`, `phone/Screen.kt` | Wi-Fi and Bluetooth on or off; paired devices; network suggestions and passwords; brightness and turning |
| Waking | `routine/Waking.kt` | Bluetooth events, the charger, one tap |
| Needs | `routine/RoutineNeeds.kt` | What a routine misses, and where to fix it |
| Words | `routine/RoutineText.kt` | Conditions and steps in words, for cards and for the form |
| Screens | `routine/RoutinesScreen.kt`, `RoutineEditor.kt`, `ConditionPages.kt`, `StepPages.kt`, `PlacesPage.kt` | The list; the form; choosing a condition; choosing a step; setting up places |

---

### Task 1: Conditions and steps, and their JSON

**Files:** Modify `routine/Routine.kt`, `routine/RoutineTime.kt`, `data/Backup.kt`. Test `RoutineTest.kt`, `BackupTest.kt`.

**Interfaces:** Produces:

```kotlin
sealed interface Trigger {
    data object Manual
    data class Time(start: Int, end: Int = NO_END, days: Int = EVERY_DAY, allDay: Boolean = false)   // "time"
    data class AlarmDismissed(alarmId: Long? = null)                                                 // "alarmDismissed"
    data class Place(id: String, name: String, there: Boolean = true, metres: Int = 150)             // "place"
    data class Bluetooth(address: String, name: String, connected: Boolean = true)                   // "bluetooth"
    data class Wifi(name: String, connected: Boolean = true)                                         // "wifi"
    data class Power(plugged: Boolean = true)                                                        // "power"
    data class Several(all: Boolean, parts: List<Trigger>)                                           // "several"
    val isState: Boolean                       // lasts, instead of being a moment; for one condition
    val conditions: List<Trigger>              // itself, or the parts
    val needsAll: Boolean                      // true unless Several(all = false)
}
fun triggerOf(conditions: List<Trigger>, all: Boolean): Trigger   // one condition stays itself; Manual stands alone
sealed interface Action { /* today's, and: */
    data class Wifi(on: Boolean, bySelf: Boolean = false)            // "wifi"
    data class JoinWifi(name: String, leave: Boolean = true)         // "joinWifi"
    data class Bluetooth(on: Boolean, bySelf: Boolean = false)       // "bluetooth"
    data class ConnectDevice(address: String, name: String)          // "connectDevice"
    data class Brightness(percent: Int)                              // "brightness"
    data class AutoRotate(on: Boolean)                               // "autoRotate"
}
val Routine.isFrom09: Boolean                   // nothing in it that 0.9.0 doesn't know
```

- [ ] **Step 1: Write the failing tests.** Every condition and step above comes back from its JSON, alone and inside `Several`. An unknown part makes the whole trigger unreadable (`null`), since leaving it out would start the routine more often. `Several` inside `Several` and `Manual` inside `Several` are unreadable too. `metres` is held to 100..1000, `percent` to 0..100. JSON of old conditions and steps is unchanged: compare with the literal strings `{"type":"time","start":1380,"end":420,"days":127}`, `{"type":"manual"}`, `{"type":"alarmDismissed","alarmId":5}`. `triggerOf(listOf(x), all = false) == x`; `triggerOf(listOf(a, Manual), true) == Manual`. An all-day condition from Monday to Friday is on at Monday 00:00 and Friday 23:59 and off on Saturday; its next moment on Wednesday noon is Thursday 00:00.
- [ ] **Step 2: Backups:** one with only old routines says `"version": 3`; one with a `Power` condition or a `Brightness` step says 4 and comes back whole; version 5 is refused with today's words; `Backup.VERSION == 4`.
- [ ] **Step 3:** Run `./gradlew testDebugUnitTest --tests '*RoutineTest*' --tests '*BackupTest*'`. Expected: FAIL to compile.
- [ ] **Step 4:** Implement. `Time.isWindow` is also true for `allDay`, whose window is `MinuteWindow(0, 0, days)`. The Wi-Fi password is not part of `JoinWifi`.
- [ ] **Step 5:** Run them, then the suite. Expected: PASS.
- [ ] **Step 6:** Commit "Routines can hold several conditions and new steps".

---

### Task 2: What conditions mean together

**Files:** Create `routine/RoutineLogic.kt`, `routine/PhoneNow.kt`. Modify `routine/RoutineTime.kt`. Test `routine/RoutineLogicTest.kt`.

**Interfaces:** Consumes task 1. Produces:

```kotlin
/** The phone as it is now. Null: PLANR doesn't know. */
data class PhoneNow(
    val time: LocalDateTime, val plugged: Boolean? = null,
    val device: (address: String) -> Boolean? = { null },
    val place: (id: String) -> Boolean? = { null },
    val network: (name: String) -> Boolean? = { null },
)
sealed interface Moment { data class Clock(val at: LocalDateTime) : Moment; data class AlarmStopped(val alarmId: Long) : Moment }
object RoutineLogic {
    fun holds(condition: Trigger, now: PhoneNow): Boolean          // unknown is never true; a moment never holds
    fun shouldRun(t: Trigger, now: PhoneNow, waiting: Set<Int> = emptySet()): Boolean
    fun startsAt(t: Trigger, moment: Moment, now: PhoneNow, waiting: Set<Int> = emptySet()): Boolean
    fun canEnd(t: Trigger): Boolean
    fun waitsAtFirst(t: Trigger, now: PhoneNow): Set<Int>          // away, disconnected, unplugged, and already so
    fun stillWaits(t: Trigger, now: PhoneNow, waiting: Set<Int>): Set<Int>
    fun missing(r: Routine): String?                               // why it can't be saved, in words
}
fun RoutineTime.nextBoundary(t: Trigger, now: LocalDateTime): LocalDateTime?   // over all its times
```

- [ ] **Step 1: Write the failing tests**, one per sentence of the design's "How several work together" and "When it starts":
  - all of place and window: true only with both; ends when either is false.
  - all of a moment and a place: `startsAt(Clock(22:00))` only when there; `canEnd` false; `shouldRun` false.
  - any of a moment and a device: the moment starts it whether or not the device is connected; `shouldRun` follows the device.
  - an alarm moment with a chosen alarm fires only for that alarm.
  - a clock moment fires for the time it was set for, however late it comes: `Clock(at = 22:00)` with `now.time = 22:07`, and not on a day that isn't chosen.
  - unknown place: neither `there = true` nor `there = false` holds.
  - `waitsAtFirst` for "away" while away is `{0}`; `shouldRun` stays false; after `stillWaits` with "there" it is empty and away then starts it. For "there" while there it is empty.
  - nothing chosen yet: `Several(true, emptyList())` never runs.
- [ ] **Step 2: Words for what is missing**, checked in this order: no name "Give it a name."; no condition "Add a condition: when should it start?"; a place, device or network not chosen "Choose the place.", "Choose the device.", "Choose the network."; two moments with all: "Two moments can't happen together. Choose Any of these, or give the time an end."; no step "Add at least one step: what should happen?"; a device or network of a step not chosen: the same words; otherwise null.
- [ ] **Step 3:** Run `--tests '*RoutineLogicTest*'`. Expected: FAIL to compile.
- [ ] **Step 4:** Implement. **Step 5:** Run the suite. Expected: PASS. **Step 6:** Commit "Say what several conditions mean together".

---

### Task 3: The engine starts, ends, waits and can be stopped

**Files:** Create `routine/Running.kt`. Modify `routine/RoutineEngine.kt`, `routine/PhoneNow.kt`. Test `routine/RoutineEngineTest.kt`, `routine/RunningTest.kt`.

**Interfaces:** Produces:

```kotlin
/** What the engine remembers, in the preferences `routine_state`. */
class Running(prefs: SharedPreferences) {
    fun ids(): Set<Long>; fun since(id: Long): Long?            // key "active:<id>", JSON as in 0.9.0 plus "since"
    fun before(id: Long): JSONObject?; fun put(id: Long, before: JSONObject); fun forget(id: Long)
    fun waiting(id: Long): Set<Int>; fun setWaiting(id: Long, parts: Set<Int>)   // "waiting:<id>"
    fun isStopped(id: Long): Boolean; fun setStopped(id: Long, on: Boolean)      // "stopped:<id>"
}
sealed interface RoutineEvent { Manual(id); Stop(id); Happened(moment: Moment, routineId: Long? = null); Evaluate }
object RoutineEngine {
    fun post(event: RoutineEvent): Job
    suspend fun handleNow(event: RoutineEvent)
    fun runNow(id: Long); fun stop(id: Long)
    fun running(app: PlanrApp): Flow<Map<Long, Long>>          // id to since when
    suspend fun begin(r: Routine)                              // new, changed or switched on: which conditions wait
}
```

- [ ] **Step 1: Write the failing tests**, with `PhoneNow` read through a replaceable `RoutineEngine.look: (PlanrApp) -> PhoneNow`:
  - a routine of place and window starts, says since when, and ends when the place is left, with the volume back.
  - stopped by hand: volume back, not running, stays stopped on the next look, starts again after its conditions were false once.
  - saved while away with "I leave": not running; there, then away: running.
  - switched off and on again while away: waits again. Changing only its name: doesn't wait again.
  - any of an alarm and a window, already running: stopping the alarm does the steps again, and what is put back is still from the start.
  - a routine that ran in 0.9.0 (record without `since`) ends as before.
  - deleted: nothing of it stays in `routine_state`.
- [ ] **Step 2:** Run. Expected: FAIL. **Step 3:** Implement: `TimeStart` becomes `Happened(Moment.Clock(at), id)`; the timer's intent carries the time it was set for (`EXTRA_AT`), and one without it (set by 0.9.0) counts as now. `since` grows by at least 1 ms from one start to the next, so there is always a later one. `RoutineReceiver` and later wake-ups hold the phone awake until the event is handled, at most 9 s (`goAsync`).
- [ ] **Step 4:** Run the suite. Expected: PASS. **Step 5:** Commit "Routines wait, run, end and can be stopped".

---

### Task 4: Two routines, one phone

**Files:** Create `routine/Steps.kt`. Modify `routine/RoutineEngine.kt`. Test `routine/RoutineEngineTest.kt`.

**Interfaces:** Produces `Steps.perform(app, routine, action, before: JSONObject)`, `Steps.putBack(app, routine, before: JSONObject)`, `Steps.handOver(from: JSONObject, to: JSONObject): JSONObject` (what is left to put back). Keys in `before`: `dnd`, `ringer`, `media`, `groups` as in 0.9.0; `wifi`, `bluetooth`, `rotate` (Boolean), `brightness` `{level, auto}`, `devices` `{address: wasConnected}`, `joined` `[name]`.

- [ ] **Step 1: Write the failing tests:** A (18 to 23, volume 40) then B (20 to 22, volume 20), from 70: B ends first: 40, then 70. A ends first: stays 20, then 70 when B ends. The same with an alarm group. Something only A changed goes back when A ends although B runs. `handOver` keeps what B already remembers of things A never touched. If `putBack` throws, the record stays and the next look tries again.
- [ ] **Step 2:** FAIL. **Step 3:** Implement: a step always remembers how it was, even when nothing had to change; putting back runs in the order media, ringer, dnd, groups, brightness, rotate, joined, devices, bluetooth, wifi (the speaker's volume before the speaker). **Step 4:** PASS, whole suite. **Step 5:** Commit "The routine that started later keeps what both changed".

---

### Task 5: Wi-Fi, Bluetooth, brightness and turning

**Files:** Create `phone/Radios.kt`, `phone/PairedDevices.kt`, `phone/WifiJoin.kt`, `phone/Screen.kt`, `routine/Waking.kt` (the one-tap activity). Modify `routine/Steps.kt`, `engine/Notifier.kt`, `AndroidManifest.xml`. Test `phone/*Test.kt`, `routine/RoutineEngineTest.kt`, `ManifestTest.kt`.

**Interfaces:** Produces:

```kotlin
enum class Radio { WIFI, BLUETOOTH }
object Radios {
    fun isOn(c: Context, r: Radio): Boolean?
    fun canBySelf(c: Context, r: Radio): Boolean            // Bluetooth up to Android 12; PLANR Switches (its own plan)
    fun set(c: Context, r: Radio, on: Boolean): Boolean     // by itself; false: ask for a tap
}
object PairedDevices {
    enum class Kind { CAR, HEADPHONES, SPEAKER, WATCH, OTHER }
    data class Paired(val address: String, val name: String, val kind: Kind, val connected: Boolean, val plays: Boolean)
    fun allowed(c: Context): Boolean; fun all(c: Context): List<Paired>
    fun isConnected(c: Context, address: String): Boolean?
    fun heard(c: Context, address: String, connected: Boolean)
    suspend fun connect(c: Context, address: String): Boolean; suspend fun disconnect(c: Context, address: String): Boolean
}
object WifiJoin {
    enum class Allowed { YES, NO, NOT_ASKED }
    fun join(c: Context, name: String): Boolean; fun leave(c: Context, name: String)
    fun setPassword(c: Context, name: String, password: String?); fun hasPassword(c: Context, name: String): Boolean
    fun wrong(name: String, password: String): String?      // in words
    fun tidy(c: Context, wanted: Set<String>)               // forgets networks no routine joins
}
object Screen { fun allowed(c): Boolean; fun level(c): Level; fun set(c, percent: Int); fun put(c, Level); fun turns(c): Boolean; fun setTurns(c, Boolean) }
fun Notifier.tapTo(c: Context, r: Routine, radio: Radio, on: Boolean); fun Notifier.noTap(c: Context, routineId: Long)
```

- [ ] **Step 1: Write the failing tests.** Words of the notification: title the routine's name, text "Tap to turn Wi-Fi on", "Tap to turn Bluetooth off"; none when the phone is already as wanted; gone when the routine ends; at the end one more tap is asked only if it is still as the routine left it. A device step while Bluetooth is off asks "Tap to turn Bluetooth on and connect JBL Flip". Passwords: 8 to 63 characters, no password means an open network, "The password needs at least 8 characters."; a network's name is 1 to 32 bytes; the password is in no backup and not in the routine. The slider's curve: `percentToLevel(100) == 255`, `percentToLevel(0) == 1`, `percentToLevel(50)` is 22 of 255 (as Android's own slider), and back. Brightness turns automatic off and brings it back. Without permission, a step does nothing and the next one still runs. The manifest asks for `BLUETOOTH_CONNECT`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE`, `WRITE_SETTINGS`, and still not for internet or location.
- [ ] **Step 2:** FAIL. **Step 3:** Implement. Bluetooth devices connect through `BluetoothProfile.A2DP`'s `connect`, found by name, waited for up to 8 s. One tap opens a see-through activity that opens `Settings.Panel.ACTION_WIFI`, or Android's question to turn Bluetooth on or off, and then goes on with what waited for it. **Step 4:** PASS, whole suite. **Step 5:** Commit "Steps for Wi-Fi, Bluetooth, brightness and auto-rotate".

---

### Task 6: Woken by Bluetooth and by the charger

**Files:** Modify `routine/Waking.kt`, `routine/PhoneNow.kt`, `engine/BootReceiver.kt`, `PlanrApp.kt`, `AndroidManifest.xml`. Test `routine/WakingTest.kt`.

**Interfaces:** Produces `DeviceReceiver` (`ACL_CONNECTED`, `ACL_DISCONNECTED`), `ChargerWatch.sync(app)` (watches only while a switched-on routine asks about the charger).

- [ ] **Step 1: Write the failing tests:** the event of a paired device starts its routine and ends it; after a restart (another `BOOT_COUNT`) or with Bluetooth off, nothing counts as connected; the charger is watched only while a routine needs it, and not after it is deleted or switched off; plugging in while PLANR is closed is noticed at the next look.
- [ ] **Step 2:** FAIL. **Step 3:** Implement with what the test phone showed (see "Charger" at the end). **Step 4:** PASS, whole suite. **Step 5:** Commit "Bluetooth and the charger wake routines".

---

### Task 7: In words, and what is missing

**Files:** Modify `routine/RoutineText.kt`; create `routine/RoutineNeeds.kt`. Test `routine/RoutineTextTest.kt`, `routine/RoutineNeedsTest.kt`.

**Interfaces:** Produces `RoutineText.trigger(t, l)` for cards, `RoutineText.row(condition, l): Pair<String, String?>` and `RoutineText.row(action, l): Pair<String, String?>` for the form, `RoutineText.putBack(actions): String`, `RoutineText.since(ms, now, t): String`; `routineNeeds(context, routine): List<AlarmNeed>`.

- [ ] **Step 1: Write the failing tests** with the preview's own examples:

| Conditions | On the card |
|---|---|
| at Home, 18:00 to 23:00 | "You are at Home, 18:00 to 23:00" |
| at Work, Mon to Fri all day | "You arrive at Work, Mon to Fri" |
| away from Home, Mon to Fri all day | "You leave Home, Mon to Fri" |
| Car Audio connected | "Car Audio connects" |
| any: Car Audio, or charging | "Car Audio connects, or the phone is charging" |

  Form rows: "You are at Home" / "Within 150 m"; "18:00 to 23:00" / "Every day"; "Wi-Fi on" / "One tap from you"; "Connect JBL Flip" / "By itself"; "Media volume 40%" / "By itself". Steps on a card: "Wi-Fi on, connect JBL Flip, media volume 40%"; "Sound on, then open Maps". Put back: "Volume goes back by itself, Wi-Fi with one more tap". Since: "Running since 18:12", from another day "Running since Monday at 18:12". Today's words for one old condition don't change.
- [ ] **Step 2: Needs**, each missing thing once, in this order: Do Not Disturb, Nearby devices, Change system settings, Notifications, places (CONECTR, ExoMaps, the yes in ExoMaps; a later plan fills in the last two), Wi-Fi password. Nothing for what isn't used.
- [ ] **Step 3:** FAIL. **Step 4:** Implement. **Step 5:** PASS, whole suite. **Step 6:** Commit "Several conditions and new steps in words, and what they need".

---

### Task 8: The list

**Files:** Modify `routine/RoutinesScreen.kt`, `ui/theme/PlanrIcons.kt`. Test `ui/RoutinesScreenTest.kt`.

- [ ] **Step 1: Write the failing tests:** a running one says "Running since 18:12" and offers "Stop" and "Edit", and Stop ends it; one that misses something shows the first need as a strip with "Set up" or "Fix"; ready-made ones are offered under an empty list only; "New routine" stays. In all five looks and at double text size every control is named and 48 dp.
- [ ] **Step 2:** FAIL. **Step 3:** Implement as in the preview's first screen. Tile per routine: from its first condition (place green, Bluetooth and time blue, overnight purple, alarm orange, Wi-Fi purple, charger green, by hand plain); a place or device shows its kind's icon. **Step 4:** PASS. Look at the pictures. **Step 5:** Commit "The routine list says what runs and what is missing".

---

### Task 9: The form, conditions and steps

**Files:** Rewrite `routine/RoutineEditor.kt`; create `routine/ConditionPages.kt`, `routine/StepPages.kt`, `routine/PlacesPage.kt`. Modify `ui/PlanrRoot.kt` if the pages need it. Test `ui/RoutineFormTest.kt`.

- [ ] **Step 1: Write the failing tests**, going the way a person goes: new routine, add "Bluetooth device", allow Nearby devices, pick Car Audio, add the time from 18:00 to 23:00, "All of these | Any of these" appears, add steps "Wi-Fi on or off" and "Media volume", save, and the saved routine is the expected one. Changing and removing each. "You run it" replaces the others after asking nothing. Two moments with all: the sentence, and Save off. A ready-made one opens filled in and says "Choose the place". Leaving asks when something changed. Turning the phone keeps the form and the open page. Everything today's tests check about names, days, end times, deleting and undo still holds, in the new wording.
- [ ] **Step 2:** FAIL. **Step 3:** Implement from the preview's screens 2 to 10. **Step 4:** PASS, pictures in five looks looked at. **Step 5:** Commit "A form with several conditions, places, devices and networks".

---

### Task 10: On a phone

- [ ] On the Android 16 test phone, with a debug build: each new step does what it says; one tap for Wi-Fi and Bluetooth; joining the phone's own test network and leaving it; the charger noticed with PLANR closed and the battery at 40%; brightness 40% is where the slider shows 40%; a restart in the middle of a running routine. Write what was seen into the pull request, also what couldn't be tried.
- [ ] `./gradlew testDebugUnitTest lintDebug assembleDebug`. Expected: PASS.

## Charger

Android doesn't wake a closed app when the charger goes in. A job that asks for charging runs at once above 90%, but below that Android calls the phone "charging" only after the level has risen for a while. So PLANR also looks every few minutes with an alarm that doesn't wake the phone: plugging in lights the screen, and a look that is due then happens at once. What the test phone showed decides the interval (task 6).
