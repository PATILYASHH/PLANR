package com.exosynk.planr.ui.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import com.exosynk.planr.PlanrApp

val LocalLook = staticCompositionLocalOf { ClassicLight }

/** The look being drawn, for anything below [PlanrTheme]. */
object PlanrTheme {
    val look: Look @Composable @ReadOnlyComposable get() = LocalLook.current
    val type: LookType @Composable @ReadOnlyComposable get() = LocalLook.current.type
}

/** The look chosen in Settings, light or dark. */
@Composable
fun currentLook(): Look {
    val settings by PlanrApp.instance.settings.state.collectAsState()
    return lookFor(settings.themeStyle, settings.themeMode, isSystemInDarkTheme())
}

/**
 * PLANR in the chosen look.
 *
 * @param alwaysDark the ringing screen uses the look's dark side, so it reads at night and over the lock screen.
 */
@Composable
fun PlanrTheme(alwaysDark: Boolean = false, content: @Composable () -> Unit) {
    val chosen = currentLook()
    val look = if (alwaysDark) lookFor(chosen.style, com.exosynk.planr.data.ThemeMode.DARK, systemDark = true) else chosen
    PlanrTheme(look, content)
}

@Composable
fun PlanrTheme(look: Look, content: @Composable () -> Unit) {
    val material = remember(look) { look.material() }
    val shapes = remember(look) { look.materialShapes() }
    val typography = remember(look) { look.type.material() }
    CompositionLocalProvider(LocalLook provides look) {
        MaterialTheme(colorScheme = material, shapes = shapes, typography = typography) {
            CompositionLocalProvider(LocalContentColor provides look.text, LocalTextStyle provides look.type.value, content = content)
        }
    }
}

/** How this look goes from one state to another. The phone's "remove animations" switches all of it off. */
fun <T> Look.moves(): FiniteAnimationSpec<T> = when (shape.motion) {
    Motion.BRISK -> tween(200)
    Motion.SMOOTH -> spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow)
    Motion.FLUID -> spring(.8f, Spring.StiffnessMediumLow)
}

/** The look in Material's words, so that its dialogs, menus and pickers match. */
internal fun Look.material(): ColorScheme {
    // Glass's filled blue is too deep to read as text, which is what a dialog's buttons are.
    val strong = if (glass) link else primary
    val onStrong = if (glass) Color(0xFF00172E) else onPrimary
    val well = if (glass) Color(0xFF1C1C1F) else track.compositeOver(solid)
    val undo = when {
        glass -> Color(0xFF0B5FCC)
        noir -> if (dark) NoirLight.link else NoirDark.link
        else -> if (dark) Color(0xFF1D4ED8) else ClassicDark.link
    }
    return (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = strong, onPrimary = onStrong, primaryContainer = primary, onPrimaryContainer = onPrimary,
        secondary = link, onSecondary = if (dark) bg else Color.White, secondaryContainer = well, onSecondaryContainer = text,
        tertiary = strong, onTertiary = onStrong, tertiaryContainer = primary, onTertiaryContainer = onPrimary,
        background = bg, onBackground = text, surface = bg, onSurface = text, surfaceVariant = well, onSurfaceVariant = muted,
        surfaceTint = Color.Transparent, inverseSurface = text, inverseOnSurface = bg, inversePrimary = undo,
        error = danger, onError = if (dark) bg else Color.White,
        outline = outline, outlineVariant = if (hairline == Color.Transparent) cardEdge else hairline.compositeOver(solid),
        surfaceContainerLowest = solid, surfaceContainerLow = solid, surfaceContainer = solid, surfaceContainerHigh = solid,
        surfaceContainerHighest = well,
    )
}

private fun Look.materialShapes() = Shapes(
    extraSmall = RoundedCornerShape(shape.control), small = RoundedCornerShape(shape.chip), medium = RoundedCornerShape(shape.card),
    large = RoundedCornerShape(shape.card), extraLarge = RoundedCornerShape(shape.sheet),
)

private fun LookType.material(): Typography {
    val m = Typography()
    fun TextStyle.inFont(family: FontFamily) = copy(fontFamily = family)
    return Typography(
        displayLarge = m.displayLarge.inFont(titles), displayMedium = m.displayMedium.inFont(titles), displaySmall = m.displaySmall.inFont(titles),
        headlineLarge = m.headlineLarge.inFont(titles), headlineMedium = tabTitle, headlineSmall = pageTitle,
        titleLarge = pageTitle, titleMedium = cardTitle, titleSmall = section,
        bodyLarge = value, bodyMedium = detail, bodySmall = small,
        labelLarge = button, labelMedium = label, labelSmall = tab,
    )
}

// ── Used by the screens that aren't rebuilt yet ─────────────────────────

val Accent: Color @Composable @ReadOnlyComposable get() = PlanrTheme.look.link
val AccentSoft: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surfaceContainerHighest
val Danger = Color(0xFFFF6B6B)
val Success = Color(0xFF5BD6A0)

@Composable
fun planrIsDark(): Boolean = currentLook().dark

@Composable
@ReadOnlyComposable
fun isLightScheme(): Boolean = MaterialTheme.colorScheme.background.luminance() > 0.5f
