package com.exosynk.planr.routine

import com.exosynk.planr.phone.PairedDevices.Kind
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.Hue

/** The kinds of conditions, and what each is [about]. */
internal enum class ConditionKind(val about: String, val title: String, val icon: Glyph, val hue: Hue?) {
    TIME("Time", "Time and days", Glyph.SCHEDULE, Hue.BLUE),
    ALARM("Time", "You stop an alarm", Glyph.ALARM, Hue.ORANGE),
    PLACE("Place", "You arrive or leave", Glyph.PLACE, Hue.GREEN),
    DEVICE("Connections", "Bluetooth device", Glyph.BLUETOOTH, Hue.BLUE),
    NETWORK("Connections", "Wi-Fi network", Glyph.WIFI, Hue.PURPLE),
    CHARGER("Phone", "Charging", Glyph.CHARGING, Hue.GREEN),
    TAG("Phone", "You tap an NFC tag", Glyph.NFC, Hue.TEAL),
    HAND("Phone", "You run it", Glyph.TOUCH, null),
}

internal val Trigger.kind: ConditionKind
    get() = when (this) {
        is Trigger.Time -> ConditionKind.TIME
        is Trigger.AlarmDismissed -> ConditionKind.ALARM
        is Trigger.Place -> ConditionKind.PLACE
        is Trigger.Bluetooth -> ConditionKind.DEVICE
        is Trigger.Wifi -> ConditionKind.NETWORK
        is Trigger.Power -> ConditionKind.CHARGER
        is Trigger.TagTapped -> ConditionKind.TAG
        Trigger.Manual, is Trigger.Several -> ConditionKind.HAND
    }

internal val StepKind.hue: Hue
    get() = when (this) {
        StepKind.WIFI, StepKind.JOIN -> Hue.PURPLE
        StepKind.BLUETOOTH, StepKind.DEVICE -> Hue.BLUE
        StepKind.COMPUTER -> Hue.TEAL
        else -> Hue.ORANGE
    }

/** The picture on a routine's card: what starts it, the first if there are several. [kind] says what a paired device is. */
internal fun tile(t: Trigger, kind: (address: String) -> Kind?): Pair<Glyph, Hue?> = when (t) {
    Trigger.Manual -> Glyph.ROUTINE to null
    is Trigger.AlarmDismissed -> Glyph.SUN to Hue.ORANGE
    is Trigger.Time -> if (t.lasts && t.end < t.start && !t.allDay) Glyph.BEDTIME to Hue.PURPLE else Glyph.SCHEDULE to Hue.BLUE
    is Trigger.Place -> if (t.there) placeTile(t.name) else Glyph.LEAVE to Hue.ORANGE
    is Trigger.Bluetooth -> deviceTile(kind(t.address))
    is Trigger.Wifi -> Glyph.WIFI to Hue.PURPLE
    is Trigger.Power -> Glyph.CHARGING to Hue.GREEN
    is Trigger.TagTapped -> Glyph.NFC to Hue.TEAL
    is Trigger.Several -> t.parts.firstOrNull()?.let { tile(it, kind) } ?: (Glyph.ROUTINE to null)
}

internal fun placeTile(name: String): Pair<Glyph, Hue> {
    val words = name.lowercase().split(Regex("\\W+"))
    return when {
        "home" in words -> Glyph.HOME to Hue.GREEN
        "work" in words || "office" in words -> Glyph.WORK to Hue.ORANGE
        else -> Glyph.PLACE to Hue.GREEN
    }
}

internal fun deviceTile(kind: Kind?): Pair<Glyph, Hue> = when (kind) {
    Kind.CAR -> Glyph.CAR to Hue.BLUE
    Kind.HEADPHONES -> Glyph.HEADPHONES to Hue.PURPLE
    Kind.SPEAKER -> Glyph.SPEAKER to Hue.GREEN
    Kind.WATCH -> Glyph.WATCH to Hue.ORANGE
    Kind.OTHER, null -> Glyph.BLUETOOTH to Hue.BLUE
}
