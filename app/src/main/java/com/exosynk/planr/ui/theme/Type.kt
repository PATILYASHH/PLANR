package com.exosynk.planr.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.exosynk.planr.R

/**
 * One file per font, holding every weight.
 *
 * @param tag four letters no other font has. Compose 1.7 skips setting the weight when the font it
 *   loaded just before asked for exactly the same, which drew Manrope hair-thin after Sora. No font
 *   knows this axis, so it changes nothing but that.
 */
@OptIn(ExperimentalTextApi::class)
private fun family(file: Int, tag: String) = FontFamily(
    listOf(400, 500, 600, 650, 700, 800).map {
        Font(file, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it), FontVariation.Setting(tag, 0f)))
    },
)

/** The text styles of a look, named for what they are used for. Line heights are relative, so large text never overlaps. */
@Immutable
class LookType internal constructor(
    val titles: FontFamily,
    val words: FontFamily,
    regular: Int,
    medium: Int,
    bold: Int,
    heavy: Int,
    tab: TextUnit,
    tabSpacing: TextUnit,
    section: TextUnit,
) {
    private fun title(size: TextUnit, weight: Int, spacing: TextUnit = TextUnit.Unspecified, line: TextUnit = 1.2.em) =
        TextStyle(fontFamily = titles, fontSize = size, fontWeight = FontWeight(weight), letterSpacing = spacing, lineHeight = line)

    private fun word(size: TextUnit, weight: Int, features: String? = null) =
        TextStyle(fontFamily = words, fontSize = size, fontWeight = FontWeight(weight), lineHeight = 1.3.em, fontFeatureSettings = features)

    /** The name of a tab, at its top. */
    val tabTitle = title(tab, heavy, tabSpacing)

    /** The name of a page or sheet. */
    val pageTitle = title(22.sp, heavy, (-0.4).sp)

    /** The heading above a card. */
    val section = title(section, bold, line = 1.3.em)

    /** The name on a card that stands for one thing. */
    val cardTitle = word(17.sp, bold)

    /** The name of a row. */
    val item = word(16.sp, medium)
    val value = word(16.sp, regular)

    /** What a row is there for: the number a slider is at, something to add. */
    val strong = word(16.sp, bold)

    /** The second line of a row. */
    val detail = word(14.sp, regular)
    val body = word(15.sp, regular)

    /** Times under each other line up. */
    val time = word(15.sp, medium, TABULAR)
    val button = word(15.sp, bold)
    val label = word(14.sp, medium)
    val small = word(13.sp, medium)
    val tab = word(12.sp, medium)
    val tabOn = word(12.sp, bold)
    val clock = title(34.sp, bold, (-0.8).sp).copy(fontFeatureSettings = TABULAR)
    val clockOff = clock.copy(fontWeight = FontWeight(medium))

    private companion object {
        const val TABULAR = "tnum"
    }
}

internal val ClassicType = LookType(
    FontFamily.Default, FontFamily.Default, regular = 400, medium = 500, bold = 700, heavy = 700,
    tab = 28.sp, tabSpacing = (-0.4).sp, section = 17.sp,
)
internal val NoirType = LookType(
    family(R.font.sora, "SORA"), family(R.font.manrope, "MANR"), regular = 600, medium = 700, bold = 800, heavy = 800,
    tab = 29.sp, tabSpacing = (-0.8).sp, section = 16.sp,
)
internal val GlassType = family(R.font.inter, "INTR").let {
    LookType(it, it, regular = 400, medium = 500, bold = 650, heavy = 700, tab = 34.sp, tabSpacing = (-1).sp, section = 17.sp)
}
