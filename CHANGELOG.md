# Changelog

All notable changes to PLANR. Full notes for each release are in [release-notes/](release-notes/) and on the [Releases](https://github.com/PATILYASHH/PLANR/releases) page.

## 0.8.2 (2026-12-24)
- AI suggestions from CONECTR go in once, even if CONECTR missed your answer; missed answers are sent again when PLANR opens, and a suggestion PLANR can't save is reported as failed.

## 0.8.1 (2026-12-23)
- Accept AI suggestions straight from CONECTR's notification; a tap on it opens them in Settings → Connected apps.

## 0.8.0 (2026-12-23)
- **Share with AI through CONECTR** (Settings → Connected apps, off by default): AI apps you connect to CONECTR can read your lists, reminders and notes and suggest new ones. Nothing goes in until you accept it.

## 0.7.1 (2026-12-23)
- XPENC dues now include loan EMIs: Auto-pay into a loan reads "Home loan EMI", a loan with no Auto rule gets "Pay Car loan EMI" monthly; goal auto-saves read "Save for Trip".
- XPENC dues as reminders is on by default (off still sticks).
- Cloud backup through CONECTR (Drive, ExoCloud, GitHub); a pulled backup comes in by itself when nothing would be lost, and PLANR asks otherwise.

## 0.7.0 (2026-11-30)
- First build signed with the permanent ExoSynk Labs key (0.6.0 never shipped; its changes are in this release). From 0.5.x: export a backup, uninstall, install, restore.
- **XPENC dues as reminders, through CONECTR.** Settings → Connected apps: bills, subscriptions, card bills and money lent or borrowed in XPENC show up in an "XPENC" reminder list and keep themselves up to date. CONECTR passes them across on the phone; PLANR still has no internet permission.
- Settings is now a menu of modules (Appearance, Focus & limits, Wellbeing, Data & sync), each its own page, with "More from us".
- About rebuilt: version you can tap to copy, developer and project links, where to get updates, Powered by ExoSynk Labs.

## Official release: 5 December 2026
- PLANR launches on **Google Play** and **F-Droid**, signed with the permanent ExoSynk Labs key.

## 0.6.0 (2026-11-15)
- Share into PLANR (share sheet and text-selection menu) with smart parsing.
- Phone calendar events on Today (read-only, on-device).
- Light theme, Material You colours and an Appearance setting.
- Search across reminders, notes, alarms and routines.
- Quick Settings tiles (Focus, Quick add, Off-Grid) and Today / Quick add widgets.
- Daily auto-backup to a chosen folder (keeps 7), named like XPENC's for CONECTR.
- Hinglish smart input ("kal 9 baje parth ko call karna").
- First-run walkthrough; on-device crash reports with Share in About.
- Sync folder: saves after every change and offers another phone's newer data (Use it here / Keep this phone's).
- Swipe reminders with Undo, swipeable calendar, screen fades, empty states, haptics; widgets follow every change.

## 0.5.3 (folded into 0.6.0)
- Off-Grid: true full-screen lock; navigation and status bars can't be used to leave it.
- Off-Grid: incoming calls always come through, full screen with phone access allowed.
- Repeating reminders keep alerting when one is missed.
- Releases are signed with the permanent ExoSynk Labs key (see docs/SIGNING.md).

## 0.5.2 (2026-11-14)
- Official release date (5 December 2026) shown in **About PLANR**.
- GitHub releases are full releases now, so "latest" links always work.
- New README, Code of Conduct, Security and Privacy policies, issue forms and docs.

## 0.5.1 (2026-11-10)
- PLANR is **open source** under the Apache License 2.0 (LICENSE, NOTICE, CONTRIBUTING).
- **About PLANR**: version, source, license, privacy, credits, and *More from us* (FITNS, XPENC, CONECTR → exosynk.com/exosynk-labs).

## 0.5.0 (2026-11-10)
- **Full-screen alarms**: wake the screen and fill it; Alarm setup checklist; 10-second test alarm; new ring screen with swipe to dismiss/snooze.
- **Smart input**: "call to Parth at 9 am", "wake me at 6:30 weekdays", "note: …", with contact matching and Call/Message/WhatsApp buttons.
- **Today** tab: week/month calendar of reminders, notes and alarms, plus a day agenda and quick actions.

## 0.4.0 (2026-11-10)
- Five modules in one app: **Habit, Alarm, Reminders, Notes, Routines**.
- Alarm groups, snooze rules, vibration patterns, read-aloud, math dismiss, morning brief.
- Reminders with categories, repeats, early and alarm-style alerts; notes and checklists; if-then routines with undo.
- Includes the unreleased 0.3 work: Mindful Gateway, open limits, emergency passes, Lockdown, Wind Down, Eye Care, Insights, XP, widget, backup & restore, real database migrations.

## 0.2.0 (2026-11-10)
- First public preview: Off-Grid Mode, scheduled Off-Grid (Bedtime), Focus (Pomodoro), Shields, Schedules, dashboard and uninstall protection.
