# Privacy

PLANR is offline by design. **It has no `INTERNET` permission**, so it can't go online itself. What leaves it goes where you send it: a backup to the folder you pick, or what you turn on [through CONECTR](#through-conectr).

## What PLANR stores
Your alarms, reminders, notes, routines and settings. All of it lives in PLANR's private app storage on your phone. No account, no server, no analytics, no ads.

PLANR 0.8 and older also kept app limits, Off-Grid and Focus sessions, points and daily screen-time totals. That part is gone: the update to 0.9 deletes what it had saved.

## Permissions, and why
| Permission | Used for |
|---|---|
| Notifications, exact alarms, full-screen intent, display over other apps | Making alarms and reminders ring on time and fill the screen. |
| Start after a restart, stay awake, vibrate, change the volume, run while ringing | Setting your alarms again after a restart, and ringing them. |
| Ignore battery optimisation (optional) | Keeping battery savers from delaying alarms. |
| Contacts (optional) | Matching "call Parth" to a contact. Read on-device only, and only after you allow it. |
| Calendar (optional) | Showing your phone's calendar events on Today and in the widgets. Read-only, on-device, only after you turn it on. |
| Do Not Disturb access (optional) | Routines that turn Do Not Disturb on or off. |
| ORBTR tags (optional) | Listing the NFC tags you set to tell PLANR in ORBTR, and checking that a tap really happened. Only after you allow it. |
| Run on ORBTR devices (optional) | Routine steps that ORBTR runs on the computer paired with your phone. Only after you allow it. |

PLANR has **no** Accessibility service, usage access, phone or device-admin permission. It doesn't see which apps you use, what is on your screen or who calls you.

## Backups and links
- **Backups** are JSON files written only where you choose: when you save one, or after every change to a folder you picked for auto-backup.
- **Crash reports** are saved on the phone only, and leave it only if you tap **Share reports** in About.
- **Shared text** (Share → PLANR) is parsed on the phone and saved only if you tap Add.
- Links in **About** (source code, exosynk.com) open in your browser. PLANR itself makes no connection.

## Through ORBTR
ORBTR (was NFCC) is ExoSynk's NFC app. It tells PLANR, on your phone only, the ID of a tag you set to tell PLANR when you tap it. For a routine step *On your computer*, PLANR hands that one step (like "open this link") to ORBTR, which sends it over its own encrypted link to the computer you paired with it. PLANR itself still goes nowhere.

## Through CONECTR
CONECTR is a separate app from ExoSynk Labs that does go online. PLANR talks to it only on your phone, only if it is installed, and only for what is turned on in **Settings → Connected apps**:
- **XPENC dues as reminders**: if you turn on *Send dues to PLANR* in XPENC, CONECTR passes XPENC's upcoming dues (a name, an amount and a date for each) to PLANR. PLANR keeps them as reminders and sends nothing back. Turning either switch off removes the open ones.
- **Share with AI through CONECTR** (off by default): PLANR gives CONECTR a copy of your lists, reminders and notes. CONECTR uploads it to your own CONECTR account, where the AI apps you connected there can read it. Turning it off deletes that copy. What an AI app suggests goes in only if you accept it.
- **Planned**: FITNS items in PLANR, on-device only and after your approval. See [docs/exosynk-link.md](docs/exosynk-link.md).

Also published at [planr.exosynk.com/privacy.html](https://planr.exosynk.com/privacy.html).

Questions: open an [issue](https://github.com/PATILYASHH/PLANR/issues).
