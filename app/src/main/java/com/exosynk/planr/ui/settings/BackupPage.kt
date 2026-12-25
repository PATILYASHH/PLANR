package com.exosynk.planr.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.data.AutoBackup
import com.exosynk.planr.data.Backup
import com.exosynk.planr.data.BackupFormatException
import com.exosynk.planr.data.BackupManager
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.ui.components.ButtonKind
import com.exosynk.planr.ui.components.ChipFlow
import com.exosynk.planr.ui.components.ConfirmDialog
import com.exosynk.planr.ui.components.HueTile
import com.exosynk.planr.ui.components.NavRow
import com.exosynk.planr.ui.components.PlanrButton
import com.exosynk.planr.ui.components.PlanrCard
import com.exosynk.planr.ui.components.PlanrPage
import com.exosynk.planr.ui.components.RowLine
import com.exosynk.planr.ui.components.SectionHead
import com.exosynk.planr.ui.components.Snack
import com.exosynk.planr.ui.components.SwitchRow
import com.exosynk.planr.ui.components.rememberNow
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.Hue
import com.exosynk.planr.ui.theme.PlanrTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.time.LocalDateTime

/** A folder that PLANR keeps a copy in by itself, and a file to save or restore by hand. */
@Composable
fun BackupPage(modifier: Modifier, onBack: () -> Unit, clock: () -> LocalDateTime = LocalDateTime::now) = PlanrPage("Backup & sync", onBack, modifier) {
    val app = PlanrApp.instance
    val context = LocalContext.current
    val look = PlanrTheme.look
    val now = rememberNow(clock)
    val settings by app.settings.state.collectAsState()
    var busy by remember { mutableStateOf(false) }

    /** Goes on when the page is left: a backup that stops halfway is none. [job] returns what to say. */
    fun work(job: suspend () -> String) {
        if (busy) return
        busy = true
        app.appScope.launch {
            val said = runCatching { job() }.getOrElse { "That didn't work: ${it.message ?: it::class.java.simpleName}" }
            busy = false
            Snack.show(said)
        }
    }

    fun backUp(done: String) = work {
        val error = AutoBackup.runIfDue(app, force = true)
        val newer = AutoBackup.remote.value
        when {
            error != null -> "Couldn't back up. $error"
            // Nothing was written: that would replace what the other phone saved.
            newer != null -> "There is newer data from ${newer.deviceName}. Choose which to keep."
            else -> done
        }
    }

    Text(
        "A backup holds your alarms, reminders, notes, routines and theme. PLANR puts it where you say and uploads nothing.",
        Modifier.padding(horizontal = 4.dp, vertical = 4.dp), style = look.type.body, color = look.muted,
    )
    NewerData(now, Modifier.padding(top = 12.dp))

    // ── By itself ──
    val folder = settings.autoBackupFolder
    val chooseFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree == null) return@rememberLauncherForActivityResult
        // Without this, the folder is out of reach once the phone restarts.
        runCatching { context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        app.settings.edit { it.copy(autoBackupFolder = tree.toString()) }
        backUp("Backed up. From now on PLANR does this by itself.")
    }
    SectionHead("By itself")
    PlanrCard {
        SwitchRow(
            "Auto-backup & sync folder", folder != null,
            { on ->
                if (on) {
                    chooseFolder.pick(null)
                } else {
                    app.settings.edit { it.copy(autoBackupFolder = null) }
                    Snack.show("Auto-backup is off. What is in the folder stays there.", "Undo") { app.settings.edit { it.copy(autoBackupFolder = folder) } }
                }
            },
            detail = "Saves to a folder you choose after every change, and keeps the last ${AutoBackup.KEEP} days",
            lead = { HueTile(Glyph.FOLDER, Hue.BLUE) },
        )
        if (folder != null) {
            RowLine()
            val past = rememberBackups()
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                if (past.error != null) Text("The last backup didn't work. ${past.error}", Modifier.padding(bottom = 4.dp), style = look.type.item, color = look.danger)
                Text(lastSaved(past, now), Modifier.padding(bottom = 10.dp), style = look.type.item, color = look.text)
                ChipFlow {
                    PlanrButton(if (busy) "Working…" else "Back up now", { backUp("Backed up") }, kind = ButtonKind.TONAL, icon = Glyph.BACKUP, enabled = !busy)
                    PlanrButton("Change folder", { chooseFolder.pick(null) }, kind = ButtonKind.TEXT, enabled = !busy)
                }
            }
        }
    }
    Text(
        "Do you plan on two phones? Choose the same folder on both, one that a sync app keeps the same. PLANR then offers you the newer data.",
        Modifier.padding(start = 4.dp, end = 4.dp, top = 10.dp), style = look.type.detail, color = look.muted,
    )

    // ── By hand ──
    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { file ->
        if (file != null) work {
            val json = BackupManager.export(app)
            runCatching { app.contentResolver.openOutputStream(file, "wt")!!.use { it.write(json.toByteArray()) } }
                .fold({ "Backup saved" }, { "Couldn't save it there. Choose another place." })
        }
    }
    // Its address, so that the question is still there after the phone is turned.
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file -> picked = file?.toString() }
    SectionHead("By hand")
    PlanrCard {
        NavRow(Glyph.BACKUP, Hue.GREEN, "Save a backup file", "To keep somewhere safe or to move to another phone", {
            saveFile.pick("planr-backup-${now.toLocalDate()}.json")
        })
        RowLine()
        // Files apps don't agree on what kind of file a backup is.
        NavRow(Glyph.RESTORE, Hue.ORANGE, "Restore from a file", "Replaces everything in PLANR", { pickFile.pick(arrayOf("application/json", "text/plain", "*/*")) })
    }
    picked?.let { file -> RestoreQuestion(Uri.parse(file), now, onDone = { picked = null }) { json -> work { BackupManager.restore(app, json); "Backup restored" } } }
}

/** Reads [file] first: what can't be restored isn't asked about. */
@Composable
private fun RestoreQuestion(file: Uri, now: LocalDateTime, onDone: () -> Unit, onRestore: (String) -> Unit) {
    val context = LocalContext.current
    val t = TimeText.of(context)
    var json by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(file) {
        runCatching { withContext(Dispatchers.IO) { readBackup(context, file) } }.onSuccess { json = it }.onFailure {
            Snack.show((it as? BackupFormatException)?.message ?: "Couldn't read that file")
            onDone()
        }
    }
    val backup = json ?: return
    val saved = Backup.header(backup)?.let { h ->
        listOfNotNull(
            "Saved",
            h.exportedAt.takeIf { it > 0 }?.let { t.at(ReminderTime.toLocal(it), false, now, inSentence = true) },
            h.deviceName.takeIf { it.isNotBlank() }?.let { "on $it" },
        ).takeIf { it.size > 1 }?.joinToString(" ", postfix = ". ")
    }.orEmpty()
    ConfirmDialog(
        "Restore this backup?", saved + "It replaces everything in PLANR: alarms, reminders, notes, routines and the theme.",
        "Replace", { onDone(); onRestore(backup) }, onDone, danger = true,
    )
}

/** @throws BackupFormatException says in words what is wrong with it. */
private fun readBackup(context: Context, file: Uri): String {
    val out = ByteArrayOutputStream()
    context.contentResolver.openInputStream(file)!!.use { input ->
        val some = ByteArray(8192)
        while (true) {
            val n = input.read(some)
            if (n < 0) break
            out.write(some, 0, n)
            if (out.size() > Backup.MAX_BYTES) throw BackupFormatException("This file is too large to be a PLANR backup.")
        }
    }
    val json = out.toString(Charsets.UTF_8.name())
    if (Backup.decode(json).planner == null) throw BackupFormatException("This backup has no alarms, reminders, notes or routines in it.")
    return json
}

/** Not every phone has an app to choose files with. */
private fun <T> ActivityResultLauncher<T>.pick(input: T) {
    runCatching { launch(input) }.onFailure { Snack.show("This phone has no app to choose files with") }
}
