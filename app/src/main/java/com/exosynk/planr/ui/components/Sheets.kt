package com.exosynk.planr.ui.components

import android.content.Context
import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.Hue
import com.exosynk.planr.ui.theme.NoteTint
import com.exosynk.planr.ui.theme.PlanrTheme
import kotlinx.coroutines.launch

/** Closes a sheet the way it came, then runs what is given to it. */
fun interface CloseSheet {
    operator fun invoke(then: () -> Unit)
}

/**
 * Comes up from the bottom, over the screen it belongs to.
 *
 * @param onDismiss once it is gone, however it was closed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanrSheet(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.(close: CloseSheet) -> Unit) {
    val look = PlanrTheme.look
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val close = CloseSheet { then -> scope.launch { state.hide() }.invokeOnCompletion { then(); onDismiss() } }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.semantics { paneTitle = title },
        sheetState = state,
        containerColor = Color.Transparent,
        contentColor = look.text,
        scrimColor = look.scrim,
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0) },
    ) {
        BarsInLook()
        if (look.glass) SoftenBehind()
        CompositionLocalProvider(LocalOnSheet provides true) {
            Column(
                Modifier.fillMaxWidth()
                    .then(if (look.glass) Modifier.windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)).padding(look.shape.sheetInset) else Modifier)
                    .sheetSurface()
                    .then(if (look.glass) Modifier else Modifier.windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)))
                    .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 16.dp),
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).size(36.dp, 4.dp).background(look.outline, CircleShape))
                GivingRow(
                    Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp, bottom = 4.dp),
                    side = { IconAction(Glyph.CLOSE, "Close", { close {} }) },
                ) { Text(title, Modifier.semantics { heading() }, style = look.type.pageTitle, color = look.text) }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) { content(close) }
            }
        }
    }
}

@Composable
private fun Modifier.sheetSurface(): Modifier {
    val look = PlanrTheme.look
    if (look.glass) {
        val fill = if (softens(LocalContext.current)) look.sheet else look.sheet.compositeOver(look.bg)
        return panel(look, NoteTint(fill, fill), corner = look.shape.sheet)
    }
    val shape = RoundedCornerShape(topStart = look.shape.sheet, topEnd = look.shape.sheet)
    return clip(shape).background(look.sheet).drawWithContent {
        drawContent()
        if (look.noir) {
            // Open at the bottom, where the sheet leaves the screen.
            val line = look.shape.edge.toPx()
            val round = look.shape.sheet.toPx()
            drawRoundRect(
                look.sheetEdge, Offset(line / 2, line / 2), Size(size.width - line, size.height + 2 * round),
                CornerRadius(round - line / 2), Stroke(line),
            )
        }
    }
}

/** A sheet is a window of its own, and Compose colours the phone's bars on it for the phone's theme instead of PLANR's. */
@Composable
private fun BarsInLook() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    val light = !PlanrTheme.look.dark
    SideEffect {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
    }
}

/** Whether what is behind a window can be softened. Not every phone can, and saving power switches it off: words would then be read through a sheet. */
private fun softens(context: Context): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && context.getSystemService(WindowManager::class.java)?.isCrossWindowBlurEnabled == true

/** Glass softens the screen behind a sheet, on phones that can. */
@Composable
private fun SoftenBehind() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    SideEffect {
        window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        window.attributes = window.attributes.apply { blurBehindRadius = 40 }
    }
}

/** One of a few. Picking one closes the sheet. */
@Composable
fun ChoiceSheet(title: String, options: List<String>, selected: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) = PlanrSheet(title, onDismiss) { close ->
    Column(Modifier.selectableGroup()) {
        options.forEachIndexed { i, option -> ChoiceRow(option, i == selected) { close { onPick(i) } } }
    }
}

/** An option with a round mark, which is filled when it is the picked one. [dot] is the colour of the list it names, [pic] what it looks like. */
@Composable
fun ChoiceRow(label: String, selected: Boolean, detail: String? = null, dot: Hue? = null, pic: (@Composable () -> Unit)? = null, onPick: () -> Unit) {
    val look = PlanrTheme.look
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(look.shape.control)).selectable(selected, role = Role.RadioButton, onClick = onPick)
            .heightIn(min = 56.dp).padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Pic(if (selected) Glyph.CHECK_CIRCLE else Glyph.RADIO_EMPTY, tint = if (selected) look.link else look.outline)
        if (dot != null) Box(Modifier.padding(start = 14.dp)) { HueDot(dot) }
        if (pic != null) Box(Modifier.padding(start = 14.dp)) { pic() }
        Column(Modifier.weight(1f).padding(start = if (dot != null) 10.dp else 14.dp)) {
            Text(label, style = look.type.item, color = look.text)
            if (detail != null) Text(detail, style = look.type.detail, color = look.muted)
        }
    }
}

/** A question before something that can't be undone. Its buttons say what they do. */
@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismiss: String = "Cancel",
    danger: Boolean = false,
) {
    val look = PlanrTheme.look
    val shape = RoundedCornerShape(look.shape.sheet)
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.border(look.shape.edge, look.rim(), shape),
        shape = shape,
        containerColor = look.solid,
        title = { Text(title, Modifier.semantics { heading() }, style = look.type.pageTitle, color = look.text) },
        text = { Text(text, style = look.type.value, color = look.text) },
        confirmButton = { PlanrButton(confirm, onConfirm, kind = if (danger) ButtonKind.DANGER else ButtonKind.FILL) },
        dismissButton = { PlanrButton(dismiss, onDismiss, kind = ButtonKind.TEXT) },
    )
}
