# Developing PLANR

Build, release and architecture notes. Start with [CONTRIBUTING.md](../CONTRIBUTING.md).

## Releasing (maintainers)

Releases must be signed with the ExoSynk Labs key: see [SIGNING.md](SIGNING.md).

1. Write `release-notes/vX.Y.Z.md` and add the version to `CHANGELOG.md`.
2. Set `VERSION` to `X.Y.Z` and push to `main`. You can also use **Actions → Release APK →
   Run workflow**, or push a `vX.Y.Z` tag.
3. The **Release APK** workflow builds `PLANR-X.Y.Z.apk`, signs it with the
   ExoSynk Labs key from repo secrets, and publishes the GitHub Release.

`versionCode` comes from the version: `MAJOR*10000 + MINOR*100 + PATCH`.

The website picks up the new version, its size and its download link by itself, once the release is out.

## Build

Every pull request and every push to `main` builds a debug APK on GitHub Actions. Download it
from the run's **Artifacts** section.

Local build requirements: Android Studio (latest), JDK 21, Android SDK 36.

```bash
./gradlew assembleDebug        # app/build/outputs/apk/debug/
./gradlew testDebugUnitTest    # everything below, without a phone
```

A debug APK is a **test version**: it has its own app ID (`com.exosynk.planr.debug`) and name
(**PLANR Test**), so it installs beside the real PLANR and never touches its data. CONECTR only
talks to the signed PLANR, so XPENC dues and AI suggestions can't be tried in the test version.

## Tests, and pictures of the screens

The unit tests cover the logic (times, repeats, smart input, routines, backups old and new) and
the screens. The screens run on real Android code through [Robolectric](https://robolectric.org),
in all five looks, at normal text size and with everything enlarged. A test fails when something
to tap has no name, is smaller than 48 dp, or when text is cut off. `LookTest` measures the contrast of
every theme's colours.

To see the screens, name a folder and draw them:

```bash
PLANR_SHOTS="$PWD/build/shots" ./gradlew :app:testDebugUnitTest --rerun --tests '*InEvery*'
```

What a test can't show is how a phone behaves: ringing over the lock screen, exact timing and
TalkBack by ear. Try those on a phone, with **Settings → Notifications → Ring a test alarm**.

## Website

`website/` is [planr.exosynk.com](https://planr.exosynk.com): plain HTML, CSS and JavaScript, with
no build step and nothing loaded from elsewhere. It goes live with every push to `main` that changes it.

```bash
python3 -m http.server -d website       # then open http://localhost:8000
node --test website-tests/*.test.mjs
```

- `parser.js` reads what a visitor types as the app does: it is `smart/` in JavaScript.
  `app/src/test/resources/typed-plans.tsv` lists typed plans and what comes of them, and both sides
  are tested against it. When you change how PLANR reads plans, add a line there and change both.
- `demo.js` is the small PLANR beside the title, `moments.js` the seven moments of the day, and
  `main.js` the themes, the text size and the box to type in.
- `screens/` holds the app's own screens, drawn with `PLANR_SHOTS` as above. Draw them again when
  the look of a tab changes.

## How it works

- **Screens.** `ui/PlanrRoot.kt` holds the four tabs and the pages on top of them; there is no
  navigation library. A theme is a `Look` (`ui/theme/`): colours, shapes and type that the parts in
  `ui/components/` draw with. Screens use those parts, so a new screen is accessible and themed
  by using them too.
- **Alarms and reminders.** `AlarmScheduler` and `ReminderScheduler` set the next exact alarm for
  each. `AlarmReceiver` starts `AlarmService`, which rings, and `AlarmRingActivity` fills the
  screen. Everything is set again when the phone starts, the clock or time zone changes, or PLANR is updated.
- **Routines.** A `Trigger` is one condition or `Several`, joined by all or any. `RoutineLogic` decides
  from them and from `PhoneNow` (what the phone is connected to, the charger, the place) whether a routine
  should run. `RoutineEngine` runs the steps, remembers how things were in `Running`, and puts them back at the
  end. What Android lets no app do by itself goes out as a notification with one tap (`OneTapActivity`).
- **What wakes a routine** is in `Waking`: exact alarms for times, Bluetooth and charger broadcasts, and a knock
  from CONECTR for places and Wi-Fi networks. Android tells a closed app nothing about the charger, so PLANR
  looks every 7 minutes while a routine asks for it, without waking the phone.
- **What a routine switches on the phone** is in `Steps`, with the parts that Android makes hard in `phone/`.
- **AI apps.** `AiSnapshot` is what they see, `AiChange` what they may suggest, and `AiApply` checks it and does
  it, once it is accepted or when the person allows that kind without asking. `AiWorld` has everything an app
  can name. Hidden names go out as signs (`#1a2b3c4d`), different on every phone.
- **About once an hour** `HourlyJob` saves the day's backup, brings in XPENC's dues, writes the
  widgets again and looks whether a routine should have started or ended.
- **Backups.** `data/Backup.kt` writes format version 3, or 4 as soon as a routine uses something that 0.9
  doesn't know, so that an older PLANR refuses it and loses nothing. Versions 1 and 2 can still be restored;
  what they hold about Habit is left out. PLANR 0.8 and older refuse a version 3 backup.
- **Database.** Room, version 7. Every change needs a `Migration` and the exported schema in
  `app/schemas/`. `MigrationTest` runs the update on a database from an older version.
- **Update from 0.8.** `HabitCleanup` runs once: it ends what Habit had left switched on, keeps its
  routines as far as they can still run, and deletes what it had saved.

## Project layout

```
app/src/main/java/com/exosynk/planr/
├── PlanrApp.kt                  service locator, sets everything again on start
├── HabitCleanup.kt              the first start after updating from 0.8 or older
├── today/                       Today: the order of a day, day picker, the phone's calendar
├── reminder/                    reminders & lists: scheduler, receiver, screens
├── alarm/                       alarms & groups: scheduler, ringing service, ringing screen, screens
├── routine/                     routines: conditions and steps, engine (start, steps, put back), screens
├── phone/                       Wi-Fi, Bluetooth, sound and screen: what routines switch
├── notes/                       notes & checklists
├── smart/                       smart input, contact lookup, Add sheet, share target
├── connect/                     CONECTR: XPENC dues, AI apps, news about places, pulled backups
├── data/                        Room database, settings, backup, auto-backup, crash log
├── engine/                      notifications, hourly job, start after a restart, CONECTR's knock, Quick add tile
├── time/                        times and dates in words, time windows
└── ui/                          Compose: tabs and pages, theme, components, settings, search, first run, widgets
```
