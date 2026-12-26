package com.exosynk.planr.today

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.ui.components.GivingRow
import com.exosynk.planr.ui.components.Pic
import com.exosynk.planr.ui.components.PlanrCard
import com.exosynk.planr.ui.components.DAY_NUMBERS
import com.exosynk.planr.ui.components.Day
import com.exosynk.planr.ui.components.MonthGrid
import com.exosynk.planr.ui.components.asWeekNumber
import com.exosynk.planr.ui.components.canTurn
import com.exosynk.planr.ui.components.dayRoom
import com.exosynk.planr.ui.components.turns
import com.exosynk.planr.time.dayLabel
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

/** The days the picker shows: all of [month], or else the week around [selected]. */
fun daysShown(selected: LocalDate, month: YearMonth?): ClosedRange<LocalDate> {
    if (month != null) return month.atDay(1)..month.atEndOfMonth()
    val monday = selected.with(previousOrSame(DayOfWeek.MONDAY))
    return monday..monday.plusDays(6)
}

/**
 * Which day Today shows, in its week or its month, with dots for how much is planned. Swiping turns
 * them; the buttons of the month, and each day's actions for a screen reader, do the same.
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
    PlanrCard(padding = PaddingValues(0.dp)) {
        Box(Modifier.animateContentSize(look.moves())) {
            if (month != null) MonthGrid(month, selected, today, t, onSelect, onMonth, planned) else Week(selected, today, planned, t, onSelect)
        }
    }
}

@Composable
private fun Week(selected: LocalDate, today: LocalDate, planned: Map<LocalDate, Int>, t: TimeText, onSelect: (LocalDate) -> Unit) {
    val look = PlanrTheme.look
    val turn = { by: Long -> onSelect(selected.plusWeeks(by)) }
    BoxWithConstraints(Modifier.turns(turn)) {
        val days = daysShown(selected, null).start.let { first -> List(7) { first.plusDays(it.toLong()) } }
        val names = days.map { it.dayOfWeek.getDisplayName(NameStyle.SHORT, t.locale) }
        val small = fitting(names, look.type.small, dayRoom(maxWidth))
        val number = fitting(DAY_NUMBERS, look.type.cardTitle.asWeekNumber, dayRoom(maxWidth))
        Row {
            days.forEachIndexed { i, d ->
                val count = planned[d] ?: 0
                Day(
                    d, names[i], dayLabel(d, today, d == selected, count, t.locale), d == selected, d == today, count,
                    78.dp, small, number, Modifier.canTurn("week", turn),
                ) { onSelect(d) }
            }
        }
    }
}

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
