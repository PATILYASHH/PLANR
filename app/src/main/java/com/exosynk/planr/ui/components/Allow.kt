package com.exosynk.planr.ui.components

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.PlanrTheme

/** Something that Android has to allow, as it is now, and how to ask for it. */
class Permission(val allowed: Boolean, val ask: () -> Unit)

/**
 * Android asks about [name] twice at most. After that only the phone's settings can change it, so
 * they open in place of a question that doesn't come.
 *
 * @param hint what to do on PLANR's page in the phone's settings, for when that is where it is allowed.
 * @param page where it is allowed, if it has a page of its own.
 * @param onYes also when it was allowed in the phone's settings.
 */
@Composable
fun rememberPermission(name: String, hint: String? = null, page: Intent? = null, onNo: () -> Unit = {}, onYes: () -> Unit = {}): Permission {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val yes by rememberUpdatedState(onYes)
    fun isAllowed() = ContextCompat.checkSelfPermission(context, name) == PackageManager.PERMISSION_GRANTED
    // Only between a first no and a second.
    fun canAskAgain() = activity != null && ActivityCompat.shouldShowRequestPermissionRationale(activity, name)
    var allowed by remember { mutableStateOf(isAllowed()) }
    var askedAgain by rememberSaveable { mutableStateOf(false) }
    var sentToSettings by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        allowed = isAllowed()
        if (allowed && sentToSettings) {
            sentToSettings = false
            yes()
        }
        onPauseOrDispose { }
    }
    val question = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { said ->
        allowed = said
        when {
            said -> yes()
            askedAgain || canAskAgain() -> onNo()
            else -> {
                sentToSettings = true
                context.openSettings(page)
                if (hint != null) Toast.makeText(context, hint, Toast.LENGTH_LONG).show()
            }
        }
    }
    return Permission(allowed) {
        askedAgain = canAskAgain()
        question.launch(name)
    }
}

/** Not every phone has each [page]. PLANR's own page in the phone's settings is always there. */
internal fun Context.openSettings(page: Intent? = null) {
    if (page != null && runCatching { startActivity(page) }.isSuccess) return
    runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))) }
}

/**
 * Something the phone has to allow, and whether it does.
 *
 * @param why what it is for, or what happens without it.
 * @param needed something doesn't work without it.
 * @param mark shows by a picture too how it is.
 * @param verb what its button says.
 */
@Composable
internal fun AllowRow(
    title: String, why: String, allowed: Boolean, needed: Boolean, onAllow: () -> Unit, mark: Boolean = true, verb: String = if (needed) "Fix" else "Allow",
) {
    val look = PlanrTheme.look
    GivingRow(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        lead = if (!mark) null else ({
            when {
                allowed -> Pic(Glyph.CHECK_CIRCLE, tint = look.link)
                needed -> Pic(Glyph.ERROR, tint = look.danger)
                else -> Pic(Glyph.RADIO_EMPTY, tint = look.outline)
            }
        }),
        side = if (allowed) null else ({ PlanrButton(verb, onAllow, kind = ButtonKind.TONAL, name = "$verb: $title") }),
        gap = 12.dp,
    ) {
        Column(Modifier.semantics(mergeDescendants = true) {}) {
            Text(title, style = look.type.item, color = look.text)
            Text(if (allowed) "Allowed" else why, style = look.type.detail, color = look.muted)
        }
    }
}
