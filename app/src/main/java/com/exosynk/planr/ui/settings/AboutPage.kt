package com.exosynk.planr.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.PackageInfoCompat
import com.exosynk.planr.data.CrashLog
import com.exosynk.planr.ui.components.AppIcon
import com.exosynk.planr.ui.components.ButtonKind
import com.exosynk.planr.ui.components.ButtonPair
import com.exosynk.planr.ui.components.GivingRow
import com.exosynk.planr.ui.components.HueTile
import com.exosynk.planr.ui.components.NavRow
import com.exosynk.planr.ui.components.Pic
import com.exosynk.planr.ui.components.PlanrButton
import com.exosynk.planr.ui.components.PlanrCard
import com.exosynk.planr.ui.components.PlanrPage
import com.exosynk.planr.ui.components.PlanrSheet
import com.exosynk.planr.ui.components.RowLine
import com.exosynk.planr.ui.components.SectionHead
import com.exosynk.planr.ui.components.Snack
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.PlanrTheme

/** They open in the browser: PLANR itself may not use the internet. */
private object Links {
    const val WEBSITE = "https://planr.exosynk.com"
    const val PRIVACY = "https://planr.exosynk.com/privacy.html"
    const val SOURCE = "https://github.com/PATILYASHH/PLANR"
    const val ISSUES = "https://github.com/PATILYASHH/PLANR/issues/new/choose"
    const val LICENCE = "https://github.com/PATILYASHH/PLANR/blob/main/LICENSE"
    const val RELEASES = "https://github.com/PATILYASHH/PLANR/releases/latest"
    const val PLAY = "https://play.google.com/store/apps/details?id=com.exosynk.planr"
    const val FDROID = "https://f-droid.org/packages/com.exosynk.planr/"
    const val LABS = "https://exosynk.com/exosynk-labs"
}

/** Who made PLANR: the same person and links as in XPENC. */
private object Developer {
    const val NAME = "Yash Patil"
    const val ROLE = "Design & engineering"
    const val GITHUB = "PATILYASHH"
    const val LINKEDIN = "patilyasshh"
    const val FEEDBACK = "feedback.yashpatil@gmail.com"
}

private val CREDITS = listOf(
    "Kotlin & kotlinx.coroutines" to "JetBrains and contributors",
    "Jetpack Compose & Material 3" to "The Android Open Source Project",
    "Material Icons" to "Google",
    "AndroidX Core, Activity, Lifecycle" to "The Android Open Source Project",
    "Room" to "The Android Open Source Project",
)

/** Each may only be passed on together with its licence. */
private val FONTS = listOf("Sora" to "Titles in Noir", "Manrope" to "Text in Noir", "Inter" to "Glass")

private const val UPDATES = "Get updates"

/** Which PLANR this is, who made it, what it is made with and where to turn. */
@Composable
fun AboutPage(modifier: Modifier, onBack: () -> Unit) = PlanrPage("About PLANR", onBack, modifier) {
    val context = LocalContext.current
    val look = PlanrTheme.look
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
            ?.let { "${it.versionName} (build ${PackageInfoCompat.getLongVersionCode(it)})" }.orEmpty()
    }
    // A font whose licence is open, or [UPDATES].
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
        AppIcon(context.packageName, 84.dp)
        Text("PLANR", Modifier.padding(top = 8.dp), style = look.type.tabTitle, color = look.text)
        Text("Plan your day.", style = look.type.value, color = look.muted)
        // A bug report needs the exact build.
        PlanrButton("Version $version", {
            context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("PLANR version", "PLANR $version"))
            Snack.show("Version copied")
        }, kind = ButtonKind.TEXT, icon = Glyph.COPY, name = "Version $version, tap to copy")
    }
    ButtonPair("Share PLANR", {
        context.share("Share PLANR", "PLANR", "I plan my day with PLANR: offline, private, no ads. ${Links.WEBSITE}")
    }, UPDATES, { sheet = UPDATES })

    PlanrCard(Modifier.padding(top = 16.dp), padding = PaddingValues(16.dp)) {
        GivingRow(Modifier.fillMaxWidth(), lead = { Pic(Glyph.SHIELD, tint = look.link) }, gap = 10.dp) {
            Text("Private by design", Modifier.semantics { heading() }, style = look.type.cardTitle, color = look.text)
        }
        Text(
            "Your alarms, reminders, notes and routines are kept on this phone. PLANR has no internet permission, no accounts, no ads and no " +
                "tracking. Only what you turn on under Connected apps leaves PLANR, through CONECTR. Links on this page open in your browser.",
            Modifier.padding(top = 8.dp), style = look.type.body, color = look.text,
        )
    }
    CrashReports(version)

    SectionHead("Developer")
    PlanrCard {
        Plain(Developer.NAME, Developer.ROLE, Glyph.CONTACT)
        RowLine()
        Link(Glyph.CODE, "GitHub", "@${Developer.GITHUB}", "https://github.com/${Developer.GITHUB}")
        RowLine()
        Link(Glyph.CONTACT, "LinkedIn", "/in/${Developer.LINKEDIN}", "https://www.linkedin.com/in/${Developer.LINKEDIN}/")
        RowLine()
        Link(Glyph.STAR, "GitHub Sponsors", "Support this project", "https://github.com/sponsors/${Developer.GITHUB}")
        RowLine()
        Link(Glyph.MAIL, "Feedback and ideas", Developer.FEEDBACK, "mailto:${Developer.FEEDBACK}")
    }

    SectionHead("Project")
    PlanrCard {
        Link(Glyph.LINK, "Website", "What PLANR does, and common questions", Links.WEBSITE)
        RowLine()
        Link(Glyph.CODE, "Source code", "PATILYASHH/PLANR on GitHub", Links.SOURCE)
        RowLine()
        Link(Glyph.BUG, "Report a bug", "Open an issue on GitHub", Links.ISSUES)
        RowLine()
        Link(Glyph.SHIELD, "Privacy policy", "What PLANR keeps, and what it asks for", Links.PRIVACY)
        RowLine()
        Link(Glyph.LICENCE, "Apache License 2.0", "Free and open source", Links.LICENCE)
    }

    SectionHead("Made with")
    PlanrCard {
        FONTS.forEach { (font, use) ->
            NavRow(Glyph.LICENCE, null, font, "$use, SIL Open Font License", { sheet = font })
            RowLine()
        }
        CREDITS.forEachIndexed { i, (what, by) ->
            if (i > 0) RowLine()
            Plain(what, "$by, Apache License 2.0")
        }
    }

    SectionHead("More from us")
    PlanrCard {
        Link(Glyph.WALLET, "XPENC", "Money, tracked honestly", Links.LABS)
        RowLine()
        Link(Glyph.LINK, "CONECTR", "Backup and sync for your apps", Links.LABS)
        RowLine()
        Link(Glyph.STAR, "FITNS", "Offline fitness tracker", Links.LABS)
    }

    Column(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        PlanrButton("Powered by ExoSynk Labs", { context.openLink(Links.LABS) }, kind = ButtonKind.TONAL)
        Text(
            "© 2026 ExoSynk Labs. Built with Kotlin and Jetpack Compose.", Modifier.padding(top = 12.dp),
            style = look.type.detail, color = look.muted, textAlign = TextAlign.Center,
        )
    }

    when (val open = sheet) {
        null -> Unit
        UPDATES -> Updates { sheet = null }
        else -> PlanrSheet("$open, the font", { sheet = null }) {
            val licence = remember(open) { context.assets.open("licenses/$open-OFL.txt").bufferedReader().use { unwrapped(it.readText()) } }
            Text(licence, Modifier.padding(horizontal = 4.dp), style = look.type.detail, color = look.text)
        }
    }
}

@Composable
private fun CrashReports(version: String) {
    val context = LocalContext.current
    val look = PlanrTheme.look
    var count by remember { mutableIntStateOf(CrashLog.reports(context).size) }
    if (count == 0) return
    PlanrCard(Modifier.padding(top = 12.dp), padding = PaddingValues(16.dp)) {
        Text("Crash reports", Modifier.semantics { heading() }, style = look.type.cardTitle, color = look.text)
        Text(
            "PLANR stopped unexpectedly ${if (count == 1) "once" else "$count times"}. What happened is written down on this phone only. Sharing it in a bug report helps to fix it.",
            Modifier.padding(top = 4.dp, bottom = 14.dp), style = look.type.body, color = look.text,
        )
        ButtonPair("Delete reports", {
            CrashLog.clear(context)
            count = 0
        }, "Share reports", { context.share("Share crash reports", "PLANR $version crash report", CrashLog.shareText(context)) })
    }
}

@Composable
private fun Updates(onDismiss: () -> Unit) = PlanrSheet(UPDATES, onDismiss) {
    Text(
        "Update from where you got PLANR. Each store signs the app in its own way, so one can't update the other's.",
        Modifier.padding(start = 4.dp, end = 4.dp, bottom = 12.dp), style = PlanrTheme.type.body, color = PlanrTheme.look.text,
    )
    PlanrCard {
        Link(Glyph.OPEN_IN_NEW, "Google Play", "Updates by itself", Links.PLAY)
        RowLine()
        Link(Glyph.OPEN_IN_NEW, "F-Droid", "The free and open-source app store", Links.FDROID)
        RowLine()
        Link(Glyph.OPEN_IN_NEW, "GitHub Releases", "The APK, with checksums", Links.RELEASES)
    }
    Spacer(Modifier.height(8.dp))
}

/** Opens something outside PLANR. */
@Composable
private fun Link(icon: Glyph, title: String, detail: String, to: String) {
    val context = LocalContext.current
    NavRow(icon, null, title, detail, { context.openLink(to) }, end = Glyph.OPEN_IN_NEW)
}

/** A row that only tells something. */
@Composable
private fun Plain(title: String, detail: String, icon: Glyph? = null) {
    val look = PlanrTheme.look
    GivingRow(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 6.dp),
        lead = icon?.let { { HueTile(it, null) } }, gap = 14.dp,
    ) {
        Column {
            Text(title, style = look.type.item, color = look.text)
            Text(detail, style = look.type.detail, color = look.muted)
        }
    }
}

/** A text file breaks its lines where a phone can't. */
private fun unwrapped(text: String): String = text.lines().filterNot { it.startsWith("---") }.joinToString("\n").trim()
    .split(Regex("\n\\s*\n")).joinToString("\n\n") { part ->
        val lines = part.trim().lines()
        val title = lines.first().takeIf { lines.size > 1 && it.length < 40 && it == it.uppercase() }
        listOfNotNull(title, lines.drop(if (title == null) 0 else 1).joinToString(" ")).joinToString("\n")
    }

private fun Context.openLink(to: String) {
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(to))) }.onFailure { Snack.show("No app on this phone opens $to") }
}

private fun Context.share(title: String, subject: String, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TEXT, text)
    runCatching { startActivity(Intent.createChooser(send, title)) }
}
