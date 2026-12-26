package com.exosynk.planr.ui

import android.app.AlarmManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.Answers
import com.exosynk.planr.FakeConectr
import com.exosynk.planr.FakeFolder
import com.exosynk.planr.FullScreenAllowance
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.allowAlarms
import com.exosynk.planr.connect.Conectr
import com.exosynk.planr.connect.PlanrAi
import com.exosynk.planr.data.AutoBackup
import com.exosynk.planr.forgetMessages
import com.exosynk.planr.nextMessage
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.settle
import com.exosynk.planr.ui.settings.BackupPage
import com.exosynk.planr.ui.settings.ConnectedAppsPage
import com.exosynk.planr.ui.settings.NotificationsPage
import com.exosynk.planr.ui.theme.ClassicLight
import com.exosynk.planr.use24Hours
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.time.LocalDate

/** The pages behind Settings: Notifications, Backup & sync and Connected apps. */
@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class, shadows = [FullScreenAllowance::class])
class SettingsPagesTest {

    @get:Rule val phone = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<PlanrApp>()
    private val today = LocalDate.of(2026, 12, 25) // a Friday
    private val now = today.atTime(9, 41)
    private val page = Modifier.padding(top = 28.dp)

    @Before fun ready() {
        app.settle()
        app.use24Hours(true)
        app.allowAlarms(true)
        forgetMessages()
    }

    @After fun leave() {
        FakeConectr.remove(app)
        // Which data to keep is asked until it is answered, in the next test too.
        runBlocking { AutoBackup.keepMine(app) }
        forgetMessages()
    }

    private fun screen(content: @Composable () -> Unit, check: () -> Unit) = phone.show(ClassicLight, height = ALL_OF_IT, content = content, check = check)
    private fun hasRow(sentence: String) = assertTrue(phone.spoken().joinToString("\n"), sentence in phone.spoken())
    private fun press(vararg names: String) = names.forEach { phone.press(it) }

    // ── Notifications ───────────────────────────────────────────────────

    @Composable private fun Notifications(answers: Answers = Answers { null }) =
        CompositionLocalProvider(LocalActivityResultRegistryOwner provides answers) { NotificationsPage(page, {}) }

    @Test fun notificationsAreReadableAndReachableInEveryLook() {
        app.allowAlarms(false)
        phone.forEachLook({ Notifications() }, ALL_OF_IT) { phone.assertAccessible() }
    }

    @Test fun notificationsDrawnInEveryLook() {
        app.allowAlarms(true)
        FullScreenAllowance.allowed = false
        phone.forEachLook({ Notifications() }) { look ->
            phone.assertAccessible()
            shot("Notifications-${look.id}")
        }
    }

    @Test fun saysThatAlarmsCanRing() = screen({ Notifications() }) {
        val parts = listOf("Notifications", "Alarms on time", "Full screen when locked", "No battery limits", "Full screen while in use")
        parts.forEach { hasRow("$it, Allowed") }
    }

    @Test fun whatIsMissingCanBeAllowedHere() {
        app.allowAlarms(false)
        val answers = Answers { app.allowAlarms(true); true }
        screen({ Notifications(answers) }) {
            press("Fix: Alarms on time")
            assertEquals(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, shadowOf(app).nextStartedActivity.action)
            press("Allow: Full screen while in use")
            assertEquals(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, shadowOf(app).nextStartedActivity.action)
            press("Fix: Notifications")
            hasRow("Notifications, Allowed")
            assertTrue(phone.gone("Fix: Alarms on time"))
        }
    }

    @Test fun aTestAlarmRingsAfterTenSeconds() = screen({ Notifications() }) {
        val before = System.currentTimeMillis()
        press("Ring a test alarm")
        val alarm = app.getSystemService(AlarmManager::class.java).nextAlarmClock
        assertTrue("${alarm.triggerTime - before}", alarm.triggerTime - before in 9_000..15_000)
        assertEquals("Test alarm in 10 seconds. Lock your phone now.", nextMessage().text)
    }

    @Test fun thePhonesOwnSettingsHaveTheRest() = screen({ Notifications() }) {
        press("Sounds and kinds")
        val settings = shadowOf(app).nextStartedActivity
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS to app.packageName, settings.action to settings.getStringExtra(Settings.EXTRA_APP_PACKAGE))
    }

    // ── Backup & sync ───────────────────────────────────────────────────

    @Composable private fun Backup(answers: Answers = Answers { null }) =
        CompositionLocalProvider(LocalActivityResultRegistryOwner provides answers) { BackupPage(page, {}, clock = { now }) }

    private fun usesTheFolder() {
        FakeFolder.install()
        app.settings.edit { it.copy(autoBackupFolder = FakeFolder.TREE.toString()) }
    }

    private val NO_FOLDER = "PLANR can't save in that folder any more. Choose it again."

    /** [AutoBackup] remembers when it last wrote. */
    private fun backedUpAt(hour: Int, minute: Int) =
        app.getSharedPreferences("auto_backup", 0).edit().putLong("lastWriteAt", ReminderTime.toMillis(today.atTime(hour, minute))).commit()

    @Test fun backupIsReadableAndReachableInEveryLook() {
        usesTheFolder()
        app.getSharedPreferences("auto_backup", 0).edit().putString("lastError", NO_FOLDER).commit()
        phone.forEachLook({ Backup() }, ALL_OF_IT) { phone.assertAccessible() }
    }

    @Test fun backupDrawnInEveryLook() {
        usesTheFolder()
        backedUpAt(8, 10)
        phone.forEachLook({ Backup() }) { look ->
            phone.assertAccessible()
            shot("Backup-${look.id}")
        }
    }

    @Test fun choosingAFolderBacksUpAtOnce() {
        FakeFolder.install()
        runBlocking { app.db.reminderDao().upsert(Reminder(title = "Call Mum")) }
        screen({ Backup(Answers { FakeFolder.TREE }) }) {
            phone.find("Auto-backup & sync folder").assertIsOff()
            press("Auto-backup & sync folder")
            phone.waitTill { FakeFolder.names.isNotEmpty() && !phone.gone("Back up now") }
            phone.find("Auto-backup & sync folder").assertIsOn()
            assertEquals(FakeFolder.TREE.toString(), app.settings.current.autoBackupFolder)
            assertEquals(listOf(AutoBackup.fileName(LocalDate.now())), FakeFolder.names)
            assertTrue("Call Mum" in FakeFolder.read(FakeFolder.names.single()))
            assertEquals("Backed up. From now on PLANR does this by itself.", nextMessage().text)
        }
    }

    @Test fun closingTheFolderPickerChangesNothing() = screen({ Backup(Answers { null }) }) {
        press("Auto-backup & sync folder")
        phone.find("Auto-backup & sync folder").assertIsOff()
        assertNull(app.settings.current.autoBackupFolder)
    }

    @Test fun backUpNowWritesAgain() {
        usesTheFolder()
        backedUpAt(8, 10)
        screen({ Backup() }) {
            phone.find("Last saved today at 08:10")
            press("Back up now")
            phone.waitTill { FakeFolder.names.isNotEmpty() && phone.gone("Last saved today at 08:10") }
            assertEquals("Backed up", nextMessage().text)
        }
    }

    @Test fun aBackupThatFailsSaysWhatToDo() {
        usesTheFolder()
        screen({ Backup() }) {
            FakeFolder.refuses = SecurityException("Permission Denial: reading com.android.externalstorage.ExternalStorageProvider uri content://")
            press("Back up now")
            phone.waitTillShown("The last backup didn't work. $NO_FOLDER")
            assertEquals("Couldn't back up. $NO_FOLDER", nextMessage().text)
            FakeFolder.refuses = IllegalStateException("write failed: ENOSPC (No space left on device)")
            press("Back up now")
            phone.waitTillShown("The last backup didn't work. There is no room left on the phone.")
            assertEquals("Couldn't back up. There is no room left on the phone.", nextMessage().text)
        }
    }

    @Test fun turningItOffCanBeUndone() {
        usesTheFolder()
        screen({ Backup() }) {
            press("Auto-backup & sync folder")
            assertNull(app.settings.current.autoBackupFolder)
            assertTrue(phone.gone("Back up now"))
            val said = nextMessage()
            assertEquals("Auto-backup is off. What is in the folder stays there." to "Undo", said.text to said.action)
            said.onAction!!()
            phone.waitTillShown("Back up now")
            assertEquals(FakeFolder.TREE.toString(), app.settings.current.autoBackupFolder)
        }
    }

    /** Until it is decided which data to keep, nothing is written over the other phone's. */
    @Test fun anotherPhonesNewerDataComesFirst() {
        usesTheFolder()
        val theirs = """{"format":"planr-backup","version":3,"exportedAt":${System.currentTimeMillis() + 60_000},"device":"other","deviceName":"Pixel 8","reminders":[{"id":7,"title":"Theirs"}]}"""
        FakeFolder.put(AutoBackup.fileName(LocalDate.now()), theirs)
        screen({ Backup() }) {
            press("Back up now")
            phone.waitTillShown("Newer data from Pixel 8")
            assertEquals("There is newer data from Pixel 8. Choose which to keep.", nextMessage().text)
            press("Use it here")
            phone.waitTill { phone.gone("Newer data from Pixel 8") }
            assertEquals(listOf("Theirs"), runBlocking { app.db.reminderDao().getAll() }.map { it.title })
        }
    }

    /** It comes from a PLANR that this one doesn't know yet. */
    @Test fun newerDataThatCannotBeReadChangesNothing() {
        usesTheFolder()
        runBlocking { app.db.reminderDao().upsert(Reminder(title = "Here before")) }
        val unknown = """{"format":"planr-backup","version":99,"exportedAt":${System.currentTimeMillis() + 60_000},"device":"other","deviceName":"Pixel 8"}"""
        FakeFolder.put(AutoBackup.fileName(LocalDate.now()), unknown)
        runBlocking { AutoBackup.runIfDue(app) }
        screen({ Backup() }) {
            press("Use it here")
            assertEquals("This backup is from a newer PLANR. Update the app first.", nextMessage().text)
            assertFalse(phone.gone("Newer data from Pixel 8"))
            assertEquals(listOf("Here before"), runBlocking { app.db.reminderDao().getAll() }.map { it.title })
        }
    }

    // ── A file ──────────────────────────────────────────────────────────

    private val file = Uri.parse("content://com.example.files/document/backup.json")

    private fun holds(text: String) = shadowOf(app.contentResolver).registerInputStreamSupplier(file) { text.byteInputStream() }

    @Test fun savesABackupFile() {
        runBlocking { app.db.reminderDao().upsert(Reminder(title = "Call Mum")) }
        val written = ByteArrayOutputStream()
        shadowOf(app.contentResolver).registerOutputStream(file, written)
        val answers = Answers { file }
        screen({ Backup(answers) }) {
            press("Save a backup file")
            assertEquals("Backup saved", nextMessage().text)
            assertEquals(listOf<Any?>("planr-backup-2026-12-25.json"), answers.asked)
            assertEquals("Call Mum", JSONObject(written.toString()).getJSONArray("reminders").getJSONObject(0).getString("title"))
        }
    }

    @Test fun restoresAFileOnceThatIsWanted() {
        holds(
            """{"format":"planr-backup","version":3,"exportedAt":${ReminderTime.toMillis(today.minusDays(1).atTime(20, 15))},"deviceName":"Pixel 8",
               "reminders":[{"id":7,"title":"From the file"}]}""",
        )
        runBlocking { app.db.reminderDao().upsert(Reminder(title = "Here before")) }
        fun titles() = runBlocking { app.db.reminderDao().getAll() }.map { it.title }
        screen({ Backup(Answers { file }) }) {
            press("Restore from a file")
            phone.waitTillShown("Restore this backup?")
            assertTrue(phone.spoken().any { it.startsWith("Saved yesterday at 20:15 on Pixel 8. ") })
            press("Cancel")
            assertEquals(listOf("Here before"), titles())
            press("Restore from a file")
            phone.waitTillShown("Restore this backup?")
            press("Replace")
            assertEquals("Backup restored", nextMessage().text)
            assertEquals(listOf("From the file"), titles())
        }
    }

    @Test fun whatIsNotABackupIsSaidWithoutAQuestion() = screen({ Backup(Answers { file }) }) {
        fun says(expected: String) {
            press("Restore from a file")
            assertEquals(expected, nextMessage().text)
            assertTrue(phone.gone("Restore this backup?"))
        }
        holds("Dear diary")
        says("This isn't a PLANR backup file.")
        holds("""{"format":"xpenc-backup"}""")
        says("This isn't a PLANR backup file.")
        holds("""{"format":"planr-backup","version":99}""")
        says("This backup is from a newer PLANR. Update the app first.")
        // From before PLANR had them.
        holds("""{"format":"planr-backup","version":1}""")
        says("This backup has no alarms, reminders, notes or routines in it.")
        holds("x".repeat(5_000_000))
        says("This file is too large to be a PLANR backup.")
        shadowOf(app.contentResolver).registerInputStreamSupplier(file) { throw SecurityException("no") }
        says("Couldn't read that file")
    }

    // ── Connected apps ──────────────────────────────────────────────────

    @Composable private fun Connected() = ConnectedAppsPage(page, {}, clock = { now })

    private fun xpencSends(vararg titles: String) {
        val dues = titles.mapIndexed { i, title -> """{"key":"bill:$i","kind":"bill","title":"$title","amount":"₹649","direction":"pay","due":"2099-01-05"}""" }
        FakeConectr.dues = """{"format":"xpenc-dues","version":1,"updatedAt":${ReminderTime.toMillis(today.minusDays(1).atTime(20, 15))},"dues":$dues}"""
    }

    private val cake = FakeConectr.suggestion("cake", "add_reminder", JSONObject().put("title", "Buy a cake").put("date", "2099-01-05"))

    @Test fun connectedAppsAreReadableAndReachableInEveryLook() {
        FakeConectr.install(app, cake)
        xpencSends("Netflix", "Rent")
        phone.forEachLook({ Connected() }, ALL_OF_IT) {
            phone.waitTill { !phone.gone("Review AI suggestions") }
            phone.assertAccessible()
        }
        FakeConectr.installApp(app, talks = false)
        phone.forEachLook({ Connected() }, ALL_OF_IT) { phone.assertAccessible() }
    }

    @Test fun connectedAppsDrawnInEveryLook() {
        FakeConectr.install(app, cake)
        xpencSends("Netflix", "Rent")
        phone.forEachLook({ Connected() }) { look ->
            phone.waitTill { phone.spoken().any { it.startsWith("2 dues") } }
            phone.assertAccessible()
            shot("Connected-${look.id}")
        }
    }

    @Test fun withoutConectrItSaysWhatIsMissing() = screen({ Connected() }) {
        phone.find("Not installed on this phone")
        phone.find("Share with AI through CONECTR").assertIsNotEnabled()
        press("Get CONECTR")
        assertEquals(Intent.ACTION_VIEW to Uri.parse(Conectr.RELEASES), shadowOf(app).nextStartedActivity.let { it.action to it.data })
    }

    @Test fun anOldConectrHasToBeUpdated() {
        FakeConectr.installApp(app, talks = false)
        screen({ Connected() }) {
            phone.find("Installed, but too old to share with PLANR. Update it.")
            phone.find("Share with AI through CONECTR").assertIsNotEnabled()
        }
    }

    private fun dues() = runBlocking { app.db.reminderDao().getAll() }.filter { it.fromXpenc }.map { it.title }

    @Test fun duesComeInWhenThePageOpensAndGoWhenTheyAreTurnedOff() {
        FakeConectr.installApp(app)
        xpencSends("Netflix", "Rent")
        screen({ Connected() }) {
            phone.waitTill { phone.spoken().any { it.startsWith("2 dues, brought in ") } }
            assertTrue(phone.spoken().toString(), phone.spoken().any { "XPENC last sent them yesterday at 20:15." in it })
            assertEquals(listOf("Netflix auto-pay", "Rent auto-pay"), dues().sorted())

            xpencSends("Netflix")
            press("Sync now")
            phone.waitTill { phone.spoken().any { it.startsWith("1 due, brought in ") } }
            assertEquals(listOf("Netflix auto-pay"), dues())

            press("XPENC dues as reminders")
            phone.find("XPENC dues as reminders").assertIsOff()
            phone.waitTill { dues().isEmpty() }
            assertTrue(phone.gone("Sync now"))
            press("XPENC dues as reminders")
            phone.waitTill { dues() == listOf("Netflix auto-pay") }
        }
    }

    @Test fun saysWhyNoDuesCome() {
        FakeConectr.installApp(app)
        screen({ Connected() }) {
            phone.waitTill { phone.spoken().any { it.startsWith("Waiting for XPENC. In XPENC, turn on ") } }
            FakeConectr.refuses = true
            press("Sync now")
            phone.waitTillShown("CONECTR didn't recognise this PLANR, so it shared nothing.")
        }
    }

    @Test fun sharingWithAiIsASwitchAndSuggestionsAreReviewed() {
        FakeConectr.install(app, cake)
        runBlocking { PlanrAi.setOn(app, false) }
        screen({ Connected() }) {
            phone.find("Share with AI through CONECTR").assertIsOff()
            assertTrue(phone.gone("Review AI suggestions"))
            press("Share with AI through CONECTR")
            phone.waitTillShown("1 suggestion is waiting")
            assertTrue(PlanrAi.isOn(app))
            press("Review AI suggestions")
            phone.waitTillShown("Buy a cake")
            press("Accept: Buy a cake")
            phone.waitTill { !phone.gone("No suggestions are waiting") }
            // The sheet goes by itself after the last one, a moment later.
            phone.waitTill { phone.gone("AI suggestions") }
            assertEquals(listOf("Buy a cake"), runBlocking { app.db.reminderDao().getAll() }.filter { !it.fromXpenc }.map { it.title })
            press("Share with AI through CONECTR")
            phone.waitTill { !PlanrAi.isOn(app) }
        }
    }
}
