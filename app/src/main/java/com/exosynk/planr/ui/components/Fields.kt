package com.exosynk.planr.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.exosynk.planr.ui.theme.PlanrTheme

/**
 * A text field with its name above it, which stays when something is typed.
 *
 * @param lines how many to show at first. It grows with what is typed; at 1 that stays free of line breaks.
 * @param error what is wrong with what was typed, in words.
 * @param whole selects what is in it when it is tapped, to be typed over.
 */
@Composable
fun PlanrField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    lines: Int = 1,
    error: String? = null,
    keyboard: KeyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    actions: KeyboardActions = KeyboardActions.Default,
    trailing: (@Composable () -> Unit)? = null,
    whole: Boolean = false,
) {
    val look = PlanrTheme.look
    val touch = remember { MutableInteractionSource() }
    val focused by touch.collectIsFocusedAsState()
    // The cursor starts after text that is already there.
    var typed by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    val shown = if (typed.text == value) typed else TextFieldValue(value, TextRange(value.length))
    LaunchedEffect(focused) { if (whole && focused) typed = shown.copy(selection = TextRange(0, shown.text.length)) }
    val shape = RoundedCornerShape(look.shape.control)
    val edge = when {
        error != null -> look.danger
        focused -> look.link
        else -> look.outline
    }
    val style = look.type.value.copy(fontSize = 17.sp, fontWeight = look.type.item.fontWeight, color = look.text)
    BasicTextField(
        value = shown,
        onValueChange = {
            // Same length, so the cursor stays where it is.
            typed = if (lines == 1) it.copy(text = it.text.replace('\n', ' ')) else it
            if (typed.text != value) onValueChange(typed.text)
        },
        modifier = modifier.fillMaxWidth().semantics { if (error != null) error(error) },
        textStyle = style,
        minLines = lines,
        keyboardOptions = if (lines == 1 && keyboard.imeAction == ImeAction.Unspecified) keyboard.copy(imeAction = ImeAction.Next) else keyboard,
        keyboardActions = actions,
        interactionSource = touch,
        cursorBrush = SolidColor(look.link),
    ) { words ->
        Column {
            Text(label, Modifier.padding(start = 4.dp, end = 4.dp, bottom = 6.dp), style = look.type.label, color = look.muted)
            Row(
                Modifier.fillMaxWidth()
                    .background(if (look.glass) look.track.copy(alpha = .10f) else if (LocalOnSheet.current) look.bg else look.card, shape)
                    .border(if (focused || error != null) look.shape.controlEdge else look.shape.edge, edge, shape)
                    .heightIn(min = 56.dp).padding(start = 16.dp, end = if (trailing == null) 16.dp else 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f).padding(vertical = 12.dp)) {
                    if (value.isEmpty() && placeholder.isNotEmpty()) Text(placeholder, style = style, color = look.muted)
                    words()
                }
                trailing?.invoke()
            }
            if (error != null) Text(error, Modifier.padding(horizontal = 4.dp, vertical = 6.dp), style = look.type.detail, color = look.danger)
        }
    }
}
