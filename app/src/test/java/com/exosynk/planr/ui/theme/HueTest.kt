package com.exosynk.planr.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Test

/** A list keeps the colour it was saved with; each look shows its own version of the nearest one it has. */
class HueTest {

    /** What PLANR has offered for lists so far. */
    private val stored = listOf(
        0xFF7C9CFF to Hue.BLUE, 0xFF5BD6A0 to Hue.GREEN, 0xFFFFB86B to Hue.ORANGE, 0xFFFF6B6B to Hue.RED,
        0xFFC792EA to Hue.PURPLE, 0xFF4DD0E1 to Hue.TEAL, 0xFFFFD54F to Hue.YELLOW, 0xFFA6A9B6 to Hue.GREY,
    )

    @Test fun listsKeepTheirColour() {
        assertEquals(stored.map { it.second }, stored.map { hueOf(it.first.toInt()) })
        assertEquals("a new list saves a colour that reads back the same", Hue.entries, Hue.entries.map { hueOf(it.stored) })
    }

    @Test fun xpencsListIsGreen() = assertEquals(Hue.GREEN, hueOf(0xFF3DDC97.toInt()))

    @Test fun coloursFromElsewhereGetTheNearest() {
        assertEquals(Hue.RED, hueOf(0xFFE91E63.toInt()))
        assertEquals(Hue.GREEN, hueOf(0xFF8BC34A.toInt()))
        assertEquals(Hue.TEAL, hueOf(0xFF009688.toInt()))
        assertEquals(Hue.BLUE, hueOf(0xFF000080.toInt()))
    }

    /** Never an invisible dot. */
    @Test fun coloursWithoutAHueAreGrey() {
        listOf(0xFF000000, 0xFFFFFFFF, 0x00000000, 0x00FF0000, 0xFF808080).forEach {
            assertEquals("%08X".format(it), Hue.GREY, hueOf(it.toInt()))
        }
    }

    @Test fun everyColourHasAName() {
        assertEquals(
            listOf("Blue", "Green", "Orange", "Red", "Purple", "Teal", "Yellow", "Grey"), Hue.entries.map { it.title },
        )
        assertEquals(
            listOf("No colour", "Blue", "Green", "Yellow", "Red", "Purple", "Teal", "Grey"), (0..7).map(::noteColourName),
        )
    }

    /** A note from a newer PLANR, or a damaged file. */
    @Test fun aNoteColourThatDoesNotExistIsNone() {
        assertEquals("No colour", noteColourName(-1))
        assertEquals("No colour", noteColourName(8))
        assertEquals(LOOKS.first().noteTint(0), LOOKS.first().noteTint(99))
    }
}
