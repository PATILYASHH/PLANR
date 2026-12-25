package com.exosynk.planr.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.Hue
import com.exosynk.planr.ui.theme.PlanrTheme
import com.exosynk.planr.ui.theme.moves
import com.exosynk.planr.ui.theme.plainTile
import com.exosynk.planr.ui.theme.tint
import kotlin.math.roundToInt

/** An icon that only decorates: what it means is in the words beside it, or in the name of the control around it. */
@Composable
fun Pic(glyph: Glyph, modifier: Modifier = Modifier, size: Dp = 24.dp, tint: Color = LocalContentColor.current, line: Boolean = false) =
    Icon(glyph.vector(PlanrTheme.look, line), contentDescription = null, modifier.size(size), tint)

/** Puts the middle of a picture beside the middle of the first line of text in [style], which itself has to be `alignByBaseline()`. */
@Composable
internal fun RowScope.besideLine(style: TextStyle): Modifier {
    val half = with(LocalDensity.current) { style.fontSize.toPx() * .35f }
    return Modifier.alignBy { (it.measuredHeight / 2 + half).roundToInt() }
}

/** Dims what can't be used now. */
internal fun Modifier.fade(enabled: Boolean) = if (enabled) this else alpha(.45f)

// ── Colour marks ────────────────────────────────────────────────────────

/** The colour of a list, always beside its name. */
@Composable
fun HueDot(hue: Hue, size: Dp = 10.dp) {
    val tint = PlanrTheme.look.tint(hue)
    Box(Modifier.size(size).background(tint.dot, CircleShape).then(if (tint.ring != null) Modifier.border(1.4.dp, tint.ring, CircleShape) else Modifier))
}

/** An icon on a coloured tile. Null [hue] is for what has no colour of its own. */
@Composable
fun HueTile(icon: Glyph, hue: Hue?, size: Dp = 40.dp) {
    val look = PlanrTheme.look
    // Among tiles, Noir's blue is too quiet: amber takes its place.
    val tint = if (hue == null) look.plainTile else look.tint(if (look.noir && hue == Hue.BLUE) Hue.YELLOW else hue)
    val shape = RoundedCornerShape(look.shape.tile)
    val edge = when {
        look.glass -> Brush.verticalGradient(listOf(Color.White.copy(alpha = .35f), Color.White.copy(alpha = 0f)), endY = 40f)
        tint.tileEdge != null -> Brush.linearGradient(listOf(tint.tileEdge, tint.tileEdge))
        else -> null
    }
    Box(
        Modifier.size(size).background(Brush.verticalGradient(listOf(tint.tile, tint.tileFoot)), shape)
            .then(if (edge != null) Modifier.border(look.shape.edge, edge, shape) else Modifier),
        contentAlignment = Alignment.Center,
    ) { Pic(icon, size = 21.dp, tint = tint.icon, line = !look.glass) }
}

// ── Switches and ticks ──────────────────────────────────────────────────

/** Only the drawing: the control is the row or [PlanrSwitch] around it. */
@Composable
internal fun SwitchTrack(checked: Boolean) {
    val look = PlanrTheme.look
    val on by animateFloatAsState(if (checked) 1f else 0f, look.moves(), label = "switch")
    // A spring may overshoot; colours and sizes must not.
    val at = on.coerceIn(0f, 1f)
    Box(
        Modifier.size(52.dp, 32.dp).background(lerp(look.track, look.switchOn, at), CircleShape)
            .border(if (look.glass) 1.5.dp else 2.dp, lerp(look.outline, look.switchOn, at), CircleShape),
        contentAlignment = Alignment.CenterStart,
    ) {
        val thumb = if (look.glass) 26.dp else lerp(16.dp, 24.dp, at)
        val start = if (look.glass) 3.dp else lerp(8.dp, 4.dp, at)
        Box(
            Modifier.offset(x = start + (52.dp - start - thumb - (if (look.glass) 3.dp else 4.dp)) * at).size(thumb)
                .background(if (look.glass) Color.White else lerp(look.outline, look.onSwitch, at), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            // On and off differ in shape too, not only in colour.
            if (at > .5f) Pic(Glyph.CHECK, size = 16.dp, tint = look.switchOn)
        }
    }
}

/** A switch that has no row of its own to be. [label] says what it switches. */
@Composable
fun PlanrSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Box(
        modifier.size(52.dp, 48.dp).clip(RoundedCornerShape(16.dp)).toggleable(checked, enabled, Role.Switch, onChange)
            .semantics { contentDescription = label }.fade(enabled),
        contentAlignment = Alignment.Center,
    ) { SwitchTrack(checked) }
}

/** The round mark in front of a reminder. */
@Composable
fun Tick(done: Boolean, title: String, modifier: Modifier = Modifier, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val look = PlanrTheme.look
    val full by animateFloatAsState(if (done) 1f else 0f, look.moves(), label = "tick")
    val at = full.coerceIn(0f, 1f)
    Box(
        modifier.size(48.dp).clip(CircleShape).clickable(enabled, role = Role.Button) { onChange(!done) }
            .semantics { contentDescription = if (done) "Mark $title as not done" else "Mark $title as done" }.fade(enabled),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(26.dp).background(look.primary.copy(alpha = at), CircleShape)
                .border(look.shape.controlEdge, lerp(look.outline, look.primary, at), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (at > 0f) Pic(Glyph.CHECK, Modifier.graphicsLayer { scaleX = full; scaleY = full; alpha = at }, size = 18.dp, tint = look.onPrimary)
        }
    }
}

// ── Buttons ─────────────────────────────────────────────────────────────

enum class ButtonKind { FILL, TONAL, TEXT, DANGER }

/** @param name for a screen reader, where the words alone don't say what it is about. It has to begin with them. */
@Composable
fun PlanrButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.FILL,
    icon: Glyph? = null,
    wide: Boolean = false,
    enabled: Boolean = true,
    name: String? = null,
) {
    val look = PlanrTheme.look
    val shape = RoundedCornerShape(look.shape.button)
    val fill = when (kind) {
        ButtonKind.FILL -> look.primary
        ButtonKind.TONAL -> if (look.noir) Color.Transparent else look.track
        // Red on a grey button can't be read on Glass, so this one is an outline.
        ButtonKind.TEXT, ButtonKind.DANGER -> Color.Transparent
    }
    val ink = when (kind) {
        ButtonKind.FILL -> look.onPrimary
        ButtonKind.TONAL -> look.text
        ButtonKind.TEXT -> look.link
        ButtonKind.DANGER -> look.danger
    }
    val outline = when (kind) {
        ButtonKind.DANGER -> look.danger
        ButtonKind.TONAL -> look.outline.takeIf { look.noir }
        else -> null
    }
    CompositionLocalProvider(LocalContentColor provides ink) {
        Row(
            modifier.then(if (wide) Modifier.fillMaxWidth() else Modifier).fade(enabled).clip(shape).background(fill)
                .then(if (outline != null) Modifier.border(maxOf(look.shape.edge, 1.4.dp), outline, shape) else Modifier)
                .clickable(enabled, role = Role.Button, onClick = onClick).named(name)
                .heightIn(min = if (wide) 54.dp else 48.dp).widthIn(min = 48.dp)
                .padding(horizontal = if (kind == ButtonKind.TEXT) 12.dp else 18.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) Pic(icon, size = 20.dp, tint = ink)
            Text(text, Modifier.unsaid(name != null), style = look.type.button, color = ink, textAlign = TextAlign.Center)
        }
    }
}

private fun Modifier.named(name: String?) = if (name == null) this else semantics { contentDescription = name }

/** Words inside something that has a name already: a screen reader would say them after it. */
private fun Modifier.unsaid(yes: Boolean) = if (yes) clearAndSetSemantics { } else this

/**
 * Two answers to one question, side by side; under each other when their words need the room.
 *
 * @param about what they answer, for a screen reader, when there are several such questions.
 */
@Composable
fun ButtonPair(no: String, onNo: () -> Unit, yes: String, onYes: () -> Unit, yesIcon: Glyph? = null, modifier: Modifier = Modifier, about: String? = null) {
    Even(modifier.fillMaxWidth(), gap = 10.dp) {
        PlanrButton(no, onNo, kind = ButtonKind.TONAL, name = about?.let { "$no: $it" })
        PlanrButton(yes, onYes, icon = yesIcon, name = about?.let { "$yes: $it" })
    }
}

/** A button that is only an icon. [label] is its name for a screen reader. */
@Composable
fun IconAction(icon: Glyph, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = PlanrTheme.look.text, well: Boolean = false) {
    Box(
        modifier.size(48.dp).clip(CircleShape).background(if (well) PlanrTheme.look.track else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Pic(icon, tint = tint) }
}

// ── Choices ─────────────────────────────────────────────────────────────

/**
 * @param selected whether it is the picked one, or null for a chip that does something instead.
 * @param role [Role.RadioButton] when one of a group is picked, [Role.Checkbox] when several can be.
 */
@Composable
fun PlanrChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean? = null,
    dot: Hue? = null,
    icon: Glyph? = null,
    role: Role = Role.RadioButton,
    name: String? = null,
) {
    val look = PlanrTheme.look
    val picked = selected == true
    val shape = RoundedCornerShape(look.shape.chip)
    val ink = if (picked) look.onPrimary else look.text
    Box(
        modifier
            .then(
                when {
                    selected == null -> Modifier.clickable(role = Role.Button, onClick = onClick)
                    role == Role.Checkbox -> Modifier.toggleable(selected, role = role) { onClick() }
                    else -> Modifier.selectable(selected, role = role, onClick = onClick)
                },
            )
            .named(name)
            // 44 to look at, 48 to touch.
            .padding(vertical = 2.dp),
    ) {
        Row(
            Modifier.then(if (picked) Modifier.clip(shape).background(look.primary) else Modifier.panel(look, cardFill(), look.shape.chip))
                .heightIn(min = 44.dp).widthIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                picked -> Pic(Glyph.CHECK, size = 18.dp, tint = ink)
                dot != null -> HueDot(dot)
                icon != null -> Pic(icon, size = 18.dp, tint = ink)
            }
            Text(label, Modifier.unsaid(name != null), style = look.type.button.copy(fontWeight = look.type.item.fontWeight), color = ink)
        }
    }
}

/** Chips in one line that scrolls sideways, reaching the edges of the screen. */
@Composable
fun ChipRow(modifier: Modifier = Modifier, bleed: Dp = 16.dp, content: @Composable () -> Unit) {
    Row(
        modifier.bleeds(bleed).horizontalScroll(rememberScrollState()).selectableGroup().padding(horizontal = bleed, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

/** Chips that go on in the next line, so that all of them are in sight. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipFlow(modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    FlowRow(modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }

/** Reaches [by] past the padding on both sides, or less if it is [enough] wide before that. */
internal fun Modifier.bleeds(by: Dp, enough: Dp = Dp.Infinity) = layout { inner, limits ->
    val missing = if (enough == Dp.Infinity) Int.MAX_VALUE else (enough.roundToPx() - limits.maxWidth + 1) / 2
    val side = missing.coerceIn(0, by.roundToPx())
    val width = limits.maxWidth + side * 2
    val placed = inner.measure(limits.copy(minWidth = width, maxWidth = width))
    layout(limits.maxWidth, placed.height) { placed.place(-side, 0) }
}

/**
 * A few options side by side, one of them on.
 *
 * @param role [Role.Tab] when each option shows something else below, [Role.RadioButton] when it is a setting.
 */
@Composable
fun Segmented(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    icons: List<Glyph>? = null,
    role: Role = Role.Tab,
) {
    val look = PlanrTheme.look
    val inner = if (look.noir) look.shape.chip else 24.dp
    Even(modifier.fillMaxWidth().panel(look, cardFill(), corner = inner + 3.dp).selectableGroup().padding(3.dp), gap = 2.dp) {
        options.forEachIndexed { i, option ->
            val on = i == selected
            val fill by animateColorAsState(
                if (!on) Color.Transparent else if (look.glass) Color.White.copy(alpha = .24f) else look.primary, look.moves(), label = "segment",
            )
            val ink = if (!on) (if (look.glass) look.muted else look.text) else if (look.glass) look.text else look.onPrimary
            Row(
                Modifier.clip(RoundedCornerShape(inner)).background(fill).selectable(on, role = role) { onSelect(i) }
                    .heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (icons != null) Pic(icons[i], size = 20.dp, tint = ink) else if (on) Pic(Glyph.CHECK, size = 18.dp, tint = ink)
                Text(option, style = look.type.button, color = ink)
            }
        }
    }
}

/** Side by side at equal widths, or under each other when the words of one don't fit that way. */
@Composable
internal fun Even(modifier: Modifier = Modifier, gap: Dp = 8.dp, content: @Composable () -> Unit) {
    Layout(content, modifier) { children, limits ->
        val space = gap.roundToPx()
        val each = (limits.maxWidth - space * (children.size - 1)) / children.size.coerceAtLeast(1)
        if (children.all { it.maxIntrinsicWidth(Constraints.Infinity) <= each }) {
            val height = children.maxOfOrNull { it.minIntrinsicHeight(each) } ?: 0
            val placed = children.map { it.measure(Constraints.fixed(each, height)) }
            layout(limits.maxWidth, height) { placed.forEachIndexed { i, p -> p.placeRelative(i * (each + space), 0) } }
        } else {
            val placed = children.map { it.measure(Constraints(minWidth = limits.maxWidth, maxWidth = limits.maxWidth)) }
            layout(limits.maxWidth, placed.sumOf { it.height } + space * (placed.size - 1)) {
                var y = 0
                placed.forEach { it.placeRelative(0, y); y += it.height + space }
            }
        }
    }
}

// ── Menus ───────────────────────────────────────────────────────────────

class MenuItem(val label: String, val icon: Glyph, val danger: Boolean = false, val onClick: () -> Unit)

/** ⋮, with everything a swipe or a long press on [of] can do too. */
@Composable
fun MoreMenu(of: String, items: List<MenuItem>, modifier: Modifier = Modifier) {
    val look = PlanrTheme.look
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        IconAction(Glyph.MORE, "More for $of", { open = true }, tint = look.muted)
        DropdownMenu(
            open, { open = false }, shape = RoundedCornerShape(look.shape.control), containerColor = look.solid,
            border = BorderStroke(look.shape.edge, look.rim()),
        ) {
            items.forEach { item ->
                val ink = if (item.danger) look.danger else look.text
                DropdownMenuItem(
                    text = { Text(item.label, style = look.type.item, color = ink) },
                    onClick = { open = false; item.onClick() },
                    leadingIcon = { Pic(item.icon, tint = ink) },
                )
            }
        }
    }
}
