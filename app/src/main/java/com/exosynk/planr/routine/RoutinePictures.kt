package com.exosynk.planr.routine

import com.exosynk.planr.phone.PairedDevices.Kind
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.Hue

/** The picture on a routine's card: what starts it, the first if there are several. [kind] says what a paired device is. */
internal fun tile(t: Trigger, kind: (address: String) -> Kind?): Pair<Glyph, Hue?> = when (t) {
    Trigger.Manual -> Glyph.ROUTINE to null
    is Trigger.AlarmDismissed -> Glyph.SUN to Hue.ORANGE
    is Trigger.Time -> if (t.lasts && t.end < t.start && !t.allDay) Glyph.BEDTIME to Hue.PURPLE else Glyph.SCHEDULE to Hue.BLUE
    is Trigger.Place -> if (t.there) placeTile(t.name) else Glyph.LEAVE to Hue.ORANGE
    is Trigger.Bluetooth -> deviceTile(kind(t.address))
    is Trigger.Wifi -> Glyph.WIFI to Hue.PURPLE
    is Trigger.Power -> Glyph.CHARGING to Hue.GREEN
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
