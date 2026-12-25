# Security Policy

PLANR is an offline planner that holds your alarms, reminders, notes and routines
on your phone. People trust it with their day, so reports are taken seriously.

## Supported versions

Only the [newest release](https://github.com/PATILYASHH/PLANR/releases)
receives security fixes. From **5 December 2026** that also means the
Google Play and F-Droid builds.

## Reporting a vulnerability

**Please do not open a public issue for security problems.**

Use GitHub's private vulnerability reporting instead:

1. Go to the repository's **Security** tab
2. Click **Report a vulnerability**
3. Describe the issue, steps to reproduce, impact, and your PLANR and Android versions

You should receive a response within a few days. Once fixed, the report will be
credited (unless you prefer otherwise) in the release notes.

## Scope notes

- PLANR has **no server and no `INTERNET` permission**. There is no backend,
  API or cloud component to test.
- In scope:
  - another app using the parts of PLANR that are open to others (the main
    screen, Share, the Quick add tile, the restart receiver) to read data or change it
  - an app that passes for CONECTR, or that PLANR hands data to although it isn't
    signed by ExoSynk Labs
  - reading or changing plans from the lock screen beyond the alarm that is ringing
  - anything that leaks alarms, reminders, notes, contacts or calendar events off the device
  - backup files that could be crafted to crash PLANR or inject unsafe data on restore
- The APKs published on GitHub Releases (and, after launch, Google Play and
  F-Droid) are the only official builds. Verify downloads against
  `SHA256SUMS.txt` attached to each release.
