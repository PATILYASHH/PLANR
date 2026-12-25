package com.exosynk.planr.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.exosynk.planr.data.ThemeMode
import com.exosynk.planr.data.ThemeStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every pair of colours that carries meaning can be told apart, in all five looks (WCAG 2.2, level AA). */
class LookTest {

    private fun contrast(a: Color, b: Color): Float {
        val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
        return (light + 0.05f) / (dark + 0.05f)
    }

    /** What the eye sees where [this] lies on the page. */
    private fun Color.on(page: Color) = compositeOver(page)

    /** Everything text can stand on. */
    private fun Look.surfaces() = mapOf(
        "page" to bg, "card" to card.on(bg), "card's foot" to cardFoot.on(bg), "sheet" to sheet.on(bg),
        "card in a sheet" to sheetCard.on(sheet.on(bg)),
    )

    private val problems = mutableListOf<String>()

    private fun Look.check(what: String, color: Color, on: Color, atLeast: Float) {
        val c = contrast(color.on(on), on)
        if (c < atLeast) problems += "%s: %s is %.2f:1, needs %.1f:1".format(id, what, c, atLeast)
    }

    private fun report() = assertEquals("", problems.joinToString("\n"))

    @Test fun textCanBeRead() {
        LOOKS.forEach { l ->
            l.surfaces().forEach { (place, on) ->
                l.check("text on the $place", l.text, on, 4.5f)
                l.check("quiet text on the $place", l.muted, on, 4.5f)
                l.check("a link on the $place", l.link, on, 4.5f)
                l.check("a warning on the $place", l.danger, on, 4.5f)
                l.check("text on a quiet button on the $place", l.text, l.track.on(on), 4.5f)
            }
            l.check("text on a filled button", l.onPrimary, l.primary, 4.5f)
            l.check("tab names", l.muted, l.bar.on(l.bg), 4.5f)
            l.check("the open tab's name", l.text, l.bar.on(l.bg), 4.5f)
        }
        report()
    }

    @Test fun controlsStandOut() {
        LOOKS.forEach { l ->
            l.check("the + on its button", l.onAccent, l.accent, 3f)
            l.check("the thumb of a switch that is on", l.onSwitch, l.switchOn, 3f)
            l.surfaces().forEach { (place, on) ->
                l.check("a control's outline on the $place", l.outline, on, 3f)
                // On a card in a sheet, the button's words (4.5:1, above) are what tells it apart.
                if (place != "card in a sheet") l.check("a filled button on the $place", l.primary, on, 3f)
                l.check("a switch that is on, on the $place", l.switchOn, on, 3f)
            }
        }
        report()
    }

    @Test fun listColoursCanBeSeen() {
        LOOKS.forEach { l ->
            Hue.entries.forEach { h ->
                val t = l.tint(h)
                listOf(l.card.on(l.bg), l.cardFoot.on(l.bg), l.bg).forEach { on ->
                    // A dot with a ring is seen by its ring.
                    val seen = maxOf(contrast(t.dot, on), t.ring?.let { contrast(it, on) } ?: 0f)
                    if (seen < 3f) problems += "%s: the %s dot is %.2f:1".format(l.id, h, seen)
                }
                val card = l.card.on(l.bg)
                l.check("the icon on a $h tile", t.icon, t.tile.on(card), 3f)
                l.check("the icon on a $h tile's foot", t.icon, t.tileFoot.on(card), 3f)
            }
            val plain = l.plainTile
            l.check("the icon on a plain tile", plain.icon, plain.tile.on(l.card.on(l.bg)), 3f)
        }
        report()
    }

    @Test fun textCanBeReadOnEveryNoteColour() {
        LOOKS.forEach { l ->
            (0..7).forEach { color ->
                val t = l.noteTint(color)
                listOf(t.top, t.foot).map { it.on(l.bg) }.forEach { on ->
                    l.check("text on note colour $color", l.text, on, 4.5f)
                    l.check("quiet text on note colour $color", l.muted, on, 4.5f)
                    l.check("the pin on note colour $color", l.text, on, 3f)
                }
            }
        }
        report()
    }

    @Test fun everyNoteColourLooksDifferent() {
        LOOKS.forEach { l -> assertEquals(l.id, 8, (0..7).map { l.noteTint(it).top }.distinct().size) }
    }

    /** Material draws these from its own names for colours. */
    @Test fun dialogsMenusAndPickersCanBeRead() {
        LOOKS.forEach { l ->
            val m = l.material()
            listOf(m.surfaceContainer, m.surfaceContainerHigh, m.surfaceContainerHighest, m.surface).forEach { on ->
                l.check("text on a menu or dialog", m.onSurface, on, 4.5f)
                l.check("quiet text on a menu or dialog", m.onSurfaceVariant, on, 4.5f)
            }
            l.check("a dialog's buttons", m.primary, m.surfaceContainerHigh, 4.5f)
            l.check("a dialog's warning", m.error, m.surfaceContainerHigh, 4.5f)
            l.check("the picked day", m.onPrimary, m.primary, 4.5f)
            l.check("the picked hour", m.onPrimaryContainer, m.primaryContainer, 4.5f)
            l.check("the picked hour's box beside the other", m.primaryContainer, m.surfaceContainerHighest, 3f)
            l.check("am or pm", m.onTertiaryContainer, m.tertiaryContainer, 4.5f)
            l.check("a message at the bottom", m.inverseOnSurface, m.inverseSurface, 4.5f)
            l.check("Undo in that message", m.inversePrimary, m.inverseSurface, 4.5f)
            // Nothing shows through what Material draws.
            listOf(m.surface, m.surfaceContainer, m.surfaceContainerHigh, m.surfaceContainerHighest, m.primaryContainer)
                .forEach { assertEquals(l.id, 1f, it.alpha) }
        }
        report()
    }

    @Test fun glassIsAlwaysDark() {
        for (mode in ThemeMode.entries) for (system in listOf(true, false)) {
            assertTrue(lookFor(ThemeStyle.GLASS, mode, system).dark)
        }
    }

    @Test fun lightAndDarkFollowTheChoiceThenThePhone() {
        for (style in listOf(ThemeStyle.CLASSIC, ThemeStyle.NOIR)) {
            assertFalse(lookFor(style, ThemeMode.LIGHT, systemDark = true).dark)
            assertTrue(lookFor(style, ThemeMode.DARK, systemDark = false).dark)
            assertTrue(lookFor(style, ThemeMode.SYSTEM, systemDark = true).dark)
            assertFalse(lookFor(style, ThemeMode.SYSTEM, systemDark = false).dark)
            assertEquals(style, lookFor(style, ThemeMode.LIGHT, systemDark = false).style)
        }
    }
}
