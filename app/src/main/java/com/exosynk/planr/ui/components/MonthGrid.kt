package com.exosynk.planr.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.time.dayLabel
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.PlanrTheme
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as NameStyle
import java.time.temporal.TemporalAdjusters.previousOrSame

/**
 * A month, with a row for each week from Monday on. Swiping turns it; its buttons, and each day's
 * actions for a screen reader, do the same.
 *
 * @param planned how much there is on each day, as dots; null where that isn't what it is for.
 * @param earliest days before it can't be picked.
 */
@Composable
fun MonthGrid(
    month: YearMonth,
    selected: LocalDate?,
    today: LocalDate,
    t: TimeText,
    onSelect: (LocalDate) -> Unit,
    onMonth: (YearMonth) -> Unit,
    planned: Map<LocalDate, Int>? = null,
    earliest: LocalDate? = null,
) {
    val look = PlanrTheme.look
    val turn = { by: Long -> onMonth(month.plusMonths(by)) }
    BoxWithConstraints(Modifier.turns(turn)) {
        val room = dayRoom(maxWidth)
        Column(Modifier.padding(bottom = 4.dp)) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconAction(Glyph.PREVIOUS, "Previous month", { turn(-1) })
                Text(
                    month.format(DateTimeFormatter.ofPattern("MMMM yyyy", t.locale)),
                    Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                    style = look.type.cardTitle, color = look.text, textAlign = TextAlign.Center,
                )
                IconAction(Glyph.NEXT, "Next month", { turn(1) })
            }
            val letters = DayOfWeek.entries.map { it.getDisplayName(NameStyle.NARROW, t.locale) }
            val small = fitting(letters, look.type.small, room)
            // Every day says which one it is.
            Row(Modifier.clearAndSetSemantics { }) {
                letters.forEach { Text(it, Modifier.weight(1f), style = small, color = look.muted, textAlign = TextAlign.Center) }
            }
            val number = fitting(DAY_NUMBERS, look.type.item, room)
            val turning = Modifier.canTurn("month", turn)
            val first = month.atDay(1).with(previousOrSame(DayOfWeek.MONDAY))
            for (monday in generateSequence(first) { it.plusWeeks(1) }.takeWhile { !it.isAfter(month.atEndOfMonth()) }) {
                Row {
                    for (i in 0L..6) {
                        val d = monday.plusDays(i)
                        if (YearMonth.from(d) != month) Box(Modifier.weight(1f)) else {
                            val count = planned?.let { it[d] ?: 0 }
                            Day(
                                d, null, dayLabel(d, today, d == selected, count, t.locale), d == selected, d == today, count,
                                50.dp, small, number, turning, enabled = earliest == null || !d.isBefore(earliest),
                            ) { onSelect(d) }
                        }
                    }
                }
            }
        }
    }
}

internal val DAY_NUMBERS = (1..31).map { "$it" }

/** Room for words in a seventh of [width], inside the mark around the picked day. */
internal fun dayRoom(width: Dp): Dp = width / 7 - 10.dp

/** The next week or month comes in from where reading goes on. */
@Composable
internal fun Modifier.turns(turn: (Long) -> Unit): Modifier {
    val latest by rememberUpdatedState(turn)
    val on = if (LocalLayoutDirection.current == LayoutDirection.Ltr) -1f else 1f
    return pointerInput(on) {
        var way = 0f
        detectHorizontalDragGestures(
            onDragStart = { way = 0f },
            onDragEnd = { if (way * on > 72.dp.toPx()) latest(1) else if (way * on < -72.dp.toPx()) latest(-1) },
        ) { _, by -> way += by }
    }
}

/** What [turns] does, among a day's actions for a screen reader. */
internal fun Modifier.canTurn(what: String, turn: (Long) -> Unit) = semantics {
    customActions = listOf(
        CustomAccessibilityAction("Previous $what") { turn(-1); true },
        CustomAccessibilityAction("Next $what") { turn(1); true },
    )
}

/** One day. All of its seventh of the card can be tapped; the mark around the picked one is a little smaller. */
@Composable
internal fun RowScope.Day(
    d: LocalDate, name: String?, spoken: String, selected: Boolean, isToday: Boolean, planned: Int?,
    height: Dp, small: TextStyle, number: TextStyle, modifier: Modifier, enabled: Boolean = true, onClick: () -> Unit,
) {
    val look = PlanrTheme.look
    val shape = RoundedCornerShape(if (look.noir) 16.dp else 18.dp)
    val quiet = if (selected) look.onPrimary else look.muted
    Box(
        modifier.weight(1f).clip(shape).clickable(enabled, role = Role.Button, onClick = onClick).semantics { contentDescription = spoken }.fade(enabled),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.fillMaxWidth().heightIn(min = height).padding(horizontal = 3.dp, vertical = if (name != null) 5.dp else 1.dp)
                .then(
                    when {
                        selected -> Modifier.background(look.primary, shape)
                        isToday -> Modifier.border(1.6.dp, look.link, shape)
                        else -> Modifier
                    },
                )
                .padding(vertical = 4.dp).clearAndSetSemantics { },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
        ) {
            if (name != null) Text(name, style = small, color = quiet)
            Text("${d.dayOfMonth}", style = number, color = if (selected) look.onPrimary else look.text)
            if (planned != null) {
                Row(Modifier.height(5.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    repeat(planned.coerceAtMost(3)) { Box(Modifier.size(5.dp).background(quiet, CircleShape)) }
                }
            }
        }
    }
}

/** A day's number where it is drawn large, in a week. */
internal val TextStyle.asWeekNumber: TextStyle get() = copy(fontSize = 18.sp, lineHeight = 21.sp)
