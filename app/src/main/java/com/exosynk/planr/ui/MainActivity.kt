package com.exosynk.planr.ui

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.connect.ConectrInbox
import com.exosynk.planr.connect.PlanrAi
import com.exosynk.planr.connect.XpencDues
import com.exosynk.planr.data.AutoBackup
import com.exosynk.planr.ui.components.Snack
import com.exosynk.planr.ui.onboarding.Onboarding
import com.exosynk.planr.ui.onboarding.OnboardingScreen
import com.exosynk.planr.ui.theme.PlanrTheme
import com.exosynk.planr.ui.widget.PlanrWidget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** PLANR's window: takes in what widgets, notifications and CONECTR ask for, and shows [PlanrRoot]. */
class MainActivity : ComponentActivity() {

    private val asked = MutableStateFlow<Destination?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Turning the phone rebuilds the window with the same intent; it was dealt with then.
        if (savedInstanceState == null) take(intent)
        setContent {
            PlanrTheme {
                WindowInLook()
                var firstRun by rememberSaveable { mutableStateOf(Onboarding.shouldShow(this)) }
                if (firstRun) {
                    Surface(color = PlanrTheme.look.bg) { OnboardingScreen(Modifier.systemBarsPadding()) { firstRun = false } }
                } else {
                    val to by asked.collectAsState()
                    PlanrRoot(to) { asked.value = null }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        take(intent)
    }

    /** The phone's own bars, and what shows before the first frame, follow PLANR's look instead of the phone's. */
    @Composable
    private fun WindowInLook() {
        val look = PlanrTheme.look
        LaunchedEffect(look) {
            val clear = Color.TRANSPARENT
            val bars = if (look.dark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear)
            enableEdgeToEdge(bars, bars)
            window.setBackgroundDrawable(ColorDrawable(look.bg.toArgb()))
        }
    }

    /**
     * Besides [EXTRA_OPEN], CONECTR can open PLANR from the notification of an AI suggestion: Accept
     * applies it here (see [PlanrAi.acceptFromNotification]), a plain tap shows the suggestions.
     */
    private fun take(intent: Intent?) {
        intent ?: return
        intent.getStringExtra(EXTRA_OPEN)?.let { asked.value = destinationFor(it) }
        val id = intent.getStringExtra(PlanrAi.EXTRA_ACCEPT)
        val token = intent.getStringExtra(PlanrAi.EXTRA_TOKEN)
        val open = intent.getBooleanExtra(PlanrAi.EXTRA_OPEN, false)
        intent.removeExtra(PlanrAi.EXTRA_ACCEPT)
        intent.removeExtra(PlanrAi.EXTRA_TOKEN)
        intent.removeExtra(PlanrAi.EXTRA_OPEN)
        if (id != null && token != null) {
            PlanrApp.instance.appScope.launch {
                val outcome = runCatching { PlanrAi.acceptFromNotification(applicationContext, id, token) }
                    .getOrElse { PlanrAi.AcceptOutcome("Couldn't accept it: ${it.message ?: it.javaClass.simpleName}", false) }
                outcome?.let { Snack.show(it.message) }
                // Anything short of applied: show the suggestions, where it can be answered by hand.
                if (outcome?.applied != true) asked.value = destinationFor(OPEN_AI)
            }
        } else if (open) {
            asked.value = destinationFor(OPEN_AI)
        }
    }

    override fun onResume() {
        super.onResume()
        val app = PlanrApp.instance
        fun inBackground(work: suspend () -> Unit) = app.appScope.launch { runCatching { work() } }
        PlanrWidget.refresh(this)
        inBackground { AutoBackup.runIfDue(app) }
        inBackground { ConectrInbox.check(app)?.let { Snack.show("Brought in PLANR data from ${it.deviceName}") } }
        inBackground { PlanrAi.onOpen(app) }
        if (app.settings.current.xpencDues) {
            XpencDues.watch(app)
            inBackground { XpencDues.sync(app) }
        }
    }

    companion object {
        const val EXTRA_OPEN = "open"
        const val OPEN_TODAY = "today"
        const val OPEN_NEW_REMINDER = "new-reminder"
        const val OPEN_NEW_ALARM = "new-alarm"
        const val OPEN_NEW_NOTE = "new-note"
        const val OPEN_NEW_ROUTINE = "new-routine"
        const val OPEN_SEARCH = "search"
        const val OPEN_ALARM = "alarm"
        const val OPEN_REMINDERS = "reminders"
        const val OPEN_NOTES = "notes"
        const val OPEN_ROUTINES = "routines"
        const val OPEN_AI = "ai-suggestions"
    }
}
