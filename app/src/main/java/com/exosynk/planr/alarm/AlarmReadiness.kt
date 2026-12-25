package com.exosynk.planr.alarm

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.exosynk.planr.engine.Notifier
import com.exosynk.planr.ui.components.ButtonKind
import com.exosynk.planr.ui.components.GivingRow
import com.exosynk.planr.ui.components.Pic
import com.exosynk.planr.ui.components.PlanrButton
import com.exosynk.planr.ui.components.PlanrCard
import com.exosynk.planr.ui.components.RowLine
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.PlanrTheme

/**
 * Something the phone has to allow.
 *
 * @param why what it is for, or what happens without it.
 * @param fix opens where it is allowed. Null when Android asks for it itself.
 * @param extra an alarm rings well enough without it.
 */
data class AlarmNeed(val title: String, val why: String, val ok: Boolean, val fix: Intent?, val extra: Boolean = false)

/** Everything an alarm needs to ring on time and fill the screen, what is allowed already included. */
fun alarmNeeds(context: Context): List<AlarmNeed> = buildList {
    val me = Uri.fromParts("package", context.packageName, null)
    add(notifications(context))
    if (Build.VERSION.SDK_INT >= 31) {
        add(AlarmNeed(
            "Alarms on time", "Without this, an alarm can come late.",
            AlarmScheduler.canScheduleExact(context), Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, me),
        ))
    }
    if (Build.VERSION.SDK_INT >= 34) {
        add(AlarmNeed(
            "Full screen when locked", "Without this, a locked phone shows an alarm only as a notification.",
            context.getSystemService(NotificationManager::class.java)?.canUseFullScreenIntent() != false,
            Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, me),
        ))
    }
    // An alarm clock is what Android's rules for this name as a good reason to ask.
    @SuppressLint("BatteryLife") val unlimited = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, me)
    add(AlarmNeed(
        "No battery limits", "Saving battery can hold an alarm back, on Samsung phones most of all.",
        context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true, unlimited,
    ))
    add(AlarmNeed(
        "Full screen while in use", "Without this, an alarm is a notification at the top while you use the phone.",
        Settings.canDrawOverlays(context), Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, me), extra = true,
    ))
}

private fun notifications(context: Context): AlarmNeed {
    val allowed = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    val alarms = context.getSystemService(NotificationManager::class.java)?.getNotificationChannel(Notifier.CH_ALARMS)
    // Below this, Android keeps an alarm off the screen.
    val loud = alarms == null || alarms.importance >= NotificationManager.IMPORTANCE_HIGH
    val on = Notifier.canPost(context)
    return AlarmNeed(
        "Notifications", "Without them you see no alarm, and no button to stop it.", ok = on && loud,
        fix = when {
            !allowed -> null
            !on -> notificationSettings(context)
            else -> notificationSettings(context).setAction(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_CHANNEL_ID, Notifier.CH_ALARMS)
        },
    )
}

private fun notificationSettings(context: Context) =
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

/** What an alarm needs, as it is now, and how to put right what is missing. */
class AlarmNeeds(val all: List<AlarmNeed>, val fix: (AlarmNeed) -> Unit)

/** Looks again when PLANR is back in front, which is after a visit to the phone's settings. */
@Composable
fun rememberAlarmNeeds(): AlarmNeeds {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var all by remember { mutableStateOf(alarmNeeds(context)) }
    val look = { all = alarmNeeds(context) }
    LifecycleResumeEffect(Unit) {
        look()
        onPauseOrDispose { }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // After a second no, Android doesn't ask any more. Then only its settings can change it.
        val asksAgain = Build.VERSION.SDK_INT >= 33 && activity != null &&
            ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)
        if (!granted && !asksAgain) context.openSettings(notificationSettings(context))
        look()
    }
    return AlarmNeeds(all) { need ->
        if (need.fix != null) context.openSettings(need.fix) else if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

/** Not every phone has each page. PLANR's own page in the phone's settings is always there. */
internal fun Context.openSettings(page: Intent) {
    if (runCatching { startActivity(page) }.isSuccess) return
    runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))) }
}

/** What is missing, each with a button to put it right. */
@Composable
fun NeedsCard(title: String, needs: List<AlarmNeed>, onFix: (AlarmNeed) -> Unit, modifier: Modifier = Modifier) {
    val look = PlanrTheme.look
    PlanrCard(modifier, padding = PaddingValues(top = 14.dp, bottom = 6.dp)) {
        Row(
            Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Pic(Glyph.ERROR, tint = look.danger)
            Text(title, Modifier.semantics { heading() }, style = look.type.cardTitle, color = look.text)
        }
        needs.forEachIndexed { i, need ->
            if (i > 0) RowLine()
            GivingRow(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), gap = 12.dp,
                side = { PlanrButton("Fix", { onFix(need) }, kind = ButtonKind.TONAL, name = "Fix: ${need.title}") },
            ) {
                Column {
                    Text(need.title, style = look.type.item, color = look.text)
                    Text(need.why, style = look.type.detail, color = look.muted)
                }
            }
        }
    }
}
