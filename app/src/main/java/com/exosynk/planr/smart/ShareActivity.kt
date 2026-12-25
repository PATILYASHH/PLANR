package com.exosynk.planr.smart

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.exosynk.planr.alarm.toastOnMain
import com.exosynk.planr.ui.MainActivity
import com.exosynk.planr.ui.theme.PlanrTheme

/**
 * "Share → PLANR", the text-selection menu's "PLANR" and the Quick add tile: the Add sheet over
 * whatever is on screen, with the shared text in it ("Dentist Tue 4pm", "call Parth at 9").
 */
class ShareActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val shared = sharedText(intent)
        setContent {
            PlanrTheme {
                AddSheet(null, shared, onDismiss = ::finish, onAdded = { toastOnMain(applicationContext, it) }) { page ->
                    startActivity(
                        Intent(this, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                            .putExtra(MainActivity.EXTRA_OPEN, "new-" + page.substringBefore(':')),
                    )
                }
            }
        }
    }

    private fun sharedText(intent: Intent?): String {
        if (intent == null) return ""
        val text = when (intent.action) {
            Intent.ACTION_PROCESS_TEXT -> intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)
            else -> intent.getCharSequenceExtra(Intent.EXTRA_TEXT)
        }?.toString().orEmpty()
        val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty()
        // Long shares (articles, links) go in as a note title-sized snippet.
        return listOf(subject, text).filter { it.isNotBlank() }.joinToString(" — ").replace(Regex("\\s+"), " ").trim()
    }
}
