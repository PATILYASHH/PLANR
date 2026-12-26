package com.exosynk.planr.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.dp
import com.exosynk.planr.ui.theme.NoteTint
import com.exosynk.planr.ui.theme.PlanrTheme
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

/** A short message at the bottom of the screen, optionally with one action (e.g. Undo). */
data class SnackMessage(val text: String, val action: String? = null, val onAction: (() -> Unit)? = null)

/** App-wide messages: call [show] from anywhere; [com.exosynk.planr.ui.PlanrRoot] displays them. */
object Snack {
    // A channel, not a SharedFlow: a message shown before MainActivity's
    // screen collects (PLANR just opened, say from CONECTR's notification)
    // waits for it instead of being dropped.
    private val channel = Channel<SnackMessage>(capacity = 8, onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST)
    val messages: Flow<SnackMessage> = channel.receiveAsFlow()

    fun show(text: String, action: String? = null, onAction: (() -> Unit)? = null) {
        channel.trySend(SnackMessage(text, action, onAction))
    }
}

@Composable
fun PlanrSnackbar(message: SnackbarData) {
    val look = PlanrTheme.look
    val shape = RoundedCornerShape(look.shape.control)
    val action = message.visuals.actionLabel
    GivingRow(
        Modifier.widthIn(max = WIDEST_CONTENT).fillMaxWidth().padding(12.dp).shadow(8.dp, shape)
            .panel(look, NoteTint(look.solid, look.solid), corner = look.shape.control).heightIn(min = 56.dp)
            .padding(start = 16.dp, end = if (action == null) 16.dp else 4.dp, top = 4.dp, bottom = 4.dp),
        side = action?.let { { PlanrButton(it, message::performAction, kind = ButtonKind.TEXT) } },
    ) { Text(message.visuals.message, Modifier.padding(vertical = 8.dp), style = look.type.item, color = look.text) }
}
