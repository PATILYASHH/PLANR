package com.exosynk.planr.routine

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.exosynk.planr.ui.components.GivingRow
import com.exosynk.planr.ui.components.HueTile
import com.exosynk.planr.ui.components.IconAction
import com.exosynk.planr.ui.components.Pic
import com.exosynk.planr.ui.components.wholeWords
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.Hue
import com.exosynk.planr.ui.theme.PlanrTheme

// The rows that a routine's form and its pages are made of.

/** A condition or a step: tapping it changes it, and the cross takes it out. Null [onChange]: there is nothing about it to change. */
@Composable
internal fun PartRow(icon: Glyph, hue: Hue?, text: RowText, onChange: (() -> Unit)?, onRemove: () -> Unit) {
    val look = PlanrTheme.look
    Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        GivingRow(
            Modifier.weight(1f)
                .then(if (onChange != null) Modifier.clickable(role = Role.Button, onClick = onChange) else Modifier.semantics(mergeDescendants = true) { })
                .heightIn(min = 62.dp).padding(start = 16.dp, top = 6.dp, bottom = 6.dp),
            lead = { HueTile(icon, hue) }, gap = 14.dp,
        ) { Words(text.title, text.detail, missing = text.missing) }
        IconAction(Glyph.CLOSE, "Remove: ${text.title}", onRemove, tint = look.muted)
    }
}

/** Below them: where the next one is added. */
@Composable
internal fun AddRow(text: String, onClick: () -> Unit) {
    val look = PlanrTheme.look
    GivingRow(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 62.dp).padding(horizontal = 16.dp, vertical = 6.dp),
        lead = { Box(Modifier.size(40.dp).background(look.primary, RoundedCornerShape(look.shape.tile)), Alignment.Center) { Pic(Glyph.ADD, tint = look.onPrimary) } },
        gap = 14.dp,
    ) { Text(text, style = look.type.strong, color = look.text) }
}

/** One of several to choose from in a card, with its picture at the end. */
@Composable
internal fun PickOne(title: String, detail: String?, selected: Boolean, tile: Pair<Glyph, Hue>? = null, onPick: () -> Unit) {
    val look = PlanrTheme.look
    GivingRow(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onPick)
            .heightIn(min = 56.dp).padding(start = 16.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
        lead = { Pic(if (selected) Glyph.CHECK_CIRCLE else Glyph.RADIO_EMPTY, tint = if (selected) look.link else look.outline) },
        side = tile?.let { (icon, hue) -> { HueTile(icon, hue, 36.dp) } },
        gap = 14.dp,
    ) { Words(title, detail) }
}

/** What a row says: its name, and more about it below. */
@Composable
internal fun Words(title: String, detail: String?, missing: Boolean = false) {
    val look = PlanrTheme.look
    Column {
        Text(title, Modifier.wholeWords(title, look.type.item), style = look.type.item, color = if (missing) look.danger else look.text)
        if (detail != null) Text(detail, style = look.type.detail, color = look.muted)
    }
}
