<div align="center">

<img src="branding/planr_banner.svg" width="640" alt="PLANR — Plan your day. An ExoSynk Labs app.">

**An app by [ExoSynk Labs](https://github.com/ExoSynkLabs)**

[![Release](https://img.shields.io/github/v/release/PATILYASHH/PLANR?label=release&color=white&labelColor=black)](https://github.com/PATILYASHH/PLANR/releases/latest)
[![CI](https://github.com/PATILYASHH/PLANR/actions/workflows/build.yml/badge.svg)](https://github.com/PATILYASHH/PLANR/actions/workflows/build.yml)
[![License: Apache 2.0](https://img.shields.io/badge/license-Apache%202.0-white?labelColor=black)](LICENSE)
[![Downloads](https://img.shields.io/github/downloads/PATILYASHH/PLANR/total?color=white&labelColor=black)](https://github.com/PATILYASHH/PLANR/releases)
[![Android 11+](https://img.shields.io/badge/Android-11%2B-white?labelColor=black&logo=android&logoColor=white)](#download)
[![Powered by ExoSynk Labs](https://img.shields.io/badge/powered%20by-ExoSynk%20Labs-white?labelColor=black)](https://github.com/ExoSynkLabs)

### The offline day planner for Android.
Reminders, alarms, routines, notes and your phone's calendar on one Today screen.
Free, open source, and without the internet permission.

[**⬇️ Download APK**](https://github.com/PATILYASHH/PLANR/releases/latest) · [🌐 Website](https://planr.exosynk.com) · [📋 All features](docs/FEATURES.md) · [🐛 Report a bug](../../issues/new?template=bug_report.yml) · [✨ Request a feature](../../issues/new?template=feature_request.yml)

<img src="https://img.shields.io/badge/Google%20Play-coming%20soon-white?style=for-the-badge&logo=googleplay&logoColor=white&labelColor=black" alt="Google Play — coming soon" height="36">&nbsp;
<img src="https://img.shields.io/badge/F--Droid-coming%20soon-white?style=for-the-badge&logo=fdroid&logoColor=white&labelColor=black" alt="F-Droid — coming soon" height="36">

<img src="website/app-classic.webp" width="230" alt="Today in the Classic theme: overdue first, then the day in time order">&nbsp;&nbsp;
<img src="website/app-noir.webp" width="230" alt="The same day in the Noir theme">&nbsp;&nbsp;
<img src="website/app-glass.webp" width="230" alt="The same day in the Glass theme">

<sub>The same day in Classic, Noir and Glass</sub>

</div>

> **Your whole day on one screen.** Today shows what's overdue first, then your
> day in time order: reminders, alarms and the events in your phone's calendar.
> Add something the way you'd say it, and PLANR finds the time, the repeat and
> the contact. No `INTERNET` permission — enforced in the manifest, so PLANR
> can't go online by itself.

## New in 0.10

- **Routines that notice more.** They start from a time, an alarm you stop, a Bluetooth device, the charger or an NFC tag, alone or several together, and put everything back when they end.
- **New steps:** Wi-Fi, Bluetooth, joining a network, connecting a speaker or your car, brightness, auto-rotate, and steps on your computer.
- **A page for AI apps:** you choose what they can see, and what may happen without asking you.
- **Coming from 0.8 or older?** Your alarms, reminders, notes and routines stay. Habit (app limits, Focus, screen time, streaks) is gone since 0.9, and updating deletes its history.

[Release notes](release-notes/v0.10.0.md) · [Changelog](CHANGELOG.md)

## Highlights

- 📅 **Today** — overdue first, then all-day items, then your day in time order **with your phone's calendar events**; open any other day from the week or the month
- ✨ **Smart input** — type "*call to Parth at 9 am*" or "*wake me at 6:30 weekdays*"; PLANR finds the time, the repeat and the contact, and adds a one-tap **Call / Message / WhatsApp** button. Speaks Hinglish too: "*kal 9 baje parth ko call karna*"
- 📲 **Share into PLANR** — share or select text in any app ("*Dentist Tue 4pm*") and it becomes a reminder; a **Quick Settings tile** and three **widgets** for one-tap adding
- ✅ **Reminders** — lists, repeats, early and alarm-style alerts, pins, and Undo
- ⏰ **Alarms** — groups with one switch, skip next, a quiet start, vibration patterns, snooze rules, sums to stop it, today's plan afterwards; wakes the screen and fills it
- 🔁 **Routines** — *when* something is true (a time, an alarm you stop, your car's Bluetooth, the charger, an NFC tag, or several of them), *then* do several things: Do Not Disturb, volume, brightness, Wi-Fi, Bluetooth, connect a speaker, open an app and more. When it ends, it **puts everything back**. PLANR tells you what happens by itself and what takes one tap from you
- 📝 **Notes** — text and checklists, colours, pins, archive, and reminders linked to a note
- 🎨 **Three themes** — **Classic** and **Noir**, each light and dark, and **Glass**
- ♿ **Easy to use for everyone** — readable colours, large touch areas, names for screen readers, text as large as you set it on your phone, and nothing that works only with a swipe
- 🔗 **Connected apps** — XPENC's bills and dues as reminders, and suggestions from the AI app you use, through CONECTR. You choose what it can see; a suggestion goes in when you accept it, unless you allow that kind without asking
- 💾 **Backup** — one file, or a folder that PLANR saves to after every change

Full feature list: [docs/FEATURES.md](docs/FEATURES.md) · [CHANGELOG.md](CHANGELOG.md) · [ROADMAP.md](ROADMAP.md)

## Download

**Google Play** — *coming soon*. The easiest install, with automatic updates.

**F-Droid** — *coming soon*. Auto-updates too, and the app is built **from this source** by F-Droid itself.

**Available now:** grab an APK from [Releases](https://github.com/PATILYASHH/PLANR/releases/latest) — one APK for every phone on Android 11+. Every release ships `SHA256SUMS.txt`.

> Switching source (Google Play ↔ F-Droid ↔ direct APK)? Each is signed differently, so Android won't update across them — **Settings → Backup & sync → Save a backup file**, uninstall, reinstall, restore. GitHub APKs from before the official release need the same once.

**First run:** four short steps: pick a theme, allow what you want to use, and try it. **Settings → Notifications** shows what your alarms still need, and rings a test alarm.

## Privacy

Everything lives in the app's private on-device database. No `INTERNET` permission, no location permission, no accounts, no analytics, and no Accessibility service or usage access: PLANR doesn't see where you are or what else you do on your phone. [PRIVACY.md](PRIVACY.md) · [SECURITY.md](SECURITY.md)

## Part of the ExoSynk family

PLANR is made by **[ExoSynk Labs](https://exosynk.com/exosynk-labs)**, together with a family of offline-first apps that work on their own and help each other when you want them to:

| App | What it does | With PLANR |
|---|---|---|
| **[XPENC](https://github.com/PATILYASHH/XPENC)** | Your money: accounts, budgets, dues | Bills and card dues show up as reminders |
| **[FITNS](https://github.com/PATILYASHH/FITNS)** | Your fitness: workouts, food, water, steps | Workouts in your day are [planned](docs/exosynk-link.md) |
| **[CONECTR](https://github.com/PATILYASHH/CONECTR)** | Goes online so that the others don't have to | Backs PLANR up, brings XPENC's dues, and lets the AI app you use suggest reminders and notes |
| **[ORBTR](https://github.com/PATILYASHH/ORBTR)** | NFC tags, and your phone connected to your computers | A tag tap starts a routine, and a routine can run a step on your computer |

Nothing is shared unless you turn it on, and an AI app only suggests: you decide per kind whether PLANR asks you first. Deleting always asks.

**[🌐 exosynk.com](https://exosynk.com)** · **[More from ExoSynk Labs](https://exosynk.com/exosynk-labs)**

## Contributing

Contributions are welcome — bug reports, ideas, translations and pull requests.

📖 [CONTRIBUTING.md](CONTRIBUTING.md) (setup & PR checklist) · 🤝 [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md) · 🛠️ [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) (build, release, architecture)

## Sponsor

PLANR is free, open source, and has no ads, trackers or paid tier. Sponsoring helps ExoSynk Labs keep it that way.

[![Sponsor PLANR](https://img.shields.io/badge/♥%20Sponsor-PATILYASHH-ea4aaa?style=for-the-badge&logo=githubsponsors&logoColor=white&labelColor=black)](https://github.com/sponsors/PATILYASHH)

Can't sponsor? A ⭐, a bug report, or an idea helps just as much.

---

<div align="center">

**[Apache 2.0](LICENSE) © 2026 ExoSynk Labs** — built by Yash Patil · GitHub [@PATILYASHH](https://github.com/PATILYASHH) · LinkedIn [in/patilyasshh](https://www.linkedin.com/in/patilyasshh/)

Powered by **[ExoSynk Labs](https://github.com/ExoSynkLabs)** · [exosynk.com](https://exosynk.com) · [More from us](https://exosynk.com/exosynk-labs)

<a href="mailto:feedback.yashpatil@gmail.com?subject=PLANR%20feedback"><img src="https://cdn.simpleicons.org/gmail/D14836" width="26" height="26" alt="Email"></a>&nbsp;&nbsp;
<a href="https://exosynk.com/exosynk-labs"><img src="https://cdn.simpleicons.org/googlechrome/4285F4" width="26" height="26" alt="ExoSynk Labs"></a>

<sub>If PLANR keeps your days on track, a ⭐ keeps the project alive.</sub>

</div>
