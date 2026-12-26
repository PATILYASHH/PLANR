package com.exosynk.planr.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.exosynk.planr.data.ThemeMode
import com.exosynk.planr.data.ThemeStyle

/** How much a look moves: Classic only confirms, Noir settles softly, Glass springs. */
enum class Motion { BRISK, SMOOTH, FLUID }

/** Corners, outlines and movement: the same for the light and the dark side of a look. */
@Immutable
data class LookShape(
    val card: Dp,
    /** Fields and other controls. */
    val control: Dp,
    val button: Dp,
    val chip: Dp,
    val tile: Dp,
    val sheet: Dp,
    /** How far a sheet floats off the screen's edges. */
    val sheetInset: Dp,
    /** Outline of cards. */
    val edge: Dp,
    /** Outline of ticks and switches. */
    val controlEdge: Dp,
    val sharpIcons: Boolean,
    val motion: Motion,
)

/**
 * One of PLANR's five looks: Classic and Noir, light and dark, and Glass. The colours are XPENC's
 * (`lib/core/theme/`), with the few that were too faint made stronger; `LookTest` measures each pair.
 */
@Immutable
data class Look(
    val id: String,
    val style: ThemeStyle,
    val dark: Boolean,
    val bg: Color,
    val text: Color,
    /** Quiet text. */
    val muted: Color,
    /** The + button. */
    val accent: Color,
    val onAccent: Color,
    val link: Color,
    /** Filled buttons, the picked day, chip or tab. */
    val primary: Color,
    val onPrimary: Color,
    val switchOn: Color,
    val onSwitch: Color,
    /** Quiet buttons and wells. */
    val track: Color,
    /** Outline of controls. */
    val outline: Color,
    val danger: Color,
    /** Between rows; Noir tells them apart by space alone. */
    val hairline: Color,
    val card: Color,
    /** Glass runs from [card] at the top left to this. */
    val cardFoot: Color,
    val cardEdge: Color,
    val sheet: Color,
    val sheetEdge: Color,
    /** A card inside a sheet. */
    val sheetCard: Color,
    /** Menus, dialogs and pickers, which nothing shows through. */
    val solid: Color,
    val scrim: Color,
    /** The bottom bar. */
    val bar: Color,
    val shape: LookShape,
    val type: LookType,
) {
    val glass: Boolean get() = style == ThemeStyle.GLASS
    val noir: Boolean get() = style == ThemeStyle.NOIR
}

private val ClassicShape = LookShape(
    card = 24.dp, control = 20.dp, button = 20.dp, chip = 24.dp, tile = 14.dp, sheet = 28.dp, sheetInset = 0.dp,
    edge = 1.dp, controlEdge = 2.dp, sharpIcons = false, motion = Motion.BRISK,
)
private val NoirShape = LookShape(
    card = 22.dp, control = 18.dp, button = 18.dp, chip = 14.dp, tile = 11.dp, sheet = 28.dp, sheetInset = 0.dp,
    edge = 1.6.dp, controlEdge = 2.2.dp, sharpIcons = true, motion = Motion.SMOOTH,
)
private val GlassShape = LookShape(
    card = 22.dp, control = 14.dp, button = 28.dp, chip = 24.dp, tile = 11.dp, sheet = 34.dp, sheetInset = 8.dp,
    edge = 1.dp, controlEdge = 2.dp, sharpIcons = false, motion = Motion.FLUID,
)

val ClassicLight = Look(
    id = "Classic light", style = ThemeStyle.CLASSIC, dark = false,
    bg = Color(0xFFF2F2F5), text = Color(0xFF0A0A0B), muted = Color(0xFF626267),
    accent = Color(0xFF2563EB), onAccent = Color.White, link = Color(0xFF2563EB),
    primary = Color(0xFF0A0A0B), onPrimary = Color.White, switchOn = Color(0xFF0A0A0B), onSwitch = Color.White,
    track = Color(0xFFE5E5EA), outline = Color(0xFF87878F), danger = Color(0xFFB91C1C), hairline = Color(0xFFE5E5EA),
    card = Color.White, cardFoot = Color.White, cardEdge = Color(0xFFDBDBE1),
    sheet = Color.White, sheetEdge = Color.Transparent, sheetCard = Color.White, solid = Color.White,
    scrim = Color.Black.copy(alpha = .45f), bar = Color(0xFFF2F2F5),
    shape = ClassicShape, type = ClassicType,
)

val ClassicDark = Look(
    id = "Classic dark", style = ThemeStyle.CLASSIC, dark = true,
    bg = Color.Black, text = Color(0xFFF5F5F6), muted = Color(0xFFA3A3A9),
    accent = Color(0xFF3B82F6), onAccent = Color.White, link = Color(0xFF60A5FA),
    primary = Color(0xFFF5F5F6), onPrimary = Color(0xFF0A0A0B), switchOn = Color(0xFFF5F5F6), onSwitch = Color(0xFF0A0A0B),
    track = Color(0xFF232328), outline = Color(0xFF74747C), danger = Color(0xFFF87171), hairline = Color(0xFF2A2A30),
    card = Color(0xFF17171A), cardFoot = Color(0xFF17171A), cardEdge = Color(0xFF2F2F35),
    sheet = Color(0xFF17171A), sheetEdge = Color.Transparent, sheetCard = Color(0xFF17171A), solid = Color(0xFF17171A),
    scrim = Color.Black.copy(alpha = .6f), bar = Color.Black,
    shape = ClassicShape, type = ClassicType,
)

val NoirLight = Look(
    id = "Noir light", style = ThemeStyle.NOIR, dark = false,
    bg = Color(0xFFF6F1EA), text = Color(0xFF140D12), muted = Color(0xFF5F545A),
    accent = Color(0xFFE2541B), onAccent = Color(0xFF140D12), link = Color(0xFFB23F10),
    primary = Color(0xFF140D12), onPrimary = Color(0xFFFFF7EE), switchOn = Color(0xFF140D12), onSwitch = Color(0xFFFFF7EE),
    track = Color(0xFFE9E0D5), outline = Color(0xFF1B1118), danger = Color(0xFFB91C1C), hairline = Color.Transparent,
    card = Color(0xFFFFFDFA), cardFoot = Color(0xFFFFFDFA), cardEdge = Color(0xFF1B1118),
    sheet = Color(0xFFFFFDFA), sheetEdge = Color(0xFF1B1118), sheetCard = Color(0xFFFFFDFA), solid = Color(0xFFFFFDFA),
    scrim = Color(0xFF140D12).copy(alpha = .55f), bar = Color(0xFFFFFDFA),
    shape = NoirShape, type = NoirType,
)

val NoirDark = Look(
    id = "Noir dark", style = ThemeStyle.NOIR, dark = true,
    bg = Color(0xFF0B0A0E), text = Color(0xFFF6F1EC), muted = Color(0xFFA79FAA),
    accent = Color(0xFFFF9645), onAccent = Color(0xFF1B1118), link = Color(0xFFFFA45F),
    primary = Color(0xFFFF9645), onPrimary = Color(0xFF1B1118), switchOn = Color(0xFFFF9645), onSwitch = Color(0xFF1B1118),
    track = Color(0xFF2A2330), outline = Color(0xFF80768A), danger = Color(0xFFFF8A80), hairline = Color.Transparent,
    card = Color(0xFF18151B), cardFoot = Color(0xFF18151B), cardEdge = Color(0xFF3A3040),
    sheet = Color(0xFF18151B), sheetEdge = Color(0xFF80768A), sheetCard = Color(0xFF18151B), solid = Color(0xFF18151B),
    scrim = Color.Black.copy(alpha = .65f), bar = Color(0xFF18151B),
    shape = NoirShape, type = NoirType,
)

val Glass = Look(
    id = "Glass", style = ThemeStyle.GLASS, dark = true,
    bg = Color.Black, text = Color(0xFFF5F5F7), muted = Color(0xFFB0B0B6),
    accent = Color(0xFF0A84FF), onAccent = Color.White, link = Color(0xFF5AAEFF),
    primary = Color(0xFF0A72E6), onPrimary = Color.White, switchOn = Color(0xFF1F9D48), onSwitch = Color.White,
    track = Color.White.copy(alpha = .16f), outline = Color(0xFF8E8E95), danger = Color(0xFFFF8A80), hairline = Color.White.copy(alpha = .16f),
    card = Color.White.copy(alpha = .17f), cardFoot = Color.White.copy(alpha = .09f), cardEdge = Color.White.copy(alpha = .20f),
    sheet = Color(0xFF28282B).copy(alpha = .94f), sheetEdge = Color.White.copy(alpha = .22f), sheetCard = Color.White.copy(alpha = .08f),
    solid = Color(0xFF28282B), scrim = Color.Black.copy(alpha = .5f), bar = Color(0xFF303033).copy(alpha = .72f),
    shape = GlassShape, type = GlassType,
)

val LOOKS = listOf(ClassicLight, ClassicDark, NoirLight, NoirDark, Glass)

/** Glass is always dark; the choice of light or dark is kept for the other two. */
fun lookFor(style: ThemeStyle, mode: ThemeMode, systemDark: Boolean): Look {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    return when (style) {
        ThemeStyle.CLASSIC -> if (dark) ClassicDark else ClassicLight
        ThemeStyle.NOIR -> if (dark) NoirDark else NoirLight
        ThemeStyle.GLASS -> Glass
    }
}
