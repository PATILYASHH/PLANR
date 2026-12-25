package com.exosynk.planr.today

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.ui.components.GivingRow
import com.exosynk.planr.ui.components.IconAction
import com.exosynk.planr.ui.components.Pic
import com.exosynk.planr.ui.components.PlanrCard
import com.exosynk.planr.ui.components.fitting
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.PlanrTheme
import com.exosynk.planr.ui.theme.moves
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as NameStyle
import java.time.temporal.TemporalAdjusters.previousOrSame
import java.util.Locale

/** The days the picker shows: all of [month], or else the week around [selected]. */
fun daysShown(selected: LocalDate, month: YearMonth?): ClosedRange<LocalDate> {
    if (month != null) return month.atDay(1)..month.atEndOfMonth()
    val monday = selected.with(previousOrSame(DayOfWeek.MONDAY))
    return monday..monday.plusDays(6)
}

/**
 * Which day Today shows, with dots for how much is planned. Swiping turns the week or the month;
 * the buttons of the month, and each day's actions for a screen reader, do the same.
 *
 * @param month the month that is open, or null for just the week.
 */
@Composable
fun DayPicker(
    selected: LocalDate,
    today: LocalDate,
    month: YearMonth?,
    planned: Map<LocalDate, Int>,
    t: TimeText,
    onSelect: (LocalDate) -> Unit,
    onMonth: (YearMonth?) -> Unit,
) {
    val look = PlanrTheme.look
    val turn = { by: Long -> if (month != null) onMonth(month.plusMonths(by)) else onSelect(selected.plusWeeks(by)) }
    val latestTurn by rememberUpdatedState(turn)
    val thisMonth = YearMonth.from(today)

    GivingRow(
        Modifier.fillMaxWidth().padding(start = 4.dp),
        side = {
            Row {
                if (selected != today || (month != null && month != thisMonth)) {
                    DateLink("Today", null) {
                        onSelect(today)
                        if (month != null) onMonth(thisMonth)
                    }
                }
                if (month == null) DateLink("Month", Glyph.EXPAND) { onMonth(YearMonth.from(selected)) }
                else DateLink("Week", Glyph.COLLAPSE) { onMonth(null) }
            }
        },
    ) {
        val date = DateTimeFormatter.ofPattern(if (selected.year == today.year) "EEEE, d MMMM" else "EEEE, d MMMM yyyy", t.locale)
        Text(selected.format(date), Modifier.padding(vertical = 4.dp), style = look.type.item, color = look.muted)
    }
    PlanrCard(
        Modifier.pointerInput(Unit) {
            var way = 0f
            detectHorizontalDragGestures(
                onDragStart = { way = 0f },
                onDragEnd = { if (way < -72.dp.toPx()) latestTurn(1) else if (way > 72.dp.toPx()) latestTurn(-1) },
            ) { _, by -> way += by }
        },
        padding = PaddingValues(0.dp),
    ) {
        BoxWithConstraints(Modifier.animateContentSize(look.moves())) {
            // Room for words in a seventh of the card, inside the mark around the picked day.
            val room = maxWidth / 7 - 10.dp
            val what = if (month != null) "month" else "week"
            val actions = listOf(
                CustomAccessibilityAction("Previous $what") { turn(-1); true },
                CustomAccessibilityAction("Next $what") { turn(1); true },
            )

            @Composable
            fun RowScope.day(d: LocalDate, name: String?, height: Dp, small: TextStyle, number: TextStyle) {
                val count = planned[d] ?: 0
                Day(
                    d, name, dayLabel(d, today, d == selected, count, t.locale), d == selected, d == today, count, height, small, number,
                    Modifier.semantics { customActions = actions },
                ) { onSelect(d) }
            }

            if (month == null) {
                val week = daysShown(selected, null).start.let { first -> List(7) { first.plusDays(it.toLong()) } }
                val names = week.map { it.dayOfWeek.getDisplayName(NameStyle.SHORT, t.locale) }
                val small = fitting(names, look.type.small, room)
                val number = fitting(NUMBERS, look.type.cardTitle.copy(fontSize = 18.sp, lineHeight = 21.sp), room)
                Row { week.forEachIndexed { i, d -> day(d, names[i], 78.dp, small, number) } }
            } else {
                Column(Modifier.padding(bottom = 4.dp)) {
                    Month(month, t.locale, { turn(-1) }, { turn(1) })
                    val letters = DayOfWeek.entries.map { it.getDisplayName(NameStyle.NARROW, t.locale) }
                    val small = fitting(letters, look.type.small, room)
                    // Every day says which one it is.
                    Row(Modifier.clearAndSetSemantics { }) {
                        letters.forEach { Text(it, Modifier.weight(1f), style = small, color = look.muted, textAlign = TextAlign.Center) }
                    }
                    val number = fitting(NUMBERS, look.type.item, room)
                    val first = daysShown(month.atDay(1), null).start
                    for (monday in generateSequence(first) { it.plusWeeks(1) }.takeWhile { !it.isAfter(month.atEndOfMonth()) }) {
                        Row {
                            for (i in 0L..6) {
                                val d = monday.plusDays(i)
                                if (YearMonth.from(d) == month) day(d, null, 50.dp, small, number) else Box(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

private val NUMBERS = (1..31).map { "$it" }

@Composable
private fun DateLink(text: String, icon: Glyph?, onClick: () -> Unit) {
    val look = PlanrTheme.look
    Row(
        Modifier.clip(RoundedCornerShape(look.shape.button)).clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp).widthIn(min = 48.dp).padding(start = 8.dp, end = if (icon == null) 8.dp else 4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = look.type.button, color = look.link)
        if (icon != null) Pic(icon, size = 22.dp, tint = look.link)
    }
}

@Composable
private fun Month(month: YearMonth, locale: Locale, onPrevious: () -> Unit, onNext: () -> Unit) {
    val look = PlanrTheme.look
    Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconAction(Glyph.PREVIOUS, "Previous month", onPrevious)
        Text(
            month.format(DateTimeFormatter.ofPattern("MMMM yyyy", locale)),
            Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            style = look.type.cardTitle, color = look.text, textAlign = TextAlign.Center,
        )
        IconAction(Glyph.NEXT, "Next month", onNext)
    }
}

/** One day. All of its seventh of the card can be tapped; the mark around the picked one is a little smaller. */
@Composable
private fun RowScope.Day(
    d: LocalDate, name: String?, spoken: String, selected: Boolean, isToday: Boolean, planned: Int,
    height: Dp, small: TextStyle, number: TextStyle, modifier: Modifier, onClick: () -> Unit,
) {
    val look = PlanrTheme.look
    val shape = RoundedCornerShape(if (look.noir) 16.dp else 18.dp)
    val quiet = if (selected) look.onPrimary else look.muted
    Box(
        modifier.weight(1f).clip(shape).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = spoken },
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
            Row(Modifier.height(5.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(planned.coerceAtMost(3)) { Box(Modifier.size(5.dp).background(quiet, CircleShape)) }
            }
        }
    }
}
