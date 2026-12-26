package com.exosynk.planr.ui

import com.exosynk.planr.ui.theme.Glyph

/** The four tabs at the bottom, in order. */
enum class Tab(val title: String, val icon: Glyph) {
    TODAY("Today", Glyph.TODAY),
    REMINDERS("Reminders", Glyph.REMINDER),
    ALARMS("Alarms", Glyph.ALARM),
    NOTES("Notes", Glyph.NOTE),
}

/**
 * Where to go when something outside PLANR's own screens opens it.
 *
 * @param page opens on top of the tab, see [Pages].
 * @param routines the Alarms tab shows its other half.
 * @param suggestions shows what an AI app suggested.
 */
data class Destination(val tab: Tab = Tab.TODAY, val page: String? = null, val routines: Boolean = false, val suggestions: Boolean = false)

/**
 * What a widget, tile, notification or CONECTR asks for: one of these, or one thing, "alarm:3". Shortcuts
 * that people placed for parts PLANR no longer has open Today.
 */
fun destinationFor(open: String?): Destination = when (open) {
    MainActivity.OPEN_NEW_REMINDER -> Destination(page = "reminder:0")
    MainActivity.OPEN_NEW_ALARM -> Destination(page = "alarm:0")
    MainActivity.OPEN_NEW_NOTE -> Destination(page = "note:0")
    MainActivity.OPEN_NEW_ROUTINE -> Destination(Tab.ALARMS, page = "routine:0", routines = true)
    MainActivity.OPEN_SEARCH -> Destination(page = "search")
    MainActivity.OPEN_REMINDERS -> Destination(Tab.REMINDERS)
    MainActivity.OPEN_ALARM -> Destination(Tab.ALARMS)
    MainActivity.OPEN_ROUTINES -> Destination(Tab.ALARMS, routines = true)
    MainActivity.OPEN_NOTES -> Destination(Tab.NOTES)
    MainActivity.OPEN_AI -> Destination(suggestions = true)
    else -> if (open?.substringAfter(':', "")?.toLongOrNull() == null) Destination() else when (open.substringBefore(':')) {
        "reminder" -> Destination(Tab.REMINDERS, page = open)
        "alarm" -> Destination(Tab.ALARMS, page = open)
        "routine" -> Destination(Tab.ALARMS, page = open, routines = true)
        "note" -> Destination(Tab.NOTES, page = open)
        else -> Destination()
    }
}
