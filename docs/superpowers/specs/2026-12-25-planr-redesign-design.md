# PLANR redesign: plan the day, nothing else

Status: approved on 25 December 2026. The approval covered the approach, the
design, removing Habit with its saved history, and the previewed screens in all
three themes. Points marked **My call** were settled while writing this up.

## Intent

PLANR should do one job, planning your day, and look like it belongs with
XPENC. Today it does two: it plans the day, and it guards attention (app limits,
Focus, Off-Grid, screen time, streaks, Wind Down, Eye Care). The second half
makes the first half harder to use:

- Only the tab you're on shows its name.
- Search and Settings can only be opened from Today, and Routines are hidden
  among Today's buttons.
- Colour alone tells types and lists apart, and several colours are too faint in
  the light theme.
- A lot of controls are small, unnamed for a screen reader, or need a swipe.
- The Accessibility and Usage permissions are asked for features that have
  nothing to do with planning.

## Goals

1. Four tabs with names that always show: **Today, Reminders, Alarms, Notes**.
   ➕, Search and Settings are on every tab.
2. Three themes, **Classic, Noir and Glass**, matching XPENC. Classic and Noir
   come in light and dark; Glass is always dark.
3. Accessible: everything has a name for TalkBack, a target of at least 48 dp,
   readable contrast, and works at large text sizes. Nothing depends on colour
   or on a swipe alone.
4. Habit is gone: screens, background work, permissions and saved history.
5. Nothing people planned is lost: reminders, alarms, notes, lists, routines,
   settings and old backups all carry over.

## Not goals

- Changing CONECTR, XPENC or FITNS.
- New planning features (sub-tasks, projects, sharing, accounts).
- Translating the app, tablet-specific layouts, or a new app icon.
- Releasing. `VERSION` stays as it is; bumping it on `main` is what publishes.

## This would be a failure even if it "works"

- An alarm or reminder that rang before the update and doesn't after it.
- An older PLANR on another phone losing its data because of a new backup.
- A theme that looks right but can't be read, or a control only a swipe reaches.
- Any request for internet access, an account or analytics.

## Constraints

- Android 11 and later, Kotlin and Compose as today, no new runtime libraries.
- No internet permission, ever.
- Database changes need a real migration, never a wipe.
- Placed widgets, Quick Settings tiles and pending alarms point at class names,
  so the classes that stay keep their names: `MainActivity`, `ShareActivity`,
  `AlarmRingActivity`, `AlarmService`, `AlarmReceiver`, `ReminderReceiver`,
  `RoutineReceiver`, `BootReceiver`, `QuickAddTileService`, `PlanrWidget`,
  `TodayWidget`, `QuickAddWidget`.
- CONECTR's help text sends people to **Settings → Backup & sync →
  Auto-backup & sync folder → Back up now** and **Settings → Connected apps →
  Share with AI through CONECTR**. Those names stay exactly as they are.

## Approaches

| | What it means | Trade-off |
|---|---|---|
| **Rework the current app** (picked) | Keep the data, scheduling, alarms and parsing; replace the screens and the theme; take Habit out | The most careful work, but alarms, reminders and notes carry on untouched |
| Start over, or rebuild in Flutter like XPENC | One codebase style for the family | Months of re-proving alarms, widgets and backups, with every saved item at risk on the way |
| Reskin only | New colours on the current screens | Quick, but it stays as hard to use as it is today, and Habit stays |

## The design

### Getting around

- Bottom bar on the four tabs: icon plus name, always. ➕ sits in the middle
  (Classic, Noir) or beside the bar (Glass).
- Top of every tab: large title on the left, Search and Settings on the right.
- Editors, Search and Settings open as full pages with a Back or Close button.
  Leaving a page returns to the tab it was opened from.
- Old shortcuts that still say "habit", "focus" or "offgrid" open Today.

### Today

From top to bottom:

1. The date, with **Month** beside it. Month opens the full month, with
   Previous, Next and Today; **Week** closes it.
2. A Monday-to-Sunday strip. Each day shows its name, number and up to three
   dots for how much is planned. A screen reader hears "Friday 25 December,
   today, selected, 3 planned". Swiping changes week; Month does the same
   without a swipe.
3. When they apply: newer data from another phone (Use it here, Keep this
   phone's), and AI suggestions (Review).
4. **Overdue**, on today only: tick, title, when it was due and its list, and
   **Do today** for one-time reminders you own.
5. **Your day**: all-day items first, then everything in time order: phone
   calendar events, alarms, reminders. On today, a line marks the time now.
   Reminders have a tick, everything else an icon and its type in words.
6. **Notes edited this day**, only when there are some. **My call:** the preview
   didn't show it, but PLANR does this today and people may use it.
7. Once, until answered: an offer to show the phone's calendar here.

Picking another day shows that day the same way, without Overdue and the time
line, and with a **Today** button to come back. An empty day says so and offers
to add something to it.

### Adding something

➕ opens a sheet titled **Add to your day**:

- "What do you want to plan?" with a text field. As you type, a line says what
  PLANR understood ("Reminder, tomorrow at 18:00"), and the button names what it
  will add ("Add reminder").
- If a contact fits ("call Parth"), it can be linked right there.
- Below, "Or start with": Reminder, Alarm, Note, Routine. What was typed goes
  along into the form.

Sharing text to PLANR, the Quick add tile and the Quick add widget open the same
sheet. If a day other than today is picked in Today, new items default to it.

### AI suggestions

The sheet says "Nothing is added until you accept it." Each suggestion is a card
with its kind, title and detail in words, and **Reject** and **Accept**. PLANR
isn't told which AI app sent it, so it doesn't claim to know. A notification tap
from CONECTR opens this sheet.

### Reminders

- Chips: All, each list with its colour dot and name, New list. Picking a list
  shows an **Edit list** button.
- Sections: Pinned, Overdue, Today, Tomorrow, This week, Later, No date,
  Completed (closed until tapped, with Delete all completed).
- Each row: tick, title, when and list in words, and a ⋮ menu with everything a
  swipe can do. Swiping still works. Completing and deleting can be undone.

### Alarms and Routines

- A switch at the top of the tab: **Alarms | Routines**.
- Alarms: "Next: Wake up, Monday at 07:00", then groups, each with a switch for
  the whole group, then the rest. Each alarm shows its time, name, days in
  words, how it stops, a ⋮ menu (Skip next, Move to group, Duplicate, Delete)
  and a switch. One that is off says "Off". **My call:** the ⋮ menu isn't in the
  preview; without it those four would hide behind a long press.
- If something could stop an alarm from ringing, a card says so with a **Fix**
  button for each part.
- Routines: a card each with **When** and **Then** in words, a switch, **Run
  now** and **Edit**, then a few ready-made ideas.

### Notes

Chips All, Checklists, Archived. Pinned notes first, then the rest in two
columns (one column at very large text sizes). In a note, every action has its
name next to its icon: Checklist, Colour, Remind me, Share, Archive, Delete.
Colours have names.

### Editors

All four share one pattern: Close, title, Save; a title field; then cards of
rows with a label and its current value. Tapping a row opens the choice.
Switches are whole rows. Leaving with unsaved changes asks first; notes save
themselves, as today.

### Settings

- **Theme**: three cards (Classic "Clean and monochrome", Noir "Heavy type and
  ink outlines", Glass "Frosted cards on black") and Auto, Light, Dark. With
  Glass, a note says the light or dark choice is kept for the other themes.
- **Planning**: Notifications (including whether alarms can ring, and a test
  alarm), and a switch for the phone's calendar.
- **Your data**: Backup & sync, Connected apps, About PLANR.
- The wallpaper colour option (Material You) goes: each theme sets its own.

### Ringing screen

Follows the theme's dark side. Snooze and Stop can be dragged, as today, or
tapped. **My call:** Snooze works on the first tap, Stop asks for a second one so
that a sleepy touch doesn't end an alarm. With TalkBack or a switch device one
action is enough. The sums and the morning brief stay, without the habit lines.

### Widgets and tiles

- Small widget: what's next, when, and how much is left today, instead of
  screen time.
- Today widget: same content, without Habit.
- Quick add widget: Reminder, Alarm, Note. Focus goes.
- Widgets follow the chosen theme. The Focus and Off-Grid tiles go; Quick add
  stays.

## Themes

Tokens come from XPENC's `lib/core/theme/`, with the few tones that were too
faint made stronger. A test computes contrast for every pair below: 4.5:1 for
text, 3:1 for icons and control outlines.

| | Classic light | Classic dark | Noir light | Noir dark | Glass |
|---|---|---|---|---|---|
| Background | F2F2F5 | 000000 | F6F1EA | 0B0A0E | 000000 |
| Text | 0A0A0B | F5F5F6 | 140D12 | F6F1EC | F5F5F7 |
| Quiet text | 626267 | A3A3A9 | 5F545A | A79FAA | B0B0B6 |
| ➕ / on it | 2563EB / FFFFFF | 3B82F6 / FFFFFF | E2541B / 140D12 | FF9645 / 1B1118 | 0A84FF / FFFFFF |
| Links | 2563EB | 60A5FA | B23F10 | FFA45F | 5AAEFF |
| Filled button / on it | 0A0A0B / FFFFFF | F5F5F6 / 0A0A0B | 140D12 / FFF7EE | FF9645 / 1B1118 | 0A72E6 / FFFFFF |
| Track | E5E5EA | 232328 | E9E0D5 | 2A2330 | white 16% |
| Control outline | 87878F | 74747C | 1B1118 | 80768A | 8E8E95 |
| Danger | B91C1C | F87171 | B91C1C | FF8A80 | FF8A80 |
| Card | FFFFFF, 1 dp DBDBE1 | 17171A, 1 dp 2F2F35 | FFFDFA, 1.6 dp 1B1118 | 18151B, 1.6 dp 3A3040 | white 17% to 9%, 1 dp white 20%, lit top edge |
| Hairline | E5E5EA | 2A2A30 | none | none | white 16% |

| | Classic | Noir | Glass |
|---|---|---|---|
| Corners: card / control | 24 / 20 | 22 / 18 | 22 / 14, pill buttons |
| Type | System font | Sora titles, Manrope text | Inter |
| Tab title | 28 sp, bold | 29 sp, extra bold | 34 sp, bold |
| Icons | Rounded | Sharp | Rounded |
| Movement | Brisk | Smooth | Fluid |
| Bottom bar | Full width with a hairline | Floating outlined card | Floating frosted capsule |

- List and note colours are stored as they are now. Each theme shows its own
  tuned version of the nearest colour, so a list keeps its identity and its text
  stays readable. Every colour has a name.
- **My call:** Glass cards are translucent, not blurred; only the floating bar
  and sheets blur what's behind them, on Android 12 and later. Android 11 gets
  denser frost.
- Sora, Manrope and Inter are under the SIL Open Font License. Their licence
  texts ship with the app and About credits them.
- People who update start on Classic with their current light or dark choice.

## Accessibility rules

- Every control has a spoken name, and its state where it has one. A row speaks
  as one sentence. Titles and section names are headings.
- Targets are at least 48 dp. A switch row is one target.
- Anything a swipe or a long press does is also in a button or a ⋮ menu, and in
  TalkBack's actions.
- Type, list, overdue, off and done are written in words, not only coloured.
- Text wraps instead of being cut. Bottom bar names stop growing at 1.2×, since
  four names have to fit; everything else follows the phone's text size.
- Times follow the phone's 12 or 24-hour setting. (Today they are always
  12-hour in places.)
- Movement stops when the phone's "remove animations" is on.

## Removing Habit

- **Screens and code:** app limits, schedules, Focus, Off-Grid, Insights,
  levels, streaks, achievements, Gateway, emergency passes, Lockdown, Wind Down,
  Eye Care, the lock and pause screens.
- **Permissions:** Accessibility service, Usage access, phone state, device
  admin. "Display over other apps" stays: alarms use it to open their screen.
- **History:** the update deletes the four Habit tables (database version 7) and
  the Habit preference files (`offgrid`, `offgrid_scheduler`, `focus`,
  `progress`, `daily_counters`, `routines`), the Habit entries in `settings`,
  and the two Habit notification channels.
- **Left tidy:** if Wind Down had turned Do Not Disturb on, it is turned off
  again, as it would have been in the morning.

## Work in the background

Habit's Accessibility service did planner work on the side. That moves to an
hourly job run by Android: backup if due, XPENC dues, widgets, and a check that
routines are in the right state. Alarms, reminders and timed routines keep their
exact timers, as today. Opening PLANR still does all of it at once.

## Routines

- Run at a set time, after an alarm, or by hand: unchanged.
- Started by charging, low battery, headphones, opening an app, Off-Grid or
  Focus: kept, and now run by hand. If one is running when the update arrives,
  what it changed is put back first.
- Steps that started Off-Grid or Focus, or switched the Gateway, are dropped. A
  routine left with no steps is kept and says it has nothing to do yet.
- **My call:** "Open an app" opens it directly if PLANR may display over other
  apps; otherwise it sends a notification to tap. Only an accessibility service
  could do it before.

## Data and backups

- Database 6 to 7: drops `shield_rules`, `schedules`, `offgrid_sessions` and
  `daily_usage`, and touches nothing else. Every older version still upgrades.
- Backups from any older PLANR restore everything except the Habit parts.
  Routines in them are converted as above.
- **My call:** new backups are format version 3. An older PLANR would accept a
  version 2 file without Habit data and wipe its own Habit rules and progress;
  with version 3 it says "This backup is from a newer PLANR. Update the app
  first." CONECTR passes the file along without reading it, so nothing changes
  there.
- A backup carries the theme and the light or dark choice.

## Test version

Debug builds get their own app ID (`com.exosynk.planr.debug`) and the name
**PLANR Test**, so they install beside the real one. CONECTR only answers the
real, signed PLANR, so dues and AI suggestions can't be tried in the test
version.

## Words and documents

README, FEATURES, DEVELOPMENT, PRIVACY, ROADMAP and CHANGELOG describe the app
without Habit. "Guard your attention" goes from the app and the README banner.

**My call:** `website/` is not part of this change. It goes live as soon as
`main` changes, while the version people can download would still have Habit. It
should change together with the release.

## Testing

- Unit tests, written first, for logic: theme contrast, colour matching, the
  order of the day, reminder sections, spoken labels, times, time windows,
  routine conversion, backups old and new, and widget text.
- The database upgrade is run for real, from version 6 with data in it, in a
  local Android test environment (Robolectric, tests only).
- The screens are drawn in the same environment in all five looks, at normal and
  double text size, and checked by a test: every control has a name and a 48 dp
  target.
- `testDebugUnitTest`, `lintDebug` and `assembleDebug` pass before the pull
  request.
- Not possible here: a real phone. Ringing over the lock screen, exact timing
  and TalkBack by ear need trying on the test version.

## Left to the builder

File layout, component names, exact spacing where the preview doesn't settle it,
wording of small messages, and the shape of internal helpers. The preview wins
on looks; this document wins on behaviour.
