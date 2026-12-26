# PLANR Redesign Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** PLANR plans the day and nothing else, in Classic, Noir and Glass, usable by everyone, with Habit and its history removed and no planned item lost.

**Architecture:** Keep the data layer, schedulers and parser. Take Habit out first (tasks 2 to 5) so that everything after it is smaller. Then add a `Look` (plain data per theme) and one set of accessible parts, and rebuild each screen from those parts. Decisions (day order, sections, spoken text, conversions) live in pure functions with tests.

**Tech Stack:** Kotlin 2.2.10, Jetpack Compose Material 3 (BOM 2025.02.00), Room 2.7.0, JobScheduler. Tests: JUnit 4, and Robolectric, Compose UI test and Room testing (tests only).

**Spec:** `docs/superpowers/specs/2026-12-25-planr-redesign-design.md`

## Global Constraints

- Android 11 (API 30) and later; no new runtime libraries; no internet permission, ever.
- Database changes need a real migration, never a wipe; every older version still upgrades.
- These class names stay: `MainActivity`, `ShareActivity`, `AlarmRingActivity`, `AlarmService`, `AlarmReceiver`, `ReminderReceiver`, `RoutineReceiver`, `BootReceiver`, `QuickAddTileService`, `PlanrWidget`, `TodayWidget`, `QuickAddWidget`.
- These names stay on screen: "Backup & sync", "Auto-backup & sync folder", "Back up now", "Connected apps", "Share with AI through CONECTR".
- Targets at least 48 dp; text 4.5:1; icons and control outlines 3:1; every control named; titles are headings.
- Nothing only by colour, swipe or long press. Times follow the phone's 12 or 24-hour setting.
- `VERSION` and `website/` don't change. CONECTR, XPENC and FITNS don't change.
- Every commit builds and passes `./gradlew testDebugUnitTest`.

## Review Focus

1. **12-hour phones with large text:** "10:30 AM" at 2× text is about four times as wide as "09:41" in the preview. Times wrap or widen, never clip. (Test in task 9.)
2. **Overdue items that repeat or come from XPENC:** "Do today" would shift the whole series, or be undone by the next sync, so they don't offer it. (Test in task 9.)
3. **The update lands while a Habit-started routine or Wind Down holds Do Not Disturb on:** the phone must not stay silent forever. (Test in task 5.)
4. **Lists whose colour isn't one of PLANR's eight** (XPENC's green, a backup from elsewhere): they get the nearest readable colour, never an invisible one. (Test in task 6.)
5. **The nights the clock changes, and events that cross midnight:** items keep their place and none disappears. (Test in task 9.)

## Files

| Area | Files | Responsibility |
|---|---|---|
| Time | `time/MinuteWindow.kt`, `time/TimeText.kt` | Daily windows and day masks; times and days in words |
| Update | `HabitCleanup.kt`, `routine/RoutineUpgrade.kt` | One-time tidy-up after the update; what an old routine becomes |
| Background | `engine/HourlyJob.kt` | The hourly work Habit's service used to do |
| Theme | `ui/theme/Look.kt`, `Hue.kt`, `Type.kt`, `Theme.kt`, `PlanrIcons.kt` | Values per theme; list and note colours; fonts; wiring; icon sets |
| Parts | `ui/components/Cards.kt`, `Rows.kt`, `Controls.kt`, `Fields.kt`, `Bars.kt`, `Sheets.kt` | The only place that draws cards, rows, switches, chips, bars and sheets |
| Shell | `ui/MainActivity.kt`, `ui/PlanrRoot.kt`, `ui/Destination.kt` | Entry points; tabs, pages and sheets; what a shortcut opens |
| Add | `smart/SmartAdd.kt`, `smart/AddSheet.kt`, `smart/ContactBar.kt` | From text to item; the sheet; linking a contact |
| Today | `today/DayPlan.kt`, `today/DayPicker.kt`, `today/TodayScreen.kt`, `connect/SuggestionsSheet.kt` | Order of the day; week and month; the tab; AI suggestions |
| Reminders | `reminder/ReminderSections.kt`, `RemindersScreen.kt`, `ReminderEditor.kt`, `ListDialog.kt` | Sections and "Do today"; the tab; the form; a list's name and colour |
| Alarms | `alarm/AlarmReadiness.kt`, `AlarmScreen.kt`, `AlarmEditor.kt`, `AlarmRingActivity.kt` | What could stop a ring; the tab; the form; ringing |
| Routines | `routine/RoutineText.kt`, `RoutinesScreen.kt`, `RoutineEditor.kt` | When and Then in words; cards; the form |
| Notes | `notes/NotesScreen.kt`, `NoteEditor.kt` | The tab; a note |
| Settings | `ui/settings/SettingsScreen.kt`, `NotificationsPage.kt`, `BackupPage.kt`, `ConnectedAppsPage.kt`, `ui/screens/AboutScreen.kt`, `SearchScreen.kt`, `ui/onboarding/OnboardingScreen.kt` | One page each |
| Widgets | `ui/widget/WidgetText.kt`, `WidgetLook.kt`, `PlanrWidget.kt`, `MoreWidgets.kt` | What they say; how they look; drawing them |

All under `app/src/main/java/com/exosynk/planr/`. Tests mirror them under `app/src/test/java/com/exosynk/planr/`.

---

### Task 1: A test version beside the real one, and tests that know Android

**Files:** Modify `app/build.gradle.kts`, `gradle/libs.versions.toml`, `.gitignore` (`.kotlin/`). Create `app/src/debug/res/values/strings.xml`, `app/src/test/resources/robolectric.properties`. Add `app/schemas/com.exosynk.planr.data.db.PlanrDatabase/6.json` (exported by today's code). Test `TestBuildTest.kt`.

**Interfaces:** Produces: Robolectric with resources, native graphics and a plain `Application` by default; a test that needs PLANR itself uses `@Config(application = PlanrApp::class)`.

- [ ] **Step 1:** Add test-only libraries: `org.robolectric:robolectric`, `androidx.compose.ui:ui-test-junit4`, `androidx.room:room-testing`, `androidx.test:core-ktx`; debug-only `androidx.compose.ui:ui-test-manifest`. `testOptions.unitTests.isIncludeAndroidResources = true`.
- [ ] **Step 2: Write the failing test**

```kotlin
@Test fun installsBesideTheRealApp() {
    assertEquals("com.exosynk.planr.debug", context.packageName)
    assertEquals("PLANR Test", context.getString(R.string.app_name))
}
```

- [ ] **Step 3:** Run `./gradlew testDebugUnitTest --tests '*TestBuildTest*'`. Expected: FAIL, package is `com.exosynk.planr`.
- [ ] **Step 4:** `debug { applicationIdSuffix = ".debug" }` and `app_name` "PLANR Test" in the debug resources.
- [ ] **Step 5:** Run it again, then the whole suite. Expected: PASS.
- [ ] **Step 6:** Commit "Give the test build its own name so it installs beside PLANR".

---

### Task 2: Time windows and times in words, without Habit's schedule

**Files:** Create `time/MinuteWindow.kt`, `time/TimeText.kt`. Modify `routine/RoutineTime.kt`, `alarm/AlarmTime.kt`, `today/CalendarModel.kt`. Test `MinuteWindowTest.kt` (takes over the window cases of `ScheduleTest.kt`), `TimeTextTest.kt`.

**Interfaces:** Produces:

```kotlin
fun dayBit(day: DayOfWeek): Int                       // bit 0 = Monday
const val EVERY_DAY = 0b1111111
data class MinuteWindow(val start: Int, val end: Int, val days: Int = EVERY_DAY) {
    fun isActiveAt(now: LocalDateTime): Boolean
    fun startDate(now: LocalDateTime): LocalDate      // yesterday after midnight
    fun endAt(now: LocalDateTime): LocalDateTime
}
class TimeText(val is24Hour: Boolean, val locale: Locale = Locale.getDefault()) {
    fun time(t: LocalTime): String
    fun time(minuteOfDay: Int): String
    fun day(d: LocalDate, today: LocalDate): String
    fun at(at: LocalDateTime, allDay: Boolean, now: LocalDateTime): String
    fun days(mask: Int): String
    companion object { fun of(context: Context): TimeText }
}
```

- [ ] **Step 1: Write the failing tests.** Windows: 23:00 to 07:00 on Fridays is active Friday 23:30 and Saturday 06:59, not Saturday 07:00 or 23:30; its `startDate` at Saturday 02:00 is Friday and `endAt` is Saturday 07:00; equal start and end is the whole day. Words, with today = Friday 25 December 2026:

```kotlin
assertEquals("18:00", TimeText(true, Locale.US).time(LocalTime.of(18, 0)))
assertEquals("6:00 PM", TimeText(false, Locale.US).time(LocalTime.of(18, 0)))
assertEquals("Yesterday", t.day(today.minusDays(1), today))
assertEquals("Monday", t.day(today.plusDays(3), today))
assertEquals("Friday 1 January 2027", t.day(today.plusDays(7), today))
assertEquals("Tomorrow at 18:00", t.at(today.plusDays(1).atTime(18, 0), false, now))
assertEquals("Today, all day", t.at(today.atStartOfDay(), true, now))
assertEquals("Mon to Fri", t.days(0b0011111)); assertEquals("Sat and Sun", t.days(0b1100000))
assertEquals("Mon, Wed", t.days(0b0000101)); assertEquals("Every day", t.days(EVERY_DAY)); assertEquals("Once", t.days(0))
```

- [ ] **Step 2:** Run them. Expected: FAIL to compile.
- [ ] **Step 3:** Implement; move the three callers over. `TimeText.of` reads `DateFormat.is24HourFormat`.
- [ ] **Step 4:** Run the suite. Expected: PASS, with `RoutineTest`, `PlannerTimeTest`, `CalendarModelTest` unchanged.
- [ ] **Step 5:** Commit "Keep time windows and time wording in one planner-owned place".

---

### Task 3: Routines without Habit

**Files:** Create `routine/RoutineUpgrade.kt`. Modify `routine/Routine.kt`, `RoutineEngine.kt`, `RoutineText.kt`, `RoutineEditor.kt`, `RoutinesScreen.kt`. Test `RoutineTest.kt`, `RoutineUpgradeTest.kt`.

**Interfaces:** Produces: `Trigger` = `Manual | Time | AlarmDismissed`; `Action` = `Dnd | Ringer | MediaVolume | AlarmGroupSwitch | Notify | TodayBrief | OpenApp`; `RoutineEvent` = `Manual | AlarmDismissed | TimeStart | Evaluate`;

```kotlin
object RoutineUpgrade {
    fun lostTrigger(triggerJson: String): Boolean     // what started it is gone
    fun convert(r: Routine): Routine?                 // null when nothing changes
}
suspend fun RoutineEngine.putBack(app: PlanrApp, r: Routine)  // undoes a running routine, if undoOnEnd, and forgets it
```

- [ ] **Step 1: Write the failing tests:** each of `charging`, `batteryLow`, `headphones`, `appOpened`, `offGridStarted`, `offGridEnded`, `focusFinished` converts to `Manual` and keeps name, id, on/off and remaining actions; `[focus, ringer]` becomes `[ringer]`; a timed routine with `gateway` keeps its time; an unchanged routine returns null; a routine left without actions is kept with `[]`.
- [ ] **Step 2:** Run. Expected: FAIL.
- [ ] **Step 3:** Implement. `OpenApp` starts the app when `Settings.canDrawOverlays(app)`, else `Notifier.openApp`. Templates: "Good morning" (alarm dismissed: Do Not Disturb off, sound on, today's plan), "Bedtime" (23:00 to 07:00: Do Not Disturb on, media volume 20 %), "Pack for tomorrow" (20:00 Mon to Fri: message "Pack your bag").
- [ ] **Step 4:** Run the suite. Expected: PASS.
- [ ] **Step 5:** Commit "Routines: keep what plans the day, run the rest by hand".

---

### Task 4: Take Habit out of the app

**Files:** Delete `ui/habit/`, `ui/lock/`, `ui/intercept/`, `admin/`, `ui/screens/{Home,Shields,Focus,Schedules,OffGrid,Insights}Screen.kt`, `engine/{PlanrAccessibilityService,Enforcer,OffGridManager,OffGridScheduler,OffGridShield,CallWatcher,ForegroundTime,UsageHelper,Routines}.kt`, `data/{OffGridStore,FocusStore,DailyCounters,ProgressStore,Progression,StatsRepository}.kt`, `res/xml/{accessibility_service_config,device_admin}.xml`, `res/drawable/{ic_tile_focus,ic_tile_offgrid}.xml`, and `ForegroundTimeTest.kt`, `ProgressionTest.kt`, `LockdownTest.kt`, `ScheduleTest.kt`. Create `engine/HourlyJob.kt`. Modify the manifest, `PlanrApp.kt`, `MainActivity.kt`, `Notifier.kt`, `Tiles.kt`, `BootReceiver.kt`, `AlarmService.kt`, `Reminders.kt`, `TodaySummary.kt`, `ConectrInbox.kt`, `AppsRepository.kt`, and the screens that link to Habit. Test `ManifestTest.kt`, `HourlyJobTest.kt`.

**Interfaces:** Produces `HourlyJob : JobService` with `companion { const val ID = 7001; fun schedule(context: Context) }`: hourly, kept across restarts; does `AutoBackup.runIfDue`, `XpencDues.sync` when on, `PlanrWidget.refresh`, `RoutineEvent.Evaluate`.

- [ ] **Step 1: Write the failing tests.** The installed package asks for none of `INTERNET`, `PACKAGE_USAGE_STATS`, `READ_PHONE_STATE`, has no accessibility service and no device admin, and still declares every class named in Global Constraints. Starting `PlanrApp` leaves one pending job, periodic, 60 minutes, persisted.
- [ ] **Step 2:** Run. Expected: FAIL.
- [ ] **Step 3:** Before deleting `OffGridManager`, `OffGridShield`, `FocusStore` and `CallWatcher`, note anything they change on the phone that outlives the app (Do Not Disturb, volume); it belongs in `HabitCleanup` (task 5). Then delete, and fix what no longer compiles.
- [ ] **Step 4:** Run the suite and `assembleDebug`. Expected: PASS. `grep -rniE "off-?grid|shield|lockdown|screen ?time|streak|wind ?down|eye ?care|gateway" app/src/main` finds only the data classes task 5 removes.
- [ ] **Step 5:** Commit "Remove Habit: screens, services and permissions".

---

### Task 5: Settings, backups, database and the one-time tidy-up

**Files:** Create `HabitCleanup.kt`. Modify `data/SettingsStore.kt`, `data/Backup.kt`, `data/db/PlanrDatabase.kt`; delete `data/db/Entities.kt`; export `app/schemas/.../7.json`. Test `BackupTest.kt`, `MigrationTest.kt`, `HabitCleanupTest.kt`, `ConectrInboxTest.kt`.

**Interfaces:** Produces:

```kotlin
enum class ThemeStyle(val title: String, val blurb: String) { CLASSIC, NOIR, GLASS }
data class PlanrSettings(val themeStyle: ThemeStyle = CLASSIC, val themeMode: ThemeMode = SYSTEM,
    val deviceCalendar: Boolean = false, val autoBackupFolder: String? = null, val xpencDues: Boolean = true)
class SettingsStore(context: Context) { val state: StateFlow<PlanrSettings>; val current: PlanrSettings
    fun edit(transform: (PlanrSettings) -> PlanrSettings) }
data class BackupData(val settings: PlanrSettings, val planner: PlannerData? = null)   // Backup.VERSION = 3
val MIGRATION_6_7: Migration
object HabitCleanup { suspend fun run(app: PlanrApp) }                                 // once, then remembered
```

- [ ] **Step 1: Write the failing tests.**
  - Backup: a version 2 file with shields, schedules, progress and sessions decodes to its planner and theme mode; a `charging` routine in it decodes as `Manual`; version 1 leaves the planner alone; version 3 round-trips with theme style; version 4 is refused with "This backup is from a newer PLANR. Update the app first."; a new file has none of `shields`, `schedules`, `progress`, `offGridSessions`.
  - Database: from the exported version 3, 4, 5 and 6 schemas with a row in every table, opening with `PlanrDatabase.build` keeps every reminder, alarm, group, list, note and routine, and the four Habit tables are gone.
  - Tidy-up: a `headphones` routine that is running with Do Not Disturb saved as "all" puts it back and becomes `Manual`; `dndByUs` with Do Not Disturb on priority turns it off, and leaves it alone if the person has since chosen another mode; the preference files `offgrid`, `offgrid_scheduler`, `focus`, `progress`, `daily_counters`, `routines` are gone; `settings` keeps theme, calendar, folder and dues; channels `reminders` and `progress` are gone; a second run does nothing.
- [ ] **Step 2:** Run. Expected: FAIL.
- [ ] **Step 3:** Implement. `PlanrApp.onCreate` runs `HabitCleanup` before `rescheduleEverything`, in the same coroutine.
- [ ] **Step 4:** Run the suite. Expected: PASS.
- [ ] **Step 5:** Commit "Drop Habit's data on update; keep every backup readable".

---

### Task 6: Classic, Noir and Glass

**Files:** Create `ui/theme/Look.kt`, `Hue.kt`, `Type.kt`, `PlanrIcons.kt`, `res/font/{sora,manrope,inter}.ttf`, `assets/licenses/{Sora,Manrope,Inter}-OFL.txt`. Rewrite `ui/theme/Theme.kt`. Test `LookTest.kt`, `HueTest.kt`.

**Interfaces:** Produces:

```kotlin
data class Look(val style: ThemeStyle, val dark: Boolean, val bg: Color, val text: Color, val muted: Color,
    val accent: Color, val onAccent: Color, val link: Color, val primary: Color, val onPrimary: Color,
    val track: Color, val outline: Color, val danger: Color, val hairline: Color, val card: Color, val cardFoot: Color,
    val cardEdge: Color, val cardEdgeWidth: Dp, val sheet: Color, val scrim: Color, val switchOn: Color, /* shapes, sizes */ …)
fun lookFor(style: ThemeStyle, mode: ThemeMode, systemDark: Boolean): Look            // Glass is always dark
val LocalLook: ProvidableCompositionLocal<Look>
@Composable fun PlanrTheme(alwaysDark: Boolean = false, content: @Composable () -> Unit)
enum class Hue(val title: String) { BLUE, GREEN, ORANGE, RED, PURPLE, TEAL, YELLOW, GREY }
fun hueOf(argb: Int): Hue
fun Look.tint(hue: Hue): Tint                                                         // dot, icon, tile top and foot
fun Look.noteTint(color: Int): NoteTint                                               // 0..7 as stored
```

- [ ] **Step 1: Write the failing tests.** In each of the five looks: text, quiet text, links and danger on background and on card are at least 4.5:1; text on filled buttons 4.5:1; ➕ icon on its button and control outlines on background and card 3:1; every list dot on a card 3:1; every tile icon on its tile 3:1; text and quiet text on all eight note colours 4.5:1. Glass is measured on what the eye sees: white at 17 % and 9 % over black. The eight stored list colours map to eight different hues; `0xFF3DDC97` maps to GREEN; black, white and transparent map to GREY; `lookFor(GLASS, LIGHT, false).dark` is true.
- [ ] **Step 2:** Run. Expected: FAIL.
- [ ] **Step 3:** Implement with the spec's two token tables. Derive the colours the preview didn't have, and adjust until the test passes. Map each look onto Material's colour scheme so that dialogs and pickers match.
- [ ] **Step 4:** Run the suite. Expected: PASS.
- [ ] **Step 5:** Commit "Classic, Noir and Glass, with contrast checked by a test".

---

### Task 7: One set of accessible parts

**Files:** Create `ui/components/{Cards,Rows,Controls,Fields,Bars,Sheets}.kt`; fold in what is still used from `Components.kt`, `Editor.kt`, `SettingsUi.kt` and delete those. Test helper `ui/AccessibilityRules.kt`, `ui/Looks.kt`; test `PartsTest.kt`.

**Interfaces:** Produces (all take their look from `LocalLook`):

```kotlin
PlanrCard(modifier, onClick, selected, content) · RowLine() · SectionHead(text, color, trailing)
ItemRow(title, detail, time, lead, trailing, onClick, spoken) · PickRow(label, value, onClick) · SwitchRow(label, checked, onChange, detail)
NavRow(icon, hue, title, detail, onClick)
PlanrSwitch · PlanrButton(text, onClick, kind = Fill|Tonal|Text|Danger, icon) · IconAction(icon, label, onClick)
PlanrChip(label, selected, onClick, dot) · Segmented(options, selected, onSelect) · Tick(done, title, onChange) · MoreMenu(of, items)
HueTile(icon, hue) · HueDot(hue) · PlanrField(label, value, onValueChange, …)
TabTop(title, onSearch, onSettings) · PageTop(title, onBack) · EditorTop(title, onClose, onSave) · PlanrNavBar(tab, onTab, onAdd)
PlanrSheet(title, onDismiss, content) · ChoiceSheet(title, options, selected, onPick) · ConfirmDialog(…)

// tests
fun SemanticsNodeInteractionsProvider.assertAccessible()   // every control has a name and is at least 48 dp each way
fun forEachLook(block: (Look) -> Unit)                     // five looks, text size 1 and 2
```

- [ ] **Step 1: Write the failing test:** a page holding every part passes `assertAccessible()` in every look at text size 1 and 2; a `SwitchRow` is one node with role Switch and the label in it; `Tick` reads "Mark Call Mum as done"; section heads are headings; the bar's four names are shown whether selected or not.
- [ ] **Step 2:** Run. Expected: FAIL.
- [ ] **Step 3:** Implement to the preview's sizes. Glass bar and sheets blur what's behind on API 31 and later, denser frost below.
- [ ] **Step 4:** Run; draw the page in every look and compare it with the preview. Expected: PASS and matching.
- [ ] **Step 5:** Commit "One set of accessible parts for all three themes".

---

### Task 8: Tabs, pages and the Add sheet

**Files:** Create `ui/Destination.kt`, `ui/PlanrRoot.kt`, `smart/SmartAdd.kt`, `smart/AddSheet.kt`, `smart/ContactBar.kt`; reduce `ui/MainActivity.kt` to entry points; delete `smart/SmartUi.kt`. Test `DestinationTest.kt`, `SmartAddTest.kt`, `ui/ShellTest.kt`.

**Interfaces:** Produces:

```kotlin
enum class Tab(val title: String) { TODAY, REMINDERS, ALARMS, NOTES }
data class Destination(val tab: Tab = Tab.TODAY, val page: String? = null, val routines: Boolean = false, val suggestions: Boolean = false)
fun destinationFor(open: String?): Destination
object SmartAdd {
    fun read(text: String, now: LocalDateTime, day: LocalDate?): SmartResult          // a picked day applies when the text names none
    fun understood(r: SmartResult, kind: SmartKind, t: TimeText, now: LocalDateTime): String
    suspend fun add(context: Context, r: SmartResult, kind: SmartKind, contact: ReminderContact?): String   // what to tell the person
}
@Composable fun AddSheet(day: LocalDate?, initialText: String, onDismiss: () -> Unit, onOpen: (String) -> Unit)
```

- [ ] **Step 1: Write the failing tests.** `"new-reminder"` opens page `reminder:0`; `"routines"` opens Alarms with Routines showing; `"ai-suggestions"` opens Today with the suggestions; `"habit"`, `"focus"`, `"offgrid"`, `null` and `"anything"` open Today. "Call Mum tomorrow at 6pm" is understood as "Reminder, tomorrow at 18:00"; "gym at 7" with Saturday picked lands on Saturday; "gym monday 7pm" with Saturday picked lands on Monday. In the shell, each tab has Search, Settings and Add; leaving a page returns to the tab it came from.
- [ ] **Step 2:** Run. Expected: FAIL.
- [ ] **Step 3:** Implement. Text typed in the sheet goes along when a form is opened.
- [ ] **Step 4:** Run the suite. Expected: PASS.
- [ ] **Step 5:** Commit "Four named tabs, with Add, Search and Settings on each".

---

### Task 9: Today

**Files:** Create `today/DayPlan.kt`, `today/DayPicker.kt`, `connect/SuggestionsSheet.kt`. Rewrite `today/TodayScreen.kt`. Test `DayPlanTest.kt`, `ui/TodayScreenTest.kt`.

**Interfaces:** Produces:

```kotlin
sealed interface DayEntry { val at: LocalDateTime; val allDay: Boolean }              // Due(occurrence), Ring(alarm), Event(event)
data class DayPlan(val overdue: List<Reminder>, val allDay: List<DayEntry>, val timed: List<DayEntry>, val nowAt: Int?, val notes: List<Note>)
fun planDay(date: LocalDate, now: LocalDateTime, reminders: List<Reminder>, alarms: List<Alarm>, groups: List<AlarmGroup>,
    events: List<CalendarEvent>, notes: List<Note>, zone: ZoneId): DayPlan
fun plannedCounts(from: LocalDate, to: LocalDate, …same inputs…): Map<LocalDate, Int>
fun dayLabel(d: LocalDate, today: LocalDate, selected: Boolean, planned: Int, locale: Locale): String
fun moveToToday(r: Reminder, now: LocalDateTime, zone: ZoneId): Reminder?             // null when it shouldn't be offered
```

- [ ] **Step 1: Write the failing tests.**
  - Order: all-day first, then 07:00 alarm, 10:30 event, 13:00 and 18:00 reminders; at 09:41 `nowAt == 1`; on another day `nowAt == null` and `overdue` is empty; something due earlier today stays in the day, not in Overdue.
  - Midnight and clock changes: an event from 22:00 yesterday to 02:00 shows today as all-day; in `Europe/Berlin` on 28 March 2027 a 02:30 reminder is still listed once, and on 31 October 2027 the order holds.
  - `dayLabel` gives "Friday 25 December, today, selected, 3 planned", "Saturday 26 December, 1 planned", "Sunday 27 December, nothing planned".
  - `moveToToday` at 09:41: yesterday 18:00 becomes today 18:00; yesterday 08:00 becomes today, all day; repeating, XPENC's and undated ones give null.
  - Screen: accessible in every look at text size 1 and 2, on a 12-hour phone too, with no time cut off; ticking, undoing, "Do today", Accept and Reject work.
- [ ] **Step 2:** Run. Expected: FAIL.
- [ ] **Step 3:** Implement to the preview.
- [ ] **Step 4:** Run; draw it in every look and compare. Expected: PASS and matching.
- [ ] **Step 5:** Commit "Today: overdue, then all day, then the day in order".

---

### Task 10: Reminders

**Files:** Create `reminder/ReminderSections.kt`, `reminder/ListDialog.kt`. Rewrite `reminder/RemindersScreen.kt`, `reminder/ReminderEditor.kt`. Test `ReminderSectionsTest.kt`, `ui/RemindersScreenTest.kt`.

**Interfaces:** Produces `enum class ReminderGroup(val title: String) { PINNED, OVERDUE, TODAY, TOMORROW, THIS_WEEK, LATER, NO_DATE, DONE }` and `fun reminderSections(reminders: List<Reminder>, now: LocalDateTime, zone: ZoneId): List<Pair<ReminderGroup, List<Reminder>>>`.

- [ ] **Step 1: Write the failing tests.** On Friday 25 December at 09:41: 08:00 today is Overdue; an all-day item today is Today; Saturday is Tomorrow; Sunday is This week; Monday is Later; no date is No date; a pinned overdue one is only in Pinned; completed ones are newest first; empty sections are left out. Screen and form accessible in every look at text size 1 and 2; Complete, Delete, Pin and Move to list are in the ⋮ menu; closing a changed form asks first.
- [ ] **Step 2:** Run. Expected: FAIL.
- [ ] **Step 3:** Implement. The form's rows: Date, Time, All day, Repeat; How, Also remind me; List, Contact, Pin to top; Details.
- [ ] **Step 4:** Run; draw and compare. Expected: PASS and matching.
- [ ] **Step 5:** Commit "Reminders: clear sections, and a menu for every swipe".

---

### Task 11: Alarms and Routines

**Files:** Create `alarm/AlarmReadiness.kt`. Rewrite `alarm/AlarmScreen.kt`, `alarm/AlarmEditor.kt`, `routine/RoutineText.kt`, `routine/RoutinesScreen.kt`, `routine/RoutineEditor.kt`. Test `RoutineTextTest.kt`, `ui/AlarmsScreenTest.kt`.

**Interfaces:** Produces `data class AlarmNeed(val title: String, val why: String, val ok: Boolean, val fix: Intent?)`, `fun alarmNeeds(context: Context): List<AlarmNeed>`, and `RoutineText.trigger(t, labels)`, `RoutineText.actions(list, labels)` as full phrases.

- [ ] **Step 1: Write the failing tests.** "You stop any alarm"; "23:00 to 07:00, every day"; "You run it"; "Do Not Disturb on, media volume 20%"; `Show the message "Pack your bag"`; no actions gives "Nothing yet. Edit it to add a step." Screens and forms accessible in every look at text size 1 and 2; an alarm that is off says "Off"; the group switch is named "All Workdays alarms"; Skip next, Move to group, Duplicate and Delete are in the ⋮ menu.
- [ ] **Step 2:** Run. Expected: FAIL.
- [ ] **Step 3:** Implement to the preview.
- [ ] **Step 4:** Run; draw and compare. Expected: PASS and matching.
- [ ] **Step 5:** Commit "Alarms and Routines side by side, in plain words".

---

### Task 12: Notes

**Files:** Rewrite `notes/NotesScreen.kt`, `notes/NoteEditor.kt`. Test `ui/NotesScreenTest.kt`.

- [ ] **Step 1: Write the failing test:** list and note accessible in every look at text size 1 and 2; one column at text size 2; every action shows its name; colours are named "No colour, Blue, Green, Orange, Red, Purple, Teal, Yellow" in the stored order; leaving a note saves it, and an empty new one isn't kept.
- [ ] **Step 2:** Run. Expected: FAIL.
- [ ] **Step 3:** Implement to the preview.
- [ ] **Step 4:** Run; draw and compare. Expected: PASS and matching.
- [ ] **Step 5:** Commit "Notes: named actions and named colours".

---

### Task 13: Settings, Search, About and first run

**Files:** Create `ui/settings/{SettingsScreen,NotificationsPage,BackupPage,ConnectedAppsPage}.kt`; delete `ui/screens/SettingsScreen.kt`. Rewrite `ui/screens/AboutScreen.kt`, `ui/screens/SearchScreen.kt`, `ui/onboarding/OnboardingScreen.kt`. Test `ui/SettingsScreenTest.kt`.

- [ ] **Step 1: Write the failing test:** every page accessible in every look at text size 1 and 2; picking Noir changes the look at once and is saved; with Glass the Auto, Light, Dark control is replaced by its note and the saved choice is untouched; the five names in Global Constraints are on screen word for word; first run asks for neither Accessibility nor Usage access; About credits the three fonts.
- [ ] **Step 2:** Run. Expected: FAIL.
- [ ] **Step 3:** Implement to the preview.
- [ ] **Step 4:** Run; draw and compare. Expected: PASS and matching.
- [ ] **Step 5:** Commit "Settings, Search, About and first run in the new look".

---

### Task 14: Ringing, sharing and widgets

**Files:** Rewrite the screens in `alarm/AlarmRingActivity.kt`; modify `smart/ShareActivity.kt`, `ui/widget/*`, `res/layout/widget_*.xml`, `res/xml/widget_info.xml`, `res/values/strings.xml`. Create `ui/widget/WidgetText.kt`, `ui/widget/WidgetLook.kt`. Test `WidgetTextTest.kt`, `ui/RingScreenTest.kt`, `ui/WidgetTest.kt`.

**Interfaces:** Produces `data class NextUp(val label: String, val title: String, val detail: String)`, `fun nextUp(d: TodayData, now: LocalDateTime, t: TimeText): NextUp`.

- [ ] **Step 1: Write the failing tests.** Next up: "Next, 18:00" / "Call Mum" / "1 more today"; nothing left: "Today" / "Nothing left" / "Next alarm Monday at 07:00"; overdue adds "1 overdue". Ringing: one tap snoozes; the first tap on Stop says "Tap again to stop", the second stops; a TalkBack click stops at once; accessible in every look. Widgets inflate in every look and none mentions Focus or screen time.
- [ ] **Step 2:** Run. Expected: FAIL.
- [ ] **Step 3:** Implement.
- [ ] **Step 4:** Run the suite. Expected: PASS.
- [ ] **Step 5:** Commit "Ringing, sharing and widgets follow the theme".

---

### Task 15: Words, documents and a last look

**Files:** Modify `README.md`, `docs/FEATURES.md`, `docs/DEVELOPMENT.md`, `PRIVACY.md`, `ROADMAP.md`, `CHANGELOG.md` (under "Unreleased"), `branding/planr_banner.svg`, `NOTICE` (fonts), `.github/ISSUE_TEMPLATE/*` where they mention Habit.

- [ ] **Step 1:** Describe the app as it now is: no Habit, three themes, the smaller permission list, backup version 3, the test build, how to draw the screens.
- [ ] **Step 2:** `grep -rniE "habit|off-?grid|shield|guard your attention|screen ?time" --exclude-dir=website --exclude-dir=release-notes --exclude-dir=superpowers .` finds only history and the update code.
- [ ] **Step 3:** `./gradlew testDebugUnitTest lintDebug assembleDebug assembleRelease`. Expected: all pass; the release build proves nothing needed at run time is stripped.
- [ ] **Step 4:** Draw every screen in all five looks at text size 1 and 2 and look at each one.
- [ ] **Step 5:** Commit, push, open a draft pull request.
