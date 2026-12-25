package com.exosynk.planr.ui

import com.exosynk.planr.ui.theme.Glyph

/** The four tabs at the bottom, in order. */
enum class Tab(val title: String, val icon: Glyph) {
    TODAY("Today", Glyph.TODAY),
    REMINDERS("Reminders", Glyph.REMINDER),
    ALARMS("Alarms", Glyph.ALARM),
    NOTES("Notes", Glyph.NOTE),
}
