<div align="center">

<img src="branding/planr_banner.svg" width="640" alt="PLANR — Plan your day.">

[![Release](https://img.shields.io/github/v/release/PATILYASHH/PLANR?label=release&color=white&labelColor=black)](https://github.com/PATILYASHH/PLANR/releases/latest)
[![CI](https://github.com/PATILYASHH/PLANR/actions/workflows/build.yml/badge.svg)](https://github.com/PATILYASHH/PLANR/actions/workflows/build.yml)
[![License: Apache 2.0](https://img.shields.io/badge/license-Apache%202.0-white?labelColor=black)](LICENSE)
[![Downloads](https://img.shields.io/github/downloads/PATILYASHH/PLANR/total?color=white&labelColor=black)](https://github.com/PATILYASHH/PLANR/releases)
[![Official release](https://img.shields.io/badge/official%20release-5%20Dec%202026-white?labelColor=black)](#download)
[![Powered by ExoSynk Labs](https://img.shields.io/badge/powered%20by-ExoSynk%20Labs-white?labelColor=black)](https://github.com/ExoSynkLabs)

### Offline-first day planner for Android.
Reminders, alarms, notes and routines — all on-device. Nothing is ever uploaded.

<img src="https://img.shields.io/badge/Google%20Play-coming%20soon-white?style=for-the-badge&logo=googleplay&logoColor=white&labelColor=black" alt="Google Play — coming soon" height="36">&nbsp;
<img src="https://img.shields.io/badge/F--Droid-coming%20soon-white?style=for-the-badge&logo=fdroid&logoColor=white&labelColor=black" alt="F-Droid — coming soon" height="36">

**🚀 Official release: 5 December 2026** — Google Play & F-Droid coming soon. APKs available now.

[🌐 Website](https://planr.exosynk.com) · [⬇️ Download APK](https://github.com/PATILYASHH/PLANR/releases/latest) · [🐛 Report a bug](../../issues/new?template=bug_report.yml) · [✨ Request a feature](../../issues/new?template=feature_request.yml)

<a href="mailto:feedback.yashpatil@gmail.com?subject=PLANR%20feedback"><img src="https://cdn.simpleicons.org/gmail/D14836" width="30" height="30" alt="Email"></a>&nbsp;&nbsp;
<a href="https://github.com/PATILYASHH/PLANR/discussions"><img src="https://cdn.simpleicons.org/github/181717" width="30" height="30" alt="GitHub Discussions"></a>&nbsp;&nbsp;
<a href="https://exosynk.com/exosynk-labs"><img src="https://cdn.simpleicons.org/googlechrome/4285F4" width="30" height="30" alt="ExoSynk Labs"></a>

</div>

> **Your whole day on one screen.** Today shows what's overdue first, then your
> day in time order: reminders, alarms and the events in your phone's calendar.
> Add something the way you'd say it, and PLANR finds the time, the repeat and
> the contact. No `INTERNET` permission — enforced in the manifest, so PLANR
> has no way to send your day anywhere.
> Every feature, module by module: [docs/FEATURES.md](docs/FEATURES.md).

## Highlights

- 📅 **Today** — overdue first, then all-day items, then your day in time order **with your phone's calendar events**; open any other day from the week or the month
- ✨ **Smart input** — type "*call to Parth at 9 am*" or "*wake me at 6:30 weekdays*"; PLANR finds the time, the repeat and the contact, and adds a one-tap **Call / Message / WhatsApp** button. Speaks Hinglish too: "*kal 9 baje parth ko call karna*"
- 📲 **Share into PLANR** — share or select text in any app ("*Dentist Tue 4pm*") and it becomes a reminder; a **Quick Settings tile** and three **widgets** for one-tap adding
- ✅ **Reminders** — lists, repeats, early and alarm-style alerts, pins, and Undo
- ⏰ **Alarms** — groups with one switch, skip next, a quiet start, vibration patterns, snooze rules, sums to stop it, today's plan afterwards; wakes the screen and fills it
- 🔁 **Routines** — at a set time, when you stop an alarm, or with a tap: Do Not Disturb, sound mode, volume, alarm groups, a message, an app. A routine with an end **puts things back**
- 📝 **Notes** — text and checklists, colours, pins, archive, and reminders linked to a note
- 🎨 **Three themes** — **Classic** and **Noir**, each light and dark, and **Glass**
- ♿ **Easy to use for everyone** — readable colours, large touch areas, names for screen readers, text as large as you set it on your phone, and nothing that works only with a swipe
- 🔗 **Connected apps** — XPENC's bills and dues as reminders, and suggestions from the AI app you use, through CONECTR. Nothing goes in until you accept it
- 💾 **Backup** — one file, or a folder that PLANR saves to after every change

Full feature list: [docs/FEATURES.md](docs/FEATURES.md) · [CHANGELOG.md](CHANGELOG.md) · [ROADMAP.md](ROADMAP.md)

## Download

**Google Play** — *coming soon*. The easiest install, with automatic updates.

**F-Droid** — *coming soon*. Auto-updates too, and the app is built **from this source** by F-Droid itself.

**Available now:** grab an APK from [Releases](https://github.com/PATILYASHH/PLANR/releases/latest) — one APK for every phone on Android 11+. Every release ships `SHA256SUMS.txt`.

> Switching source (Google Play ↔ F-Droid ↔ direct APK)? Each is signed differently, so Android won't update across them — **Settings → Backup & sync → Save a backup file**, uninstall, reinstall, restore. GitHub APKs from before the official release need the same once.

**First run:** four short steps: pick a theme, allow what you want to use, and try it. **Settings → Notifications** shows what your alarms still need, and rings a test alarm.

**Coming from 0.8 or older?** Habit (app limits, Focus, Off-Grid, screen time, streaks) is gone from 0.9, and updating deletes its history. Your alarms, reminders, notes and routines stay. See the [changelog](CHANGELOG.md).

## Privacy

Everything lives in the app's private on-device database. No `INTERNET` permission, no accounts, no analytics, and no Accessibility service or usage access: PLANR doesn't see what else you do on your phone. [PRIVACY.md](PRIVACY.md) · [SECURITY.md](SECURITY.md)

## ExoSynk family — XPENC, FITNS & CONECTR

PLANR is part of an offline-first family. **[XPENC](https://github.com/PATILYASHH/XPENC)** tracks your money, **[FITNS](https://github.com/PATILYASHH/FITNS)** your fitness, and **CONECTR** is the optional companion that backs your data up to a **private repo in your own GitHub account**.

XPENC's card dues and bills show up in PLANR as reminders. **Coming next:** FITNS workout schedules in PLANR's calendar and alarms — on-device, with your approval ([plan](docs/exosynk-link.md)).

**[⬇️ Get the family](https://exosynk.com/exosynk-labs)**

## Contributing

Contributions are welcome — bug reports, ideas, translations and pull requests.

📖 [CONTRIBUTING.md](CONTRIBUTING.md) (setup & PR checklist) · 🤝 [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md) · 🛠️ [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) (build, release, architecture)

## Sponsor

PLANR is free, open source, and has no ads, trackers or paid tier.

[![Sponsor PLANR](https://img.shields.io/badge/♥%20Sponsor-PATILYASHH-ea4aaa?style=for-the-badge&logo=githubsponsors&logoColor=white&labelColor=black)](https://github.com/sponsors/PATILYASHH)

Can't sponsor? A ⭐, a bug report, or an idea helps just as much.

---

<div align="center">

**[Apache 2.0](LICENSE) © 2026 ExoSynk Labs** — built by Yash Patil · GitHub [@PATILYASHH](https://github.com/PATILYASHH) · LinkedIn [in/patilyasshh](https://www.linkedin.com/in/patilyasshh/)

Powered by **[ExoSynk Labs](https://github.com/ExoSynkLabs)** · [exosynk.com](https://exosynk.com) · [More from us](https://exosynk.com/exosynk-labs)

<sub>If PLANR keeps your days on track, a ⭐ keeps the project alive.</sub>

</div>
