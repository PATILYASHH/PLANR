package com.exosynk.planr.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.PlanrTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Tells whoever shows the form whether something in it is unsaved, as something else in PLANR may be asked for meanwhile. */
val LocalUnsaved = staticCompositionLocalOf<(Boolean) -> Unit> { {} }

/**
 * A form: Close, what it is and Save, then what can be filled in.
 *
 * @param changed whether something would be lost by closing it, which then asks first.
 * @param onSave runs once, however often Save is tapped; the form closes after it.
 */
@Composable
fun FormPage(
    title: String,
    changed: Boolean,
    canSave: Boolean,
    onSave: suspend () -> Unit,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var asking by rememberSaveable { mutableStateOf(false) }
    val close = { if (changed) asking = true else onLeave() }
    BackHandler(onBack = close)
    val isUnsaved = LocalUnsaved.current
    SideEffect { isUnsaved(changed) }

    Page(
        title,
        {
            EditorTop(
                title, close,
                onSave = {
                    if (!saving) {
                        saving = true
                        scope.launch {
                            // Whatever becomes of the page meanwhile, it isn't left half done.
                            withContext(NonCancellable + Dispatchers.IO) { onSave() }
                            onLeave()
                        }
                    }
                },
                it, canSave = canSave,
            )
        },
        modifier, content = content,
    )
    if (asking) {
        ConfirmDialog(
            "Discard your changes?", "What you changed here isn't saved yet.", "Discard",
            onConfirm = { asking = false; onLeave() }, onDismiss = { asking = false }, dismiss = "Keep editing", danger = true,
        )
    }
}

/**
 * Something that was opened: Back, what it is, then the thing itself.
 *
 * @param below comes under the title and stays in sight with it.
 * @param read see [onceRead].
 */
@Composable
fun PlanrPage(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    below: (@Composable () -> Unit)? = null,
    read: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) = Page(title, { PageTop(title, onBack, it) }, modifier, below, read, content)

/** A part of a form that has a page of its own: see [PartTop]. Android's own Back leaves only this part. */
@Composable
fun PartPage(title: String, onLeave: () -> Unit, modifier: Modifier = Modifier, first: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    BackHandler(onBack = onLeave)
    Page(title, { PartTop(title, onLeave, it, first) }, modifier, content = content)
}

/** @param title is read out when the page opens. */
@Composable
private fun Page(
    title: String,
    top: @Composable (Modifier) -> Unit,
    modifier: Modifier,
    below: (@Composable () -> Unit)? = null,
    read: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val room = PaddingValues(0.dp).withMargins()
    val direction = LocalLayoutDirection.current
    val start = room.calculateStartPadding(direction)
    val end = room.calculateEndPadding(direction)
    // The cross or arrow itself lines up with the page, not the room around it to tap.
    val above = @Composable {
        top(Modifier.padding(start = start - 8.dp, end = end, top = 8.dp))
        if (below != null) Box(Modifier.padding(start = start, end = end, bottom = 8.dp)) { below() }
    }
    // It stays in sight, unless that would leave no room to type between it and the keyboard.
    val screen = LocalConfiguration.current
    val stays = screen.screenHeightDp / screen.fontScale >= 480
    Column(modifier.fillMaxSize().semantics { paneTitle = title }.imePadding()) {
        if (stays) above()
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(onceRead(read) { rememberScrollState() })) {
            if (!stays) above()
            Column(Modifier.padding(start = start, end = end, bottom = room.calculateBottomPadding()), content = content)
        }
    }
}

/** Something to know about what is in the form. */
@Composable
fun FormNote(text: String, warn: Boolean = false) {
    val look = PlanrTheme.look
    Text(text, Modifier.padding(horizontal = 4.dp, vertical = 8.dp), style = look.type.body, color = if (warn) look.danger else look.muted)
}

/** The same more quietly, with a picture beside it. */
@Composable
fun PicNote(icon: Glyph, text: String, modifier: Modifier = Modifier) {
    val look = PlanrTheme.look
    val style = look.type.detail.copy(lineHeight = 1.4.em)
    Row(modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 10.dp), Arrangement.spacedBy(10.dp)) {
        Pic(icon, besideLine(style), size = 20.dp, tint = look.muted, line = true)
        Text(text, Modifier.weight(1f).alignByBaseline(), style = style, color = look.muted)
    }
}

/**
 * Keeps what is in a form while the phone is turned or PLANR isn't in front. As text, since a newer
 * PLANR may be the one that reads it.
 */
fun <T : Any> formSaver(write: (T) -> JSONObject, read: (JSONObject) -> T): Saver<T?, String> = Saver(
    save = { it?.let { form -> write(form).toString() } },
    restore = { text -> runCatching { read(JSONObject(text)) }.getOrNull() },
)
