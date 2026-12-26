package com.exosynk.planr.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.exosynk.planr.ui.Tab
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.Look
import com.exosynk.planr.ui.theme.PlanrTheme

// ── Around a page ───────────────────────────────────────────────────────

/** Text stops being easy to read when lines get longer than this. */
val WIDEST_CONTENT = 640.dp

/**
 * What the bars take, plus PLANR's margins. They take up the rest of a wide screen, and on a narrow
 * one leave room for a week of days that are each wide enough to tap.
 */
@Composable
fun PaddingValues.withMargins(): PaddingValues {
    val direction = LocalLayoutDirection.current
    val screen = LocalConfiguration.current.screenWidthDp.dp
    val side = maxOf(((screen - 48.dp * 7) / 2).coerceIn(12.dp, 16.dp), (screen - WIDEST_CONTENT) / 2)
    return PaddingValues(
        calculateStartPadding(direction) + side, calculateTopPadding(),
        calculateEndPadding(direction) + side, calculateBottomPadding() + 24.dp,
    )
}

// ── Tops ────────────────────────────────────────────────────────────────

/** The top of a tab: its name, and Search and Settings within reach on every one of them. */
@Composable
fun TabTop(title: String, onSearch: () -> Unit, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    val look = PlanrTheme.look
    GivingRow(
        modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 4.dp),
        side = {
            Row(
                if (look.glass) Modifier.panel(look, cardFill(), corner = 26.dp).padding(horizontal = 4.dp) else Modifier,
                horizontalArrangement = Arrangement.spacedBy(if (look.glass) 0.dp else 8.dp),
            ) {
                val well = !look.glass && !look.noir
                IconAction(Glyph.SEARCH, "Search", onSearch, well = well)
                IconAction(Glyph.SETTINGS, "Settings", onSettings, well = well)
            }
        },
    ) { Text(title, Modifier.semantics { heading() }, style = look.type.tabTitle, color = look.text) }
}

/** The top of a page that was opened from somewhere. */
@Composable
fun PageTop(title: String, onBack: () -> Unit, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) =
    Top(title, Glyph.BACK, "Back", onBack, modifier, PlanrTheme.type.tabTitle, trailing)

/** The top of a form. */
@Composable
fun EditorTop(title: String, onClose: () -> Unit, onSave: () -> Unit, modifier: Modifier = Modifier, canSave: Boolean = true) =
    Top(title, Glyph.CLOSE, "Close", onClose, modifier, PlanrTheme.type.pageTitle) { PlanrButton("Save", onSave, enabled = canSave) }

/** The top of a page that belongs to a form. The [first] has nothing before it to go back to, only the form to close it to. */
@Composable
fun PartTop(title: String, onLeave: () -> Unit, modifier: Modifier = Modifier, first: Boolean = false) =
    Top(title, if (first) Glyph.CLOSE else Glyph.BACK, if (first) "Close" else "Back", onLeave, modifier, PlanrTheme.type.pageTitle, null)

@Composable
private fun Top(title: String, icon: Glyph, label: String, onLeave: () -> Unit, modifier: Modifier, style: TextStyle, trailing: (@Composable () -> Unit)?) {
    val look = PlanrTheme.look
    GivingRow(
        modifier.fillMaxWidth().heightIn(min = 56.dp),
        lead = { IconAction(icon, label, onLeave) },
        side = trailing,
        gap = 4.dp,
    ) { Text(title, Modifier.semantics { heading() }, style = style, color = look.text) }
}

// ── Frost ───────────────────────────────────────────────────────────────

/** What floats on Glass lets through what is behind it, softened. */
@Stable
class Backdrop internal constructor(internal val picture: GraphicsLayer) {
    internal var at by mutableStateOf(Offset.Zero)
}

/** Null where nothing is see-through, and before Android 12, which can't soften: the frost is denser there. */
@Composable
fun rememberBackdrop(): Backdrop? {
    val picture = rememberGraphicsLayer()
    val softens = PlanrTheme.look.glass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    return remember(picture, softens) { if (softens) Backdrop(picture) else null }
}

/** Goes on what is behind the bar. */
fun Modifier.isBehind(backdrop: Backdrop?): Modifier = if (backdrop == null) this else
    onGloballyPositioned { backdrop.at = it.positionInWindow() }.drawWithContent {
        backdrop.picture.record { this@drawWithContent.drawContent() }
        drawLayer(backdrop.picture)
    }

@Composable
private fun FrostedBox(backdrop: Backdrop?, corner: RoundedCornerShape, modifier: Modifier, content: @Composable () -> Unit) {
    val look = PlanrTheme.look
    val soft = rememberGraphicsLayer()
    var at by remember { mutableStateOf(Offset.Zero) }
    val radius = with(LocalDensity.current) { 14.dp.toPx() }
    val frost = if (backdrop != null) {
        Modifier.onGloballyPositioned { at = it.positionInWindow() }.clip(corner).drawBehind {
            soft.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
            soft.record {
                // The page itself is still there underneath, sharp: this covers it.
                drawRect(look.bg)
                translate(backdrop.at.x - at.x, backdrop.at.y - at.y) { drawLayer(backdrop.picture) }
            }
            drawLayer(soft)
            drawRect(look.bar)
        }
    } else {
        Modifier.clip(corner).background(look.bar.copy(alpha = .96f))
    }
    Box(modifier.shadow(12.dp, corner).then(frost).border(1.dp, look.rim(), corner)) { content() }
}

// ── The bottom bar ──────────────────────────────────────────────────────

/** Four names have to fit beside each other, so in the bar text stops growing here. */
private const val LARGEST_TAB_TEXT = 1.2f
private val TAB_WIDTH = 48.dp

/** Otherwise it is solid, and as wide as the screen. */
val Look.barFloats: Boolean get() = glass || noir

/**
 * The four tabs, always with their names, and +.
 *
 * @param backdrop what Glass shows through it.
 */
@Composable
fun PlanrNavBar(tab: Tab, onTab: (Tab) -> Unit, onAdd: () -> Unit, modifier: Modifier = Modifier, backdrop: Backdrop? = null) {
    val look = PlanrTheme.look
    val phone = LocalDensity.current
    val below = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    CompositionLocalProvider(LocalDensity provides Density(phone.density, phone.fontScale.coerceAtMost(LARGEST_TAB_TEXT))) {
        BoxWithConstraints(modifier.fillMaxWidth()) {
            val screen = maxWidth
            val (left, right) = Tab.entries.take(2) to Tab.entries.drop(2)
            if (look.barFloats && below > 0.dp) FadeAbove(below, Modifier.align(Alignment.BottomCenter))
            when {
                look.glass -> Row(
                    Modifier.align(Alignment.BottomCenter).widthIn(max = 560.dp).padding(start = 12.dp, end = 12.dp, bottom = maxOf(below + 6.dp, 20.dp)),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    FrostedBox(backdrop, RoundedCornerShape(34.dp), Modifier.weight(1f)) {
                        val style = fitted(listOf(Tab.entries), minOf(screen, 560.dp) - 24.dp - 72.dp - 8.dp)
                        Tabs(Tab.entries, tab, onTab, style, Modifier.fillMaxWidth().selectableGroup().padding(4.dp))
                    }
                    Add(onAdd, Modifier.shadow(12.dp, CircleShape).size(64.dp))
                }
                look.noir -> Row(
                    Modifier.align(Alignment.BottomCenter).widthIn(max = 560.dp).padding(start = 12.dp, end = 12.dp, bottom = maxOf(below + 4.dp, 18.dp))
                        .shadow(10.dp, RoundedCornerShape(26.dp)).panel(look, cardFill(), corner = 26.dp)
                        .heightIn(min = 74.dp).selectableGroup().padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val style = fitted(listOf(left, right), (minOf(screen, 560.dp) - 24.dp - 12.dp - 64.dp) / 2)
                    Tabs(left, tab, onTab, style, Modifier.weight(1f))
                    Add(onAdd, Modifier.padding(horizontal = 4.dp).size(56.dp))
                    Tabs(right, tab, onTab, style, Modifier.weight(1f))
                }
                else -> Column(Modifier.fillMaxWidth().background(look.bar), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(look.hairline))
                    Row(
                        Modifier.widthIn(max = WIDEST_CONTENT).heightIn(min = 75.dp).selectableGroup().padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val style = fitted(listOf(left, right), (minOf(screen, WIDEST_CONTENT) - 16.dp - 68.dp) / 2)
                        Tabs(left, tab, onTab, style, Modifier.weight(1f))
                        Add(onAdd, Modifier.padding(horizontal = 6.dp).size(56.dp))
                        Tabs(right, tab, onTab, style, Modifier.weight(1f))
                    }
                    Box(Modifier.height(maxOf(below, 12.dp)))
                }
            }
        }
    }
}

/** A list goes on below a bar that floats. It fades out there, before it gets mixed up with the phone's own [buttons]. */
@Composable
private fun FadeAbove(buttons: Dp, modifier: Modifier) {
    val page = PlanrTheme.look.bg
    val fade = 28.dp
    val high = buttons + fade
    Box(modifier.fillMaxWidth().height(high).background(Brush.verticalGradient(0f to page.copy(alpha = 0f), fade / high to page.copy(alpha = .9f), 1f to page)))
}

/** The names' style, smaller where one of [groups] would not fit into [room] on this phone. */
@Composable
private fun fitted(groups: List<List<Tab>>, room: Dp): TextStyle {
    val style = PlanrTheme.type.tabOn
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(room, style, density) {
        fun fits(s: TextStyle) = with(density) {
            groups.all { g -> g.sumOf { maxOf(measurer.measure(it.title, s, softWrap = false).size.width + 4.dp.roundToPx(), TAB_WIDTH.roundToPx()) } <= room.roundToPx() }
        }
        generateSequence(style) { it.copy(fontSize = it.fontSize * .96f) }.first { fits(it) || it.fontSize.value < 9f }
    }
}

/** Each tab gets the room its name needs, and an equal share of what is left. */
@Composable
private fun Tabs(tabs: List<Tab>, open: Tab, onTab: (Tab) -> Unit, style: TextStyle, modifier: Modifier) {
    Layout({ tabs.forEach { TabItem(it, it == open, style) { onTab(it) } } }, modifier) { items, limits ->
        val wants = items.map { maxOf(it.maxIntrinsicWidth(Constraints.Infinity), TAB_WIDTH.roundToPx()) }
        val spare = limits.maxWidth - wants.sum()
        val widths = wants.map { (it + spare / items.size).coerceAtLeast(0) }
        val placed = items.mapIndexed { i, m -> m.measure(Constraints.fixedWidth(widths[i])) }
        val height = placed.maxOf { it.height }
        layout(limits.maxWidth, height) {
            var x = 0
            placed.forEachIndexed { i, p -> p.placeRelative(x, (height - p.height) / 2); x += widths[i] }
        }
    }
}

@Composable
private fun TabItem(tab: Tab, on: Boolean, style: TextStyle, onClick: () -> Unit) {
    val look = PlanrTheme.look
    val name = @Composable {
        Text(
            tab.title, style = if (on) style else look.type.tab.copy(fontSize = style.fontSize),
            color = if (look.glass && on) Color.White else if (on) look.text else look.muted, softWrap = false,
        )
    }
    val press = Modifier.selectable(on, role = Role.Tab, onClick = onClick)
    if (look.glass) {
        val pill = RoundedCornerShape(28.dp)
        Column(
            Modifier.clip(pill).then(if (on) Modifier.background(Color.White.copy(alpha = .2f)).border(1.dp, Color.White.copy(alpha = .22f), pill) else Modifier)
                .then(press).heightIn(min = 56.dp).padding(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Pic(tab.icon, size = 23.dp, tint = if (on) Color(0xFF6CB8FF) else look.muted, line = !on)
            name()
        }
    } else {
        Column(
            Modifier.clip(RoundedCornerShape(16.dp)).then(press).heightIn(min = 56.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(52.dp, 30.dp).background(if (!on) Color.Transparent else if (look.noir) look.primary else look.track, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Pic(tab.icon, size = 23.dp, tint = if (!on) look.muted else if (look.noir) look.onPrimary else look.text, line = !on) }
            name()
        }
    }
}

@Composable
private fun Add(onClick: () -> Unit, modifier: Modifier) {
    val look = PlanrTheme.look
    val edge = when {
        look.glass -> Brush.verticalGradient(listOf(Color.White.copy(alpha = .5f), Color.White.copy(alpha = 0f)), endY = 60f)
        look.noir && !look.dark -> look.rim()
        else -> null
    }
    Box(
        modifier.clip(CircleShape).background(look.accent).then(if (edge != null) Modifier.border(look.shape.edge, edge, CircleShape) else Modifier)
            .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = "Add to your day" },
        contentAlignment = Alignment.Center,
    ) { Pic(Glyph.ADD, size = 30.dp, tint = look.onAccent) }
}
