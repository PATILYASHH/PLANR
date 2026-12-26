package com.exosynk.planr.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * The colours a list or note can have. What is saved never changes; each look draws its own
 * version, tuned so it can be told apart from what is behind it.
 *
 * @param stored what a list with this colour saves (the same values since PLANR 0.4).
 */
enum class Hue(val title: String, internal val stored: Int) {
    BLUE("Blue", 0xFF7C9CFF.toInt()),
    GREEN("Green", 0xFF5BD6A0.toInt()),
    ORANGE("Orange", 0xFFFFB86B.toInt()),
    RED("Red", 0xFFFF6B6B.toInt()),
    PURPLE("Purple", 0xFFC792EA.toInt()),
    TEAL("Teal", 0xFF4DD0E1.toInt()),
    YELLOW("Yellow", 0xFFFFD54F.toInt()),
    GREY("Grey", 0xFFA6A9B6.toInt()),
}

/** The nearest of PLANR's colours, for lists that come from elsewhere too (XPENC, an edited backup). */
fun hueOf(argb: Int): Hue {
    val r = argb shr 16 and 0xFF
    val g = argb shr 8 and 0xFF
    val b = argb and 0xFF
    val max = maxOf(r, g, b)
    val spread = max - minOf(r, g, b)
    if (argb ushr 24 == 0 || max < 24 || spread < max * 0.15f) return Hue.GREY
    val angle = 60f * when (max) {
        r -> ((g - b).toFloat() / spread + 6) % 6
        g -> (b - r).toFloat() / spread + 2
        else -> (r - g).toFloat() / spread + 4
    }
    return when {
        angle < 15 || angle >= 335 -> Hue.RED
        angle < 38 -> Hue.ORANGE
        angle < 68 -> Hue.YELLOW
        angle < 170 -> Hue.GREEN
        angle < 200 -> Hue.TEAL
        angle < 255 -> Hue.BLUE
        else -> Hue.PURPLE
    }
}

/**
 * A colour as one look draws it.
 *
 * @param dot beside a list's name; [ring] goes around it where the dot alone would be too faint.
 * @param tile behind an [icon], down to [tileFoot].
 */
@Immutable
data class Tint(val dot: Color, val ring: Color?, val icon: Color, val tile: Color, val tileFoot: Color, val tileEdge: Color? = null)

private val Ink = Color(0xFF1B1118)

fun Look.tint(hue: Hue): Tint = when {
    glass -> glassTint(hue)
    noir -> {
        val fill = when (hue) {
            Hue.BLUE -> Color(0xFF9DB4E6)
            Hue.GREEN -> Color(0xFF9CC27F)
            Hue.ORANGE -> Color(0xFFEE7B4A)
            Hue.RED -> Color(0xFFE46A6A)
            Hue.PURPLE -> Color(0xFFBFA9DC)
            Hue.TEAL -> Color(0xFF7DBFB8)
            Hue.YELLOW -> Color(0xFFF2B544)
            Hue.GREY -> Color(0xFFB8AEB4)
        }
        val edge = Ink.takeUnless { dark }
        Tint(dot = fill, ring = edge, icon = Ink, tile = fill, tileFoot = fill, tileEdge = edge)
    }
    else -> {
        val c = when (hue) {
            Hue.BLUE -> if (dark) Color(0xFF7DB2FF) else Color(0xFF1D4ED8)
            Hue.GREEN -> if (dark) Color(0xFF6EE7A0) else Color(0xFF15803D)
            Hue.ORANGE -> if (dark) Color(0xFFFDBA74) else Color(0xFFB45309)
            Hue.RED -> if (dark) Color(0xFFFB8C8C) else Color(0xFFC81E1E)
            Hue.PURPLE -> if (dark) Color(0xFFD0A6FF) else Color(0xFF7E22CE)
            Hue.TEAL -> if (dark) Color(0xFF5EEAD4) else Color(0xFF0F766E)
            Hue.YELLOW -> if (dark) Color(0xFFFDE047) else Color(0xFF8F6B00)
            Hue.GREY -> if (dark) Color(0xFFB4B8C2) else Color(0xFF5B6270)
        }
        val wash = c.copy(alpha = .13f)
        Tint(dot = c, ring = null, icon = c, tile = wash, tileFoot = wash)
    }
}

private fun glassTint(hue: Hue): Tint {
    val (top, foot) = when (hue) {
        Hue.BLUE -> Color(0xFF2E8BFF) to Color(0xFF0B5FCC)
        Hue.GREEN -> Color(0xFF1FA84C) to Color(0xFF0E7430)
        Hue.ORANGE -> Color(0xFFE8710A) to Color(0xFFB04A00)
        Hue.RED -> Color(0xFFE5484D) to Color(0xFFB3261E)
        Hue.PURPLE -> Color(0xFF9A5BE8) to Color(0xFF6B2FBF)
        Hue.TEAL -> Color(0xFF1598A8) to Color(0xFF0B6672)
        Hue.YELLOW -> Color(0xFFB98500) to Color(0xFF8A5F00)
        Hue.GREY -> Color(0xFF6E6E75) to Color(0xFF48484D)
    }
    return Tint(dot = if (hue == Hue.GREY) Color(0xFF9A9AA2) else top, ring = null, icon = Color.White, tile = top, tileFoot = foot)
}

/** A tile whose colour says nothing, such as About's. */
val Look.plainTile: Tint
    get() = if (glass) glassTint(Hue.GREY) else Tint(dot = muted, ring = null, icon = text, tile = track, tileFoot = track, tileEdge = Ink.takeIf { noir && !dark })

// ── Notes ───────────────────────────────────────────────────────────────

/** Notes save their colour as 0 to 7, in this order. 0 is none. */
private val NOTE_HUES = listOf(null, Hue.BLUE, Hue.GREEN, Hue.YELLOW, Hue.RED, Hue.PURPLE, Hue.TEAL, Hue.GREY)

val NOTE_COLOURS = NOTE_HUES.indices

fun noteHue(color: Int): Hue? = NOTE_HUES.getOrNull(color)

fun noteColourName(color: Int): String = noteHue(color)?.title ?: "No colour"

/** A note's card, from the top left to the bottom right. */
@Immutable
data class NoteTint(val top: Color, val foot: Color)

fun Look.noteTint(color: Int): NoteTint {
    val hue = noteHue(color) ?: return NoteTint(card, cardFoot)
    if (glass) {
        return when (hue) {
            Hue.BLUE -> frost(0xFF2E8BFF, .34f, .18f)
            Hue.GREEN -> frost(0xFF28BE5A, .30f, .15f)
            Hue.YELLOW, Hue.ORANGE -> frost(0xFFFFBE28, .30f, .15f)
            Hue.RED -> frost(0xFFFF5A5A, .34f, .18f)
            Hue.PURPLE -> frost(0xFFA56EFF, .34f, .18f)
            Hue.TEAL -> frost(0xFF28C8D7, .30f, .15f)
            Hue.GREY -> frost(0xFFFFFFFF, .25f, .15f)
        }
    }
    val c = when (hue) {
        Hue.BLUE -> pick(0xFFE4EBFF, 0xFF1E2947, 0xFFDCE3F5, 0xFF1F2740)
        Hue.GREEN -> pick(0xFFDDF5E6, 0xFF183326, 0xFFDDEBCF, 0xFF22301D)
        Hue.YELLOW, Hue.ORANGE -> pick(0xFFFFF3CF, 0xFF3A3117, 0xFFFBE3AE, 0xFF3B2F14)
        Hue.RED -> pick(0xFFFFE1DE, 0xFF43211F, 0xFFF8D5CB, 0xFF42211C)
        Hue.PURPLE -> pick(0xFFEFE4FF, 0xFF32254B, 0xFFE6DCF3, 0xFF2F2540)
        Hue.TEAL -> pick(0xFFD6F3F5, 0xFF153439, 0xFFD3EAE5, 0xFF17322F)
        Hue.GREY -> pick(0xFFE6E7EB, 0xFF2C2C32, 0xFFE4DDD8, 0xFF2E2932)
    }
    return NoteTint(c, c)
}

private fun Look.pick(classic: Long, classicDark: Long, noirLight: Long, noirDark: Long) =
    Color(if (noir) (if (dark) noirDark else noirLight) else (if (dark) classicDark else classic))

private fun frost(color: Long, top: Float, foot: Float) = NoteTint(Color(color).copy(alpha = top), Color(color).copy(alpha = foot))
