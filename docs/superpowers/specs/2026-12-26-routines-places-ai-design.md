# PLANR: bigger routines, places, and more for AI apps

Status: approved on 26 December 2026, as previewed in twelve screens in Classic,
Noir and Glass. The approval covered all four parts (routines, AI apps, places,
PLANR Switches) and pushing the code; publishing a release and putting CONECTR's
server part online each need their own yes. Points marked **My call** were
settled while writing this up.

## Intent

Three things, in the words of the request: AI apps should be able to "set
routines, alarms and access all features of the app"; routines should "turn
settings like Wi-Fi and Bluetooth on and off, connect to any specific Wi-Fi or
Bluetooth device, and add conditions accordingly", set up in "a proper way",
with Samsung's Modes and Routines as the example; and routines should start at a
place, for which people install CONECTR and ExoMaps.

Today a routine has one trigger (a time, an alarm, or by hand) and seven kinds
of steps. AI apps can only add a reminder or a note, tick or change a reminder.

## Goals

1. A routine has one or more conditions, joined by **All of these** or **Any of
   these**: time and days, an alarm you stop, a place, a Bluetooth device, a
   Wi-Fi network, charging, or its button.
2. New steps: Wi-Fi on or off, join a network, Bluetooth on or off, connect a
   device, brightness, auto-rotate.
3. When a routine ends, it puts back what it changed. While it runs, it says so
   and can be stopped.
4. PLANR says how each switch happens, **by itself** or with **one tap from
   you**, before and after it is set up.
5. AI apps can suggest everything PLANR can do. The person decides, per kind,
   whether to be asked first, and what AI apps can see.

## Not goals

- Opening the internet or the location permission for PLANR.
- Flight mode, mobile data, hotspot: no app may switch these on today's Android.
- A routine starting when an app is opened (it needs the Accessibility service).
- Publishing PLANR Switches on Google Play.
- Changing XPENC or FITNS.

## This would be a failure even if it "works"

- A routine that leaves the phone changed: silent, dark, or on the wrong Wi-Fi.
- "By itself" written where Android needs a tap, or the other way round.
- An AI app, or a page it has read, changing or deleting something the person
  didn't allow.
- PLANR, CONECTR's server or an AI app learning where someone is.
- An older PLANR on another phone losing its routines because of a new backup.

## Constraints

- Everything the last design fixed still holds: Android 11 and later, no new
  runtime libraries, no internet permission ever, real migrations, the class
  names other things point at, the names CONECTR's help sends people to, targets
  of 48 dp, text at 4.5:1, every control named, nothing only by colour or swipe.
- PLANR isn't kept running in the background. It is woken by exact alarms, by
  Bluetooth connections, by jobs, and by CONECTR.
- Routines, backups and settings of 0.9.0 keep working unchanged.

## Approaches

**Switching Wi-Fi and Bluetooth.** Since Android 10 (Wi-Fi) and 13 (Bluetooth),
apps built for today's Android may not do it. Tried on an Android 16 phone:

| | What it means | Trade-off |
|---|---|---|
| **One tap from you** (picked for everyone) | A notification; tapping it opens Android's own switch | Works on every phone, but not while you sleep |
| **PLANR Switches** (picked, optional) | A tiny second app built the old way, which may still switch | By itself, but Google Play doesn't take such apps and Android shows a warning when it is installed |
| Shizuku | A developer tool that lends its rights | By itself, but set up again after each restart, with a computer or developer settings |

**Places.**

| | What it means | Trade-off |
|---|---|---|
| **ExoMaps notices, CONECTR carries** (picked by the user) | PLANR hears "arrived at Home" and nothing else | Two more apps to install; PLANR stays without location |
| PLANR watches by itself | Location permission, always, in PLANR | One app less, but the planner knows where you are |

**AI apps.** Suggestions only, as now, is safest but asks for every small thing;
full control needs no asking but trusts every page an AI app reads. Picked:
suggestions by default, and per kind the choice to let it happen without asking,
except deleting.

## Routines: when

### The conditions

| Condition | It is true | Kind |
|---|---|---|
| Time and days | from 18:00 to 23:00, or all day, on the days you pick | lasts |
| Time and days, without an end | at 22:00 | a moment |
| You stop an alarm | when you stop any alarm, or one you choose | a moment |
| You arrive or leave | while you are at a place, or away from it | lasts |
| Bluetooth device | while it is connected, or not | lasts |
| Wi-Fi network | while you are on it, or not | lasts |
| Charging | while the charger is in, or not | lasts |
| You run it | only with its button | stands alone |

- **My call:** "all day" is new. "You arrive at Work, Mon to Fri" needs days
  without hours.
- "You run it" can't be joined with another condition: adding one replaces it.

### How several work together

- **All of these**, only conditions that last: the routine runs while all of them
  are true, and ends when one isn't.
- **All of these**, with one moment: the steps run once at that moment, if the
  others are true then. Nothing ends, so nothing is put back.
- **All of these**, with two moments: they never meet. The form says so and
  doesn't save: "Two moments can't happen together. Choose Any of these, or give
  the time an end."
- **Any of these**: each moment runs the steps once; the routine runs while any
  condition that lasts is true. A moment while it is already running does the
  steps again and changes nothing about what is put back at the end.
- What PLANR hasn't heard (which place you're at, which network you're on) counts
  as neither there nor away, so it starts nothing.

### When it starts

- "You arrive", "connects", "plugged in" and a time window start at once if they
  are already true when you save or switch the routine on, as time windows do
  today.
- **My call:** "you leave", "disconnects" and "unplugged" wait until you have been
  there, connected or plugged in once. Saving "Leaving home" while out should not
  switch the Wi-Fi off.

### While it runs, and when it ends

- The card says **Running since 18:12**. Its buttons are **Stop** and **Edit**.
- **Stop** ends it, puts everything back, and it stays off until its conditions
  have been false once.
- When it ends, everything it changed goes back to how it was, unless **Put
  everything back** is off. One-tap things ask for one more tap, and only if they
  are still as the routine left them.
- **My call:** when two running routines changed the same thing, the one that
  started later keeps it. The first one's "how it was" is handed on, and goes back
  when the later one ends.
- **Run now** does the steps once, as today, and nothing is put back.

## Routines: then

| Step | How it happens | At the end |
|---|---|---|
| Wi-Fi on or off | One tap, or by itself with PLANR Switches | One tap, or by itself |
| Join a Wi-Fi network | By itself, once you allowed it | Leaves it, if you want |
| Bluetooth on or off | One tap (by itself on Android 11 and 12), or by itself with PLANR Switches | the same |
| Connect a Bluetooth device | By itself, if Bluetooth is on | Disconnects it, if the routine connected it |
| Do Not Disturb, sound mode, media volume, alarm group | By itself, as today | By itself |
| Brightness, auto-rotate | By itself, once you allowed it | By itself |
| Show today's plan, show a message, open an app | As today | Nothing |

- **One tap** is a notification titled with the routine's name: "Tap to turn Wi-Fi
  on". It opens Android's own switch. If the phone is already as wanted, nothing is
  asked. When the routine ends first, the notification goes away.
- **My call:** if a routine should connect a device while Bluetooth is off, the
  same kind of notification asks for Bluetooth, and connects the device after it.
- **My call:** a routine that turns Do Not Disturb on speaks without a sound, but
  gets past it: "Tap to turn Wi-Fi off", or that the speaker didn't connect. Plain
  Android shows other messages nowhere while Do Not Disturb is on, not even in its
  list (seen on Android 11). Everything else PLANR says still respects it.
- **Bluetooth takes its time.** PLANR waits up to 20 seconds until it is on before
  it asks for a tap; on a slow phone it took more than 6.
- **Join a network** gives Android a network suggestion (WPA2, WPA3 or open).
  Android asks once whether PLANR may suggest networks. A phone that knows a
  better Wi-Fi nearby may stay on that; the page says so.
- **The Wi-Fi password** is kept on the phone, apart from the routine: not in
  backups, not in what AI apps see. After a restore the step asks for it again.
- **Connecting a device** works for things that play sound (speakers, headphones,
  cars), so the step offers only those. Android has no official way for apps to do
  it; PLANR uses the one Android's own code allows today and says so when it fails.
- **Brightness** follows the phone's own slider: 40% is where the slider shows 40%.
  Automatic brightness is off meanwhile and comes back at the end.

## Routines: the screens

The preview decides how they look. What it doesn't show:

- **Cards:** a strip appears on the card when something is missing, the first thing
  only: "Needs ExoMaps first" with **Set up**. The form shows all of them.
- **The form:** conditions and steps are rows with an ✕. Tapping a row changes it.
  **All of these | Any of these** shows from two conditions on. **When it ends**
  shows only for routines that can end. Save is off until there is a name, a
  complete condition and a step, and says what is missing.
- **Ready-made ones** open the filled-in form. What only you know (which place,
  which device) says "Choose the place", and must be chosen before saving.
  **My call:** Good morning and Pack for tomorrow stay beside the four new ones, and
  an empty Routines tab shows them all, so that a first routine is one tap away.
- **Set up places** has three steps, each ticked when done: CONECTR, ExoMaps, and
  the yes in ExoMaps. "What PLANR gets to know" shows an example of the news.
- **My call:** the places list shows only names. The preview had addresses under
  them, which PLANR doesn't get to know.
- **Permissions** are asked where they are needed: Nearby devices when picking a
  device, Modify system settings for brightness and auto-rotate, notifications for
  one-tap steps.

## Places and Wi-Fi names, across three apps

ExoMaps knows the places and has the location permission. CONECTR sits between the
apps, on the phone. PLANR keeps the routines.

```
ExoMaps ── names of places ──────────────▶ CONECTR ──▶ PLANR's list to pick from
ExoMaps ◀─ which places and networks count ─ CONECTR ◀── PLANR's routines
ExoMaps ── "at Home since 18:12" ────────▶ CONECTR ──▶ wakes PLANR, which reads it
```

- Nothing happens until you say yes in ExoMaps to **Tell PLANR when I arrive or
  leave**. Turning it off removes the names and the news from CONECTR and PLANR.
- The news has the place's id and name, whether you're there, and since when. No
  coordinates, no address, no accuracy. It is never uploaded, and AI apps get the
  names only if you allow **Names of places, networks and devices**.
- A network's name needs the location permission on Android, so ExoMaps passes on
  whether you're on one of the networks your routines ask for, and no other name.
- **My call:** CONECTR only knocks. PLANR's door for it takes no data: PLANR is
  woken and reads the news from CONECTR, as it already reads dues and backups.
  Another app that knocks learns nothing and changes nothing.
- If ExoMaps isn't watching (closed by the phone, or a new routine it hasn't heard
  of), the card says "Open ExoMaps once" instead of staying silent.
- ExoMaps isn't published yet. Until it is, "Get ExoMaps" says so instead of
  leading nowhere.

## AI apps

A page of its own, opened from **Settings → Connected apps → Share with AI through
CONECTR**, which keeps its name.

- **Let AI apps use PLANR**: the switch that is there today.
- **What they may change:** Reminders, Alarms, Routines, Notes. Each is **Ask me
  first** until you choose **Without asking**. Deleting always asks. **My call:** so
  does a suggested routine with a step on a computer, new or changed: it reaches
  beyond this phone.
- **What they can see:** Reminders and notes; Alarms and routines; Names of places,
  networks and devices. **My call:** for people who shared before this version,
  Alarms and routines starts off, since they never agreed to it. For new ones it is
  on. Names are off for everyone. They cover NFC tags too, and what a routine opens
  on a computer.
- Something done without asking shows a notification that says what changed. Tapping
  it opens the thing.

### What they can suggest

| Kind | Actions |
|---|---|
| Reminders | add, change, tick, untick, delete; add, change or delete a list |
| Alarms | add, change, on, off, skip the next ring, delete; add, change, switch or delete a group |
| Routines | add, change, on, off, run now, stop, delete |
| Notes | add, change, add to the end, pin, archive, delete |
| Look | theme, light or dark |

- **My call:** the look has no switch of its own and always asks.
- A suggestion says what it does in the words the app uses elsewhere: "Wake up:
  07:00 becomes 06:30, Mon to Fri". Something that can't be done says why, and can
  only be rejected.
- An AI app may name a place, a device or a network it can't see ("when I get
  home"). PLANR looks the name up on the phone. If it isn't there, the suggestion
  says so.
- A suggested "join a network" never carries a password. The step then asks you for
  it.
- PLANR checks everything again itself: lengths, times, ids, kinds. What the server
  checked doesn't count.
- The tools for AI apps live on CONECTR's server and grow to match. Reading: alarms,
  routines, and what a routine can use on this phone. Changing: suggestions only.

## PLANR Switches

- Its own small app, `com.exosynk.planr.switches`, made in this repository and
  attached to PLANR's releases. One screen says what it is for, whether it works, and
  how to remove it.
- It is built for Android 9's rules, which is what lets it switch Wi-Fi and
  Bluetooth. It has no internet permission and does nothing by itself.
- It obeys only an app signed with the same key as itself, and PLANR trusts only a
  helper signed with its own key.
- When it is missing, "By itself" can't be chosen. When it was removed later, the
  step falls back to one tap and the card says so.

## Data and backups

- Several conditions, new conditions and new steps live in the same two JSON columns
  as today; no database change. A routine with one old condition is written exactly
  as before.
- **My call:** a backup is written as version 4 only if a routine in it uses
  something new, so phones on 0.9.0 still read all others. An older PLANR refuses a
  version 4 file by saying it is from a newer PLANR, and loses nothing.
- What a running routine remembers, Wi-Fi passwords, the last news about places, and
  the choices on the AI page stay on the phone.

## New permissions

| Permission | For |
|---|---|
| Nearby devices (`BLUETOOTH_CONNECT`, asked) | seeing paired devices, hearing them connect |
| `ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE` | knowing whether Wi-Fi is on; suggesting a network |
| `WRITE_SETTINGS` (allowed in settings) | brightness, auto-rotate |

Not internet, not location. A test keeps it that way.

## Testing

- Written first, for the logic: conditions alone and together, starting, waiting,
  stopping, overlapping, putting back, words, backups old and new, every AI action
  including broken and hostile ones.
- Screens drawn in all five looks and at double text size, with the test that every
  control has a name and a 48 dp target.
- On the Android 16 test phone: one-tap switches, joining a network, brightness,
  charging noticed with PLANR closed, a routine woken by CONECTR.
- CONECTR's server tools with their own tests; ExoMaps' watching with its own.
- Not possible here: a real speaker or car, real walking in and out of a place, and
  other makers' versions of Android.

## Left to the builder

File layout, names, how charging is noticed cheaply, exact wording of small
messages, and the shape of what CONECTR's server and the apps pass to each other.
The preview wins on looks; this document wins on behaviour.
