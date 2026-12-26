package com.exosynk.planr.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutModifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.Hue
import com.exosynk.planr.ui.theme.PlanrTheme
import kotlin.math.roundToInt

/**
 * [lead], then [content] in the room that is left, then [side]. Large text may need more room than
 * that: [side] then goes below, and if that isn't enough [lead] goes above. Words are never cut
 * off, nor broken in the middle as long as they fit on a line at all.
 *
 * @param atTop puts [lead] beside the first line of a longer text instead of its middle.
 */
@Composable
internal fun GivingRow(
    modifier: Modifier = Modifier,
    lead: (@Composable () -> Unit)? = null,
    side: (@Composable () -> Unit)? = null,
    gap: Dp = 8.dp,
    atTop: Boolean = false,
    content: @Composable () -> Unit,
) {
    Layout(listOf(content, lead ?: {}, side ?: {}), modifier) { (contents, leads, sides), limits ->
        val width = limits.maxWidth
        val space = gap.roundToPx()
        val any = limits.copy(minWidth = 0, minHeight = 0)
        val main = contents.single()
        val leading = leads.firstOrNull()?.measure(any)
        val sideWidth = sides.firstOrNull()?.maxIntrinsicWidth(Constraints.Infinity)?.coerceAtMost(width)
        val widestWord = main.minIntrinsicWidth(Constraints.Infinity)
        val comfortable = maxOf(widestWord, minOf(main.maxIntrinsicWidth(Constraints.Infinity), width * 2 / 5))

        val leadRoom = if (leading != null) leading.width + space else 0
        val sideRoom = if (sideWidth != null) sideWidth + space else 0
        val sideBeside = width - leadRoom - sideRoom >= comfortable
        val leadBeside = width - leadRoom - (if (sideBeside) sideRoom else 0) >= widestWord

        val start = if (leadBeside) leadRoom else 0
        val room = (width - start - (if (sideBeside) sideRoom else 0)).coerceAtLeast(0)
        val placed = main.measure(Constraints(minWidth = room, maxWidth = room))
        val aside = sides.firstOrNull()?.measure(any.copy(maxWidth = if (sideBeside) sideWidth!! else width - start))

        val above = if (leading != null && !leadBeside) leading.height else 0
        val line = maxOf(placed.height, leading?.height?.takeIf { leadBeside } ?: 0, aside?.height?.takeIf { sideBeside } ?: 0)
        val below = if (aside != null && !sideBeside) aside.height else 0
        val height = (above + line + below).coerceAtLeast(limits.minHeight)
        val top = above + (height - above - line - below) / 2
        layout(width, height) {
            leading?.placeRelative(0, if (!leadBeside) 0 else if (atTop) top else top + (line - leading.height) / 2)
            placed.placeRelative(start, top + (line - placed.height) / 2)
            aside?.let { if (sideBeside) it.placeRelative(width - it.width, top + (line - it.height) / 2) else it.placeRelative(start, top + line) }
        }
    }
}

/**
 * For a [text] in a [GivingRow]. When Compose is asked how narrow a text can be, it counts on a line
 * break after a hyphen. Android never breaks there, and cuts through the word instead.
 */
@Composable
internal fun Modifier.wholeWords(text: String, style: TextStyle): Modifier {
    if ('-' !in text) return this
    val measurer = rememberTextMeasurer()
    val widest = remember(text, style, measurer) { text.split(' ', '\n').maxOf { measurer.measure(it, style, softWrap = false).size.width } }
    return this then object : LayoutModifier {
        override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult =
            measurable.measure(constraints).let { layout(it.width, it.height) { it.placeRelative(0, 0) } }

        override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int): Int =
            maxOf(widest, measurable.minIntrinsicWidth(height))
    }
}

/** What is in the cards below it. */
@Composable
fun SectionHead(text: String, modifier: Modifier = Modifier, warn: Boolean = false, top: Dp = 20.dp, trailing: (@Composable () -> Unit)? = null) {
    val look = PlanrTheme.look
    GivingRow(modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = top, bottom = 8.dp).heightIn(min = 24.dp), side = trailing) {
        Text(text, Modifier.semantics { heading() }, style = look.type.section, color = if (warn) look.danger else look.text)
    }
}

/** Between two rows of a card. */
@Composable
fun RowLine() = Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp).background(PlanrTheme.look.hairline))

/** A piece of a row's second line. [dot] is the colour of the list that [text] names. */
class Bit(val text: String, val dot: Hue? = null, val warn: Boolean = false)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailLine(vararg bits: Bit) {
    val look = PlanrTheme.look
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        bits.forEach { bit ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (bit.dot != null) HueDot(bit.dot)
                Text(bit.text, style = look.type.detail, color = if (bit.warn) look.danger else look.muted)
            }
        }
    }
}

/**
 * How wide the times beside a card's rows are, so that the rows line up. Null when they would take
 * too much of the screen, as 12-hour times in large text do: rows then put their time above their name.
 */
@Composable
fun timeColumn(times: List<String>): Dp? {
    val measurer = rememberTextMeasurer()
    val style = PlanrTheme.type.time
    val density = LocalDensity.current
    return remember(times, style, density) {
        val widest = times.maxOfOrNull { measurer.measure(it, style, softWrap = false).size.width } ?: 0
        (with(density) { widest.toDp() } + 1.dp).coerceAtLeast(40.dp).takeIf { it <= 88.dp }
    }
}

/** [style], made smaller until each of [words] fits into [room] on one line. For what has only so much room, like a day in a week. */
@Composable
internal fun fitting(words: List<String>, style: TextStyle, room: Dp): TextStyle {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(words, style, room, density) {
        with(density) {
            generateSequence(style) { it.copy(fontSize = it.fontSize * .95f) }
                .first { s -> s.fontSize.toPx() < 9.dp.toPx() || words.all { measurer.measure(it, s, softWrap = false).size.width <= room.toPx() } }
        }
    }
}

/**
 * One thing in a card: a reminder, an event, an alarm. A screen reader hears the whole row as one
 * sentence; [lead] and [menu] stay controls of their own, and what is in the menu is also among
 * the row's actions.
 *
 * @param time may be empty, to keep its place in the column.
 * @param timeWidth from [timeColumn]; without it the time goes above the name.
 * @param big makes the time what stands out, as an alarm's; faint when it is [Big.QUIET].
 * @param done strikes the title through; [detail] says it in words.
 * @param name what the menu is of, where the title alone doesn't tell.
 */
@Composable
fun ItemRow(
    title: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    time: String? = null,
    timeWidth: Dp? = null,
    lead: (@Composable () -> Unit)? = null,
    detail: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    menu: List<MenuItem> = emptyList(),
    big: Big? = null,
    done: Boolean = false,
    name: String = title,
) {
    val look = PlanrTheme.look
    val beside = time != null && timeWidth != null
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier.semantics(mergeDescendants = true) {})
            .semantics { if (menu.isNotEmpty()) customActions = menu.map { CustomAccessibilityAction(it.label) { it.onClick(); true } } }
            .heightIn(min = if (big != null) 84.dp else 64.dp)
            .padding(start = if (lead != null && !beside) 8.dp else 16.dp, end = if (menu.isEmpty()) 14.dp else 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (beside) Box(Modifier.width(timeWidth!!)) { if (time!!.isNotEmpty()) Text(time, style = look.type.time, color = look.muted) }
        GivingRow(
            Modifier.weight(1f).padding(start = if (!beside) 0.dp else if (lead == null) 12.dp else 4.dp),
            lead = lead?.let { { Box(Modifier.width(48.dp), contentAlignment = Alignment.Center) { it() } } },
            side = trailing,
            gap = 6.dp,
        ) {
            Column(Modifier.padding(vertical = 4.dp)) {
                if (time != null && !beside) {
                    val style = when (big) {
                        Big.LOUD -> look.type.clock
                        Big.QUIET -> look.type.clockOff
                        null -> look.type.time
                    }
                    Text(time, style = style, color = if (big == Big.LOUD) look.text else look.muted)
                }
                Text(
                    title, Modifier.wholeWords(title, look.type.item), style = look.type.item, color = if (done) look.muted else look.text,
                    textDecoration = if (done) TextDecoration.LineThrough else null,
                )
                detail?.invoke()
            }
        }
        if (menu.isNotEmpty()) MoreMenu(name, menu)
    }
}

/** How a time that stands out is drawn. */
enum class Big { LOUD, QUIET }

/** A choice: what it is and what is set. Tapping it opens the options. */
@Composable
fun PickRow(
    label: String, value: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, big: Boolean = false, lead: (@Composable () -> Unit)? = null,
) {
    val look = PlanrTheme.look
    Row(
        modifier.fillMaxWidth().clickable(enabled, role = Role.Button, onClick = onClick).fade(enabled)
            .heightIn(min = 56.dp).padding(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GivingRow(
            Modifier.weight(1f), lead = lead, side = { Text(value, style = if (big) look.type.clock else look.type.value, color = if (big) look.text else look.muted) },
            gap = if (lead == null) 16.dp else 14.dp,
        ) {
            Text(label, style = look.type.item, color = look.text)
        }
        Pic(Glyph.NEXT, Modifier.padding(start = 4.dp), tint = look.muted)
    }
}

/** Something that is on or off. The whole row is the switch. */
@Composable
fun SwitchRow(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    enabled: Boolean = true,
    lead: (@Composable () -> Unit)? = null,
) {
    val look = PlanrTheme.look
    GivingRow(
        modifier.fillMaxWidth().toggleable(checked, enabled, Role.Switch, onChange).fade(enabled)
            .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        lead = lead,
        side = { SwitchTrack(checked) },
        gap = 14.dp,
    ) {
        Column {
            Text(label, Modifier.wholeWords(label, look.type.item), style = look.type.item, color = look.text)
            if (detail != null) Text(detail, style = look.type.detail, color = look.muted)
        }
    }
}

/** How much of something, in steps of 5%. */
@Composable
fun LevelRow(label: String, percent: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier, least: Int = 0) =
    SliderRow(label, percent, onChange, least..100, 5, { "$it%" }, modifier)

/**
 * A number in [range], in steps of [step].
 *
 * @param said a number in words, such as "150 m".
 * @param ends writes the least and the most below the slider, where nobody can guess them.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SliderRow(
    label: String, value: Int, onChange: (Int) -> Unit, range: IntRange, step: Int, said: (Int) -> String, modifier: Modifier = Modifier, ends: Boolean = false,
) {
    val look = PlanrTheme.look
    // On Glass, blue on a grey card is hard to see.
    val ink = if (look.glass) look.text else look.primary
    Column(modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = if (ends) 14.dp else 4.dp)) {
        GivingRow(
            Modifier.fillMaxWidth().clearAndSetSemantics { }, gap = 16.dp,
            side = { Text(said(value), style = if (ends) look.type.strong else look.type.value, color = if (ends) look.text else look.muted) },
        ) { Text(label, style = look.type.item, color = look.text) }
        Slider(
            value.toFloat(), { onChange((it / step).roundToInt() * step) },
            Modifier.fillMaxWidth().height(48.dp).semantics { contentDescription = label; stateDescription = said(value) },
            valueRange = range.first.toFloat()..range.last.toFloat(), steps = (range.last - range.first) / step - 1,
            // As high as what can be touched around it.
            thumb = { Box(Modifier.size(24.dp, 48.dp), contentAlignment = Alignment.Center) { Box(Modifier.size(24.dp).background(ink, CircleShape)) } },
            track = {
                val at = (value - range.first) / (range.last - range.first).toFloat()
                Canvas(Modifier.fillMaxWidth().height(6.dp)) {
                    val middle = size.height / 2
                    drawLine(look.outline, Offset(0f, middle), Offset(size.width, middle), 4.dp.toPx(), StrokeCap.Round)
                    if (at > 0) drawLine(ink, Offset(0f, middle), Offset(size.width * at, middle), 6.dp.toPx(), StrokeCap.Round)
                }
            },
        )
        if (ends) {
            Row(Modifier.fillMaxWidth().clearAndSetSemantics { }, Arrangement.SpaceBetween) {
                listOf(range.first, range.last).forEach { Text(said(it), style = look.type.detail, color = look.muted) }
            }
        }
    }
}

/**
 * Opens something else: a page, a form, another app.
 *
 * @param hue the colour of its tile, or null for a plain one.
 * @param close for a long list, that should fit on a screen.
 */
@Composable
fun NavRow(
    icon: Glyph, hue: Hue?, title: String, detail: String?, onClick: () -> Unit, modifier: Modifier = Modifier, end: Glyph = Glyph.NEXT, close: Boolean = false,
) {
    val look = PlanrTheme.look
    val room = if (close) 6.dp else 10.dp
    Row(
        modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = if (!close) 64.dp else if (detail != null) 60.dp else 56.dp).padding(start = 16.dp, end = 12.dp, top = room, bottom = room),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GivingRow(Modifier.weight(1f), lead = { HueTile(icon, hue) }, gap = 14.dp) {
            Column {
                Text(title, Modifier.wholeWords(title, look.type.item), style = look.type.item, color = look.text)
                if (detail != null) Text(detail, style = look.type.detail, color = look.muted)
            }
        }
        Pic(end, Modifier.padding(start = 4.dp), tint = look.muted)
    }
}
