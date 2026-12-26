package com.exosynk.planr.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.Look
import com.exosynk.planr.ui.theme.NoteTint
import com.exosynk.planr.ui.theme.PlanrTheme

/** True inside sheets, where cards are quieter. */
internal val LocalOnSheet = staticCompositionLocalOf { false }

/** What a card is filled with here. */
@Composable
internal fun cardFill(): NoteTint {
    val look = PlanrTheme.look
    return if (LocalOnSheet.current) NoteTint(look.sheetCard, look.sheetCard) else NoteTint(look.card, look.cardFoot)
}

/** The surface of a card: its fill and outline, with everything in it kept inside the corners. */
internal fun Modifier.panel(look: Look, fill: NoteTint, corner: Dp = look.shape.card, edge: Color? = null, width: Dp = look.shape.edge): Modifier {
    val shape = RoundedCornerShape(corner)
    return clip(shape)
        .background(if (fill.top == fill.foot) SolidColor(fill.top) else Brush.linearGradient(listOf(fill.top, fill.foot)))
        .border(width, if (edge != null) SolidColor(edge) else look.rim(), shape)
}

/** The outline of a card. On Glass, light catches the upper edge. */
internal fun Look.rim(): Brush =
    if (glass) Brush.verticalGradient(listOf(Color.White.copy(alpha = .42f), cardEdge), endY = 60f) else SolidColor(cardEdge)

/**
 * A card.
 *
 * @param selected outlines it as the picked one; say so in words or with a mark too.
 * @param tint the colour of a note.
 */
@Composable
fun PlanrCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    selected: Boolean = false,
    tint: NoteTint? = null,
    padding: PaddingValues = PaddingValues(vertical = 4.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val look = PlanrTheme.look
    Column(
        modifier
            .fillMaxWidth()
            .panel(
                look, tint ?: cardFill(),
                edge = if (selected) look.link else null, width = if (selected) 2.4.dp else look.shape.edge,
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

/** The rows of a card with lines between them. A long list starts with [first] of them and a button for more. */
@Composable
fun <T> CardRows(items: List<T>, id: (T) -> Any, first: Int = 30, row: @Composable (T) -> Unit) {
    var shown by rememberSaveable { mutableIntStateOf(first) }
    // One more takes no more room than the button would.
    val rows = if (items.size <= shown + 1) items else items.take(shown)
    rows.forEachIndexed { i, item ->
        key(id(item)) {
            if (i > 0) RowLine()
            row(item)
        }
    }
    if (rows.size < items.size) {
        val more = minOf(items.size - rows.size, 50)
        RowLine()
        PlanrButton("Show $more more", { shown += more }, Modifier.padding(horizontal = 4.dp), kind = ButtonKind.TEXT)
    }
}

/** In place of a list that has nothing in it: what belongs there, and how to begin. */
@Composable
fun EmptyCard(title: String, hint: String? = null, action: String? = null, icon: Glyph = Glyph.ADD, onAction: () -> Unit = {}) {
    val look = PlanrTheme.look
    PlanrCard(padding = PaddingValues(16.dp)) {
        Column(Modifier.semantics(mergeDescendants = true) { }) {
            Text(title, style = look.type.value, color = look.text)
            if (hint != null) Text(hint, Modifier.padding(top = 2.dp), style = look.type.detail, color = look.muted)
        }
        if (action != null) PlanrButton(action, onAction, Modifier.padding(top = 12.dp), kind = ButtonKind.TONAL, icon = icon)
    }
}
