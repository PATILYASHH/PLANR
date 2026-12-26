package com.exosynk.planr.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.time.dayBit
import com.exosynk.planr.ui.theme.PlanrTheme
import java.time.DayOfWeek
import java.time.format.TextStyle

/**
 * Which days something is on, in words and as a button for each day.
 *
 * @param mask a [dayBit] for each day.
 */
@Composable
fun DaysRow(label: String, mask: Int, onChange: (Int) -> Unit) {
    val look = PlanrTheme.look
    val t = TimeText.of(LocalContext.current)
    val days = DayOfWeek.entries
    val words = remember(t.locale) { days.map { it.getDisplayName(TextStyle.SHORT, t.locale) } }
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 12.dp)) {
        GivingRow(
            Modifier.fillMaxWidth().padding(bottom = 6.dp).semantics(mergeDescendants = true) { },
            side = { Text(t.days(mask), style = look.type.value, color = look.muted) }, gap = 16.dp,
        ) { Text(label, style = look.type.item, color = look.text) }
        // Closer to the card's sides than the words, for the room that seven buttons need.
        BoxWithConstraints(Modifier.bleeds(12.dp, enough = 54.dp * 7)) {
            val measurer = rememberTextMeasurer()
            val widest = with(LocalDensity.current) { words.maxOf { measurer.measure(it, look.type.label, softWrap = false).size.width }.toDp() }
            val columns = listOf(7, 4, 3, 2).firstOrNull { maxWidth / it >= maxOf(48.dp, widest + 12.dp) } ?: 1
            Column {
                days.zip(words).chunked(columns).forEach { row ->
                    Row {
                        row.forEach { (day, word) ->
                            val on = mask and dayBit(day) != 0
                            val shape = RoundedCornerShape(look.shape.chip.coerceAtMost(16.dp))
                            Box(
                                Modifier.weight(1f).clip(shape).toggleable(on, role = Role.Checkbox) { onChange(mask xor dayBit(day)) }
                                    .semantics { contentDescription = day.getDisplayName(TextStyle.FULL, t.locale) }
                                    .padding(2.dp).heightIn(min = 44.dp)
                                    .then(if (on) Modifier.background(look.primary, shape) else Modifier.border(1.2.dp, look.outline, shape))
                                    .clearAndSetSemantics { },
                                contentAlignment = Alignment.Center,
                            ) { Text(word, style = look.type.label, color = if (on) look.onPrimary else look.text) }
                        }
                        if (row.size < columns) Spacer(Modifier.weight((columns - row.size).toFloat()))
                    }
                }
            }
        }
    }
}
