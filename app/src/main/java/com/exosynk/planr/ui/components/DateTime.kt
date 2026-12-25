package com.exosynk.planr.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.PlanrTheme
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

/**
 * Picks a day, which closes it.
 *
 * @param none what it is called to have no day, where that is possible.
 * @param earliest days before it can't be picked.
 */
@Composable
fun DateSheet(
    day: LocalDate?,
    today: LocalDate,
    onPick: (LocalDate?) -> Unit,
    onDismiss: () -> Unit,
    title: String = "Date",
    none: String? = "No date",
    earliest: LocalDate? = null,
) {
    val t = TimeText.of(LocalContext.current)
    var open by rememberSaveable { mutableLongStateOf((day ?: today).toEpochDay()) }
    PlanrSheet(title, onDismiss) { close ->
        val pick = { d: LocalDate? -> close { onPick(d) } }
        ChipFlow(Modifier.padding(bottom = 12.dp)) {
            val tomorrow = today.plusDays(1)
            PlanrChip("Today", { pick(today) }, selected = day == today)
            PlanrChip("Tomorrow", { pick(tomorrow) }, selected = day == tomorrow)
            if (none != null) PlanrChip(none, { pick(null) }, selected = day == null)
        }
        PlanrCard(Modifier.roomFor(7), padding = PaddingValues(0.dp)) {
            MonthGrid(
                YearMonth.from(LocalDate.ofEpochDay(open)), day, today, t,
                onSelect = { pick(it) }, onMonth = { open = it.atDay(1).toEpochDay() }, earliest = earliest,
            )
        }
    }
}

/** On a narrow phone a grid comes closer to the sheet's sides than the rest, for the room its [columns] need to be tapped. */
@Composable
private fun Modifier.roomFor(columns: Int, padding: Dp = 0.dp) = bleeds(4.dp + PlanrTheme.look.shape.sheetInset, enough = 48.dp * columns + padding)

/** Sets a time: from its hours and every fifth minute, or by typing it. */
@Composable
fun TimeSheet(time: LocalTime, onPick: (LocalTime) -> Unit, onDismiss: () -> Unit, title: String = "Time") = PlanrSheet(title, onDismiss) { close ->
    val t = TimeText.of(LocalContext.current)
    var hour by rememberSaveable { mutableIntStateOf(time.hour) }
    var minute by rememberSaveable { mutableIntStateOf(time.minute) }
    var typing by rememberSaveable { mutableStateOf(false) }
    // Not while there is something else in the fields than a time.
    var isTime by rememberSaveable { mutableStateOf(true) }
    val set = { close { onPick(LocalTime.of(hour, minute)) } }

    if (typing) {
        TypedTime(hour, minute, t.is24Hour, onDone = set) {
            isTime = it != null
            if (it != null) {
                hour = it.hour
                minute = it.minute
            }
        }
    } else {
        SectionHead("Hour", top = 4.dp)
        if (t.is24Hour) {
            Numbers("Hour", (0..23).toList(), hour) { hour = it }
        } else {
            val half = hour / 12 * 12
            Numbers("Hour", listOf(12) + (1..11), (hour + 11) % 12 + 1) { hour = half + it % 12 }
            Segmented(listOf("AM", "PM"), hour / 12, { hour = hour % 12 + it * 12 }, Modifier.padding(top = 10.dp), role = Role.RadioButton)
        }
        SectionHead("Minute", top = 12.dp)
        Numbers("Minute", (0..55 step 5).toList(), minute, digits = 2) { minute = it }
    }
    PlanrButton(
        if (typing) "Pick the time instead" else "Type the time instead", { typing = !typing; isTime = true },
        Modifier.padding(vertical = 8.dp), kind = ButtonKind.TEXT, icon = if (typing) Glyph.SCHEDULE else Glyph.EDIT,
    )
    PlanrButton("Set ${t.time(LocalTime.of(hour, minute))}", set, wide = true, enabled = isTime)
}

/** Six in a row, one of which can be picked. */
@Composable
private fun Numbers(what: String, numbers: List<Int>, selected: Int, digits: Int = 1, onPick: (Int) -> Unit) {
    val look = PlanrTheme.look
    val shape = RoundedCornerShape(look.shape.chip)
    PlanrCard(Modifier.roomFor(6, 8.dp), padding = PaddingValues(4.dp)) {
        BoxWithConstraints {
            val words = numbers.map { "$it".padStart(digits, '0') }
            val style = fitting(words, look.type.item, maxWidth / 6 - 10.dp)
            Column(Modifier.selectableGroup()) {
                numbers.zip(words).chunked(6).forEach { row ->
                    Row {
                        row.forEach { (n, word) ->
                            val picked = n == selected
                            Box(
                                Modifier.weight(1f).heightIn(min = 50.dp).clip(shape).selectable(picked, role = Role.RadioButton) { onPick(n) }
                                    .semantics { contentDescription = "$what $n" }.padding(horizontal = 3.dp, vertical = 1.dp)
                                    .then(if (picked) Modifier.background(look.primary, shape) else Modifier).clearAndSetSemantics { },
                                contentAlignment = Alignment.Center,
                            ) { Text(word, style = style, color = if (picked) look.onPrimary else look.text) }
                        }
                    }
                }
            }
        }
    }
}

/** [onTyped] gets every time that is typed, and null while it isn't one. */
@Composable
private fun TypedTime(hour: Int, minute: Int, is24Hour: Boolean, onDone: () -> Unit, onTyped: (LocalTime?) -> Unit) {
    val hours = if (is24Hour) 0..23 else 1..12
    var hourText by rememberSaveable { mutableStateOf("${if (is24Hour) hour else (hour + 11) % 12 + 1}") }
    var minuteText by rememberSaveable { mutableStateOf("%02d".format(minute)) }
    var half by rememberSaveable { mutableIntStateOf(hour / 12) }
    val h = { hourText.toIntOrNull()?.takeIf { it in hours } }
    val m = { minuteText.toIntOrNull()?.takeIf { it in 0..59 } }
    fun tell() {
        val typedHour = h()
        val typedMinute = m()
        onTyped(if (typedHour == null || typedMinute == null) null else LocalTime.of(if (is24Hour) typedHour else typedHour % 12 + half * 12, typedMinute))
    }
    val numbers = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PlanrField(
                "Hour", hourText, { hourText = it.filter(Char::isDigit).take(2); tell() }, Modifier.weight(1f),
                error = "From ${hours.first} to ${hours.last}".takeIf { h() == null }, keyboard = numbers, whole = true,
            )
            PlanrField(
                "Minute", minuteText, { minuteText = it.filter(Char::isDigit).take(2); tell() }, Modifier.weight(1f),
                error = "From 0 to 59".takeIf { m() == null }, keyboard = numbers.copy(imeAction = ImeAction.Done),
                actions = KeyboardActions(onDone = { if (h() != null && m() != null) onDone() }), whole = true,
            )
        }
        if (!is24Hour) Segmented(listOf("AM", "PM"), half, { half = it; tell() }, role = Role.RadioButton)
    }
}
