package com.exosynk.planr.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.data.ThemeMode
import com.exosynk.planr.data.ThemeStyle
import com.exosynk.planr.ui.components.GivingRow
import com.exosynk.planr.ui.components.Pic
import com.exosynk.planr.ui.components.PlanrCard
import com.exosynk.planr.ui.components.Segmented
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.PlanrTheme
import com.exosynk.planr.ui.theme.lookFor

/** The three themes, and whether they are light or dark. What is picked shows at once. */
@Composable
fun ThemePicker() {
    val look = PlanrTheme.look
    val store = PlanrApp.instance.settings
    val settings by store.state.collectAsState()
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ThemeStyle.entries.forEach { style -> ThemeCard(style, style == settings.themeStyle) { store.edit { it.copy(themeStyle = style) } } }
    }
    if (settings.themeStyle == ThemeStyle.GLASS) {
        Text(
            "Glass is always dark. Your light or dark choice is kept for the other themes.",
            Modifier.padding(start = 4.dp, end = 4.dp, top = 12.dp), style = look.type.detail, color = look.muted,
        )
    } else {
        Segmented(
            ThemeMode.entries.map { it.title }, settings.themeMode.ordinal, { i -> store.edit { it.copy(themeMode = ThemeMode.entries[i]) } },
            Modifier.padding(top = 12.dp), icons = listOf(Glyph.BRIGHTNESS_AUTO, Glyph.LIGHT, Glyph.DARK), role = Role.RadioButton,
        )
    }
}

@Composable
private fun ThemeCard(style: ThemeStyle, picked: Boolean, onPick: () -> Unit) {
    val look = PlanrTheme.look
    PlanrCard(
        Modifier.semantics { selected = picked; role = Role.RadioButton },
        onClick = onPick, selected = picked, padding = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
    ) {
        GivingRow(
            Modifier.fillMaxWidth().heightIn(min = 54.dp),
            lead = { Swatch(style) },
            side = { if (picked) Pic(Glyph.CHECK_CIRCLE, size = 26.dp, tint = look.link) else Pic(Glyph.RADIO_EMPTY, size = 26.dp, tint = look.outline) },
            gap = 14.dp,
        ) {
            Column {
                Text(style.title, style = look.type.cardTitle, color = look.text)
                Text(style.blurb, style = look.type.detail, color = look.muted)
            }
        }
    }
}

/** A theme in small: a card and its accent on its background. */
@Composable
private fun Swatch(style: ThemeStyle) {
    val look = PlanrTheme.look
    val its = lookFor(style, if (look.dark && !look.glass) ThemeMode.DARK else ThemeMode.LIGHT, systemDark = false)
    Column(
        Modifier.size(52.dp).background(its.bg, RoundedCornerShape(15.dp)).border(1.dp, look.outline, RoundedCornerShape(15.dp)).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(13.dp).background(its.card, RoundedCornerShape(5.dp)).border(1.dp, its.cardEdge, RoundedCornerShape(5.dp)))
        Box(Modifier.size(12.dp).background(its.accent, CircleShape))
    }
}
