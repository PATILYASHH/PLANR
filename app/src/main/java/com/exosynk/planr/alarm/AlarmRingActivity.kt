package com.exosynk.planr.alarm

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.exosynk.planr.reminder.ContactActions
import com.exosynk.planr.reminder.ReminderContact
import com.exosynk.planr.ui.theme.PlanrTheme

/** Full-screen alarm / alarm-style reminder, shown over the lock screen; then the morning brief. */
class AlarmRingActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Show over the lock screen and switch the display on (manifest attributes alone
        // aren't honoured by every launcher/OEM, so set them in code too).
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // True full screen: hide status and navigation bars (swipe to peek).
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        setContent {
            PlanrTheme(alwaysDark = true) {
                BackHandler { /* use Snooze or Stop */ }
                val ring by AlarmService.ringing.collectAsState()
                val brief by AlarmService.briefFor.collectAsState()
                val r = ring
                when {
                    r != null -> RingScreen(
                        ring = r,
                        onSnooze = { AlarmService.send(this, AlarmService.ACTION_SNOOZE) },
                        onStop = { AlarmService.send(this, AlarmService.ACTION_DISMISS) },
                        onReach = ::reach,
                    )
                    brief != null -> MorningBrief(onDone = {
                        AlarmService.clearBrief()
                        finish()
                    })
                    else -> LaunchedEffect(Unit) { finish() }
                }
            }
        }
    }

    /** Calls or writes to the person the reminder is about, which is then done. */
    private fun reach(c: ReminderContact) {
        val intent = ContactActions.intent(this, c)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (intent != null && runCatching { startActivity(intent) }.isSuccess) AlarmService.send(this, AlarmService.ACTION_DISMISS)
        else Toast.makeText(this, "No app on this phone can do that", Toast.LENGTH_SHORT).show()
    }

    companion object {
        fun intent(context: Context): Intent =
            Intent(context, AlarmRingActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
    }
}
