package com.exosynk.planr.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Policy
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.VolunteerActivism
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.exosynk.planr.ui.components.AppIcon
import com.exosynk.planr.ui.components.Gap
import com.exosynk.planr.ui.components.PageHeader
import com.exosynk.planr.ui.components.SectionCard
import com.exosynk.planr.ui.components.SettingsGroup
import com.exosynk.planr.ui.components.SettingsTile
import com.exosynk.planr.ui.components.TileDivider
import com.exosynk.planr.ui.theme.Accent

/** Links shown in About. PLANR has no internet permission; these open in your browser. */
object ExoSynkLinks {
    const val LABS = "https://exosynk.com/exosynk-labs"
    const val WEBSITE = "https://planr.exosynk.com"
    const val PRIVACY = "https://planr.exosynk.com/privacy.html"
    const val SOURCE = "https://github.com/PATILYASHH/PLANR"
    const val ISSUES = "https://github.com/PATILYASHH/PLANR/issues/new/choose"
    const val RELEASES = "https://github.com/PATILYASHH/PLANR/releases/latest"
    const val LICENSE = "https://github.com/PATILYASHH/PLANR/blob/main/LICENSE"
    const val PLAY = "https://play.google.com/store/apps/details?id=com.exosynk.planr"
    const val FDROID = "https://f-droid.org/packages/com.exosynk.planr/"
}

/** Who made PLANR: the same people and links as XPENC's About. */
private object Developer {
    const val NAME = "Yash Patil"
    const val ROLE = "Design & engineering"
    const val GITHUB = "PATILYASHH"
    const val LINKEDIN = "patilyasshh"
    const val SPONSOR = "https://github.com/sponsors/PATILYASHH"
    const val FEEDBACK = "feedback.yashpatil@gmail.com"
}

private data class Credit(val name: String, val by: String)

private val CREDITS = listOf(
    Credit("Kotlin & kotlinx.coroutines", "JetBrains and contributors"),
    Credit("Jetpack Compose & Material 3", "The Android Open Source Project"),
    Credit("Material Icons", "Google"),
    Credit("AndroidX Core, Activity, Lifecycle", "The Android Open Source Project"),
    Credit("Room", "The Android Open Source Project"),
)

/** Who made this, which build you're looking at, and where the source lives. */
@Composable
fun AboutScreen(modifier: Modifier, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val (version, build) = remember {
        runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            (info.versionName ?: "") to androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(info)
        }.getOrDefault("" to 0L)
    }
    val versionLabel = if (build > 0) "$version (build $build)" else version
    var showUpdates by remember { mutableStateOf(false) }

    fun open(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { Toast.makeText(context, "No app found to open $url", Toast.LENGTH_LONG).show() }
    }
    fun share() {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "PLANR")
            .putExtra(
                Intent.EXTRA_TEXT,
                "I plan my day with PLANR: offline, private, no ads. ${ExoSynkLinks.WEBSITE}",
            )
        runCatching { context.startActivity(Intent.createChooser(send, "Share PLANR").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        PageHeader("About", onBack)

        // Hero
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            AppIcon(context.packageName, 92.dp)
            Gap(16.dp)
            Text("PLANR", fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
            Gap(6.dp)
            Text("Plan your day.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Gap(16.dp)
            Text(
                "Version $versionLabel",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), RoundedCornerShape(99.dp))
                    .clickable {
                        // A bug report is useless without the exact build.
                        context.getSystemService(ClipboardManager::class.java)
                            ?.setPrimaryClip(ClipData.newPlainText("PLANR version", "PLANR $versionLabel"))
                        Toast.makeText(context, "Version copied", Toast.LENGTH_SHORT).show()
                    }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        Gap(22.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { showUpdates = true }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Outlined.SystemUpdate, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Get updates")
            }
            OutlinedButton(onClick = { share() }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Outlined.Share, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Share PLANR")
            }
        }
        Gap(24.dp)

        SectionCard {
            Text(
                "An offline-first planner. Alarms, reminders, notes and routines " +
                    "live on this phone: PLANR has no internet permission, no accounts, no ads and no tracking.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Gap(24.dp)

        SettingsGroup("Developer") {
            SettingsTile(Icons.Outlined.Badge, Developer.NAME, Developer.ROLE)
            TileDivider()
            LinkTile(Icons.Outlined.AlternateEmail, "GitHub", "@${Developer.GITHUB}") { open("https://github.com/${Developer.GITHUB}") }
            TileDivider()
            LinkTile(Icons.Outlined.Badge, "LinkedIn", "/in/${Developer.LINKEDIN}") { open("https://www.linkedin.com/in/${Developer.LINKEDIN}/") }
            TileDivider()
            LinkTile(Icons.Outlined.VolunteerActivism, "GitHub Sponsors", "Support this project") { open(Developer.SPONSOR) }
            TileDivider()
            LinkTile(Icons.Outlined.Email, "Feedback & suggestions", Developer.FEEDBACK) { open("mailto:${Developer.FEEDBACK}") }
        }

        SettingsGroup("Project") {
            LinkTile(Icons.Outlined.Language, "Website", "planr.exosynk.com") { open(ExoSynkLinks.WEBSITE) }
            TileDivider()
            LinkTile(Icons.Outlined.Code, "Source code", "PATILYASHH/PLANR") { open(ExoSynkLinks.SOURCE) }
            TileDivider()
            SettingsTile(Icons.Outlined.SystemUpdate, "Latest release", "Google Play, F-Droid or GitHub") { showUpdates = true }
            TileDivider()
            LinkTile(Icons.Outlined.BugReport, "Report a bug", "Open an issue on GitHub") { open(ExoSynkLinks.ISSUES) }
            TileDivider()
            LinkTile(Icons.Outlined.Policy, "Privacy policy", "Nothing leaves your phone") { open(ExoSynkLinks.PRIVACY) }
            TileDivider()
            LinkTile(Icons.Outlined.Gavel, "Apache License 2.0", "Free & open source") { open(ExoSynkLinks.LICENSE) }
        }

        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Lock, null, tint = Accent)
                Spacer(Modifier.width(10.dp))
                Text("Private by design", style = MaterialTheme.typography.titleLarge)
            }
            Text(
                "Your data never leaves your phone. When you connect XPENC, CONECTR passes its dues to PLANR on the phone " +
                    "itself; PLANR still never goes online. Links on this page open in your browser.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Gap(16.dp)

        var crashes by remember { mutableStateOf(com.exosynk.planr.data.CrashLog.reports(context).size) }
        if (crashes > 0) {
            SectionCard {
                Text("Crash reports", style = MaterialTheme.typography.titleLarge)
                Text(
                    "PLANR stopped unexpectedly $crashes ${if (crashes == 1) "time" else "times"}. The reports stay on this phone. " +
                        "Share them in a bug report to help fix it.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Gap(8.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        val send = Intent(Intent.ACTION_SEND)
                            .setType("text/plain")
                            .putExtra(Intent.EXTRA_SUBJECT, "PLANR $versionLabel crash report")
                            .putExtra(Intent.EXTRA_TEXT, com.exosynk.planr.data.CrashLog.shareText(context))
                        runCatching { context.startActivity(Intent.createChooser(send, "Share crash report").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }) { Text("Share") }
                    OutlinedButton(onClick = {
                        com.exosynk.planr.data.CrashLog.clear(context)
                        crashes = 0
                    }) { Text("Clear") }
                }
            }
            Gap(16.dp)
        }

        SectionCard {
            Text("Credits", style = MaterialTheme.typography.titleLarge)
            Text("Made with these open-source projects (Apache License 2.0):", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Gap(4.dp)
            CREDITS.forEach { c ->
                Column(Modifier.padding(vertical = 4.dp)) {
                    Text(c.name, style = MaterialTheme.typography.titleMedium)
                    Text(c.by, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Gap(32.dp)

        // "Powered by ExoSynk Labs": opens their page.
        Surface(
            onClick = { open(ExoSynkLinks.LABS) },
            shape = RoundedCornerShape(99.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        ) {
            Row(Modifier.padding(start = 14.dp, end = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Bolt, null, Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                Text("Powered by ", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("ExoSynk Labs", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(4.dp))
                Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Gap(14.dp)
        Text(
            "© 2026 ExoSynk Labs · Apache License 2.0",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Gap(6.dp)
        Text(
            "Offline-first · built with Kotlin & Jetpack Compose",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Gap(40.dp)
    }

    if (showUpdates) {
        AlertDialog(
            onDismissRequest = { showUpdates = false },
            title = { Text("Get the latest version") },
            text = {
                Column {
                    Text(
                        "Update from where you installed PLANR. Each store signs the app differently, so one can't update another.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Gap(8.dp)
                    LinkTile(Icons.Outlined.Storefront, "Google Play", "Updates automatically · from 5 Dec 2026") { open(ExoSynkLinks.PLAY) }
                    LinkTile(Icons.Outlined.Storefront, "F-Droid", "Free & open-source app store") { open(ExoSynkLinks.FDROID) }
                    LinkTile(Icons.Outlined.Code, "GitHub Releases", "The APK, with checksums") { open(ExoSynkLinks.RELEASES) }
                }
            },
            confirmButton = { TextButton(onClick = { showUpdates = false }) { Text("Close") } },
        )
    }
}

/** A row that opens a link outside PLANR. */
@Composable
private fun LinkTile(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) =
    SettingsTile(icon, title, subtitle, trailing = {
        Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }, onClick = onClick)
