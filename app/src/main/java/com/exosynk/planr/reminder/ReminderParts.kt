package com.exosynk.planr.reminder

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.ui.components.IconAction
import com.exosynk.planr.ui.components.Snack
import com.exosynk.planr.ui.components.Tick
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.PlanrTheme
import kotlinx.coroutines.launch

/** The mark in front of a reminder. Ticking it can be undone; ticking it again takes it back. */
@Composable
fun ReminderTick(r: Reminder, enabled: Boolean = true) {
    val app = PlanrApp.instance
    Tick(r.completed, r.title, enabled = enabled) { done ->
        app.appScope.launch { if (done) Reminders.completeWithUndo(app, r) else Reminders.reopen(app, r) }
    }
}

/** What its button says: "Call Mum". */
val ReminderContact.said: String get() = "${action.verb} $name"
val ReminderContact.icon: Glyph get() = if (action == ContactAction.CALL) Glyph.CALL else Glyph.MESSAGE

/** Calls or writes to the person a reminder is about. */
fun reach(context: Context, c: ReminderContact) {
    val intent = ContactActions.intent(context, c)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (intent == null || runCatching { context.startActivity(intent) }.isFailure) Snack.show("No app on this phone can do that")
}

@Composable
fun ContactButton(c: ReminderContact) {
    val context = LocalContext.current
    IconAction(c.icon, c.said, { reach(context, c) }, tint = PlanrTheme.look.link)
}
