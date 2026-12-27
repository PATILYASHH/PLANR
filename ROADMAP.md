# PLANR — Roadmap

*An ExoSynk Labs project.*

PLANR is an offline planner for one thing: **your day**. What's overdue, what's next, what rings and
what to remember, on one calm screen that everyone can use. What it does today is in
[docs/FEATURES.md](docs/FEATURES.md); what changed in each version is in [CHANGELOG.md](CHANGELOG.md).

## What stays

- **Offline.** No `INTERNET` permission, no account, no analytics.
- **Only what a planner needs.** No location permission, no Accessibility service, no usage access, no watching other apps.
- **For everyone.** Every screen works with a screen reader, with large text and in every theme.
- **Free.** Apache 2.0, no ads, no paid tier.

## What may come

Status: 🔜 next · 💡 idea

### Planning
- 🔜 Reminders at a place, as routines have them: through ExoMaps, without a location permission in PLANR
- 🔜 Images and attachments in notes

### Alarms
- 🔜 Stopwatch, timer and world clock
- 🔜 Bedtime alarm with sleep sounds and a wake-up check

### Routines
- 🔜 **PLANR Switches**, a small extra app for those who want it: Wi-Fi and Bluetooth on or off without a tap

### Connected apps
- 🔜 FITNS workouts in PLANR's calendar and alarms ([plan](docs/exosynk-link.md))
- 💡 PC sync with the desktop agent

Ideas are welcome: [request a feature](https://github.com/PATILYASHH/PLANR/issues/new?template=feature_request.yml).

## No longer part of PLANR

Up to 0.8 PLANR also had **Habit**: app limits and pauses, Focus, Off-Grid Mode, screen time,
streaks and points, Wind Down and Eye Care. 0.9 took it out, so that PLANR does one job well and
needs far fewer permissions. The code is in the
[history](https://github.com/PATILYASHH/PLANR/tree/v0.8.2), under the same license.

## Play Store notes

- `USE_EXACT_ALARM` and `USE_FULL_SCREEN_INTENT` are for alarm and calendar apps, which PLANR is.
  Both must be declared in the Play Console, and so must the foreground service type
  `systemExempted` that the ringing service uses.
- The declarations for the Accessibility service and usage access are no longer needed.
- Uses a `<queries>` launcher intent instead of `QUERY_ALL_PACKAGES`.
