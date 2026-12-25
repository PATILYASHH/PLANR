package com.exosynk.planr.ui

import android.Manifest
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.Answers
import com.exosynk.planr.FullScreenAllowance
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.allowAlarms
import com.exosynk.planr.data.SettingsStore
import com.exosynk.planr.data.ThemeMode
import com.exosynk.planr.data.ThemeStyle
import com.exosynk.planr.forgetMessages
import com.exosynk.planr.nextMessage
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.settle
import com.exosynk.planr.ui.settings.SettingsScreen
import com.exosynk.planr.ui.theme.ClassicLight
import com.exosynk.planr.ui.theme.LocalLook
import com.exosynk.planr.ui.theme.PlanrTheme
import com.exosynk.planr.use24Hours
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class, shadows = [FullScreenAllowance::class])
class SettingsScreenTest {

    @get:Rule val phone = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<PlanrApp>()
    private val today = LocalDate.of(2026, 12, 25) // a Friday
    private val now = today.atTime(9, 41)
    private val opened = mutableListOf<String>()

    @Before fun ready() {
        app.settle()
        app.use24Hours(true)
        app.allowAlarms(true)
        forgetMessages()
    }

    @After fun leave() = forgetMessages()

    /** Without [Answers], nobody answers what Android asks. */
    @Composable private fun Shown(answers: Answers = Answers { null }) = CompositionLocalProvider(LocalActivityResultRegistryOwner provides answers) {
        SettingsScreen(Modifier.padding(top = 28.dp), { opened += it }, { opened += "back" }, clock = { now })
    }

    private fun screen(answers: Answers = Answers { null }, check: () -> Unit) =
        phone.show(ClassicLight, height = ALL_OF_IT, content = { Shown(answers) }, check = check)

    private var look = ""

    /** In the look that is picked, as the whole app is. */
    private fun inPickedLook(check: () -> Unit) = phone.show(ClassicLight, height = ALL_OF_IT, content = {
        PlanrTheme {
            val now = LocalLook.current.id
            SideEffect { look = now }
            Shown()
        }
    }, check = check)

    private fun saved() = SettingsStore(app).current

    private fun hasRow(sentence: String) = assertTrue(phone.spoken().joinToString("\n"), sentence in phone.spoken())

    private fun backedUp() {
        app.settings.edit { it.copy(autoBackupFolder = "content://com.example.files/tree/Backups") }
        app.getSharedPreferences("auto_backup", 0).edit(commit = true) { putLong("lastWriteAt", ReminderTime.toMillis(today.atTime(8, 10))) }
    }

    // ── Looking ─────────────────────────────────────────────────────────

    @Test fun readableAndReachableInEveryLook() {
        backedUp()
        phone.forEachLook({ Shown() }, ALL_OF_IT) { phone.assertAccessible() }
    }

    @Test fun drawnInEveryLook() {
        backedUp()
        phone.forEachLook({ Shown() }) { look ->
            app.settings.edit { it.copy(themeStyle = look.style, themeMode = if (look.dark) ThemeMode.DARK else ThemeMode.LIGHT, deviceCalendar = true) }
            phone.waitForIdle()
            phone.assertAccessible()
            shot("Settings-${look.id}")
        }
    }

    @Test fun everythingSaysWhatItIsAndHowItIsSet() {
        backedUp()
        screen {
            val expected = listOf(
                "Settings", "Theme", "Classic, Clean and monochrome", "Noir, Heavy type and ink outlines", "Glass, Frosted cards on black",
                "Auto", "Light", "Dark",
                "Planning", "Notifications, Allowed", "Phone calendar, Show its events in Today",
                "Your data", "Backup & sync, Last saved today at 08:10", "Connected apps, AI suggestions and dues",
                "About PLANR, Version, licences, contact",
            )
            assertEquals(expected, phone.spoken().filter { it != "Back" })
        }
    }

    // ── Theme ───────────────────────────────────────────────────────────

    @Test fun aPickedThemeShowsAtOnceAndIsSaved() {
        app.settings.edit { it.copy(themeMode = ThemeMode.LIGHT) }
        inPickedLook {
            phone.find("Classic").assertIsSelected()
            phone.press("Noir")
            assertEquals("Noir light", look)
            phone.find("Noir").assertIsSelected()
            phone.find("Classic").assertIsNotSelected()
            assertEquals(ThemeStyle.NOIR, saved().themeStyle)
        }
    }

    @Test fun lightOrDarkShowsAtOnceAndIsSaved() {
        inPickedLook {
            phone.find("Auto").assertIsSelected()
            phone.press("Dark")
            assertEquals("Classic dark", look)
            assertEquals(ThemeMode.DARK, saved().themeMode)
            phone.press("Light")
            assertEquals("Classic light", look)
        }
    }

    @Test fun glassIsAlwaysDarkAndKeepsTheChoiceForTheOthers() {
        app.settings.edit { it.copy(themeMode = ThemeMode.LIGHT) }
        inPickedLook {
            phone.press("Glass")
            assertEquals("Glass", look)
            phone.waitTillShown("Glass is always dark. Your light or dark choice is kept for the other themes.")
            assertTrue(listOf("Auto", "Light", "Dark").all(phone::gone))
            assertEquals(ThemeMode.LIGHT, saved().themeMode)
            phone.press("Classic")
            assertEquals("Classic light", look)
            phone.find("Light").assertIsSelected()
        }
    }

    // ── The rest ────────────────────────────────────────────────────────

    @Test fun eachRowOpensItsPage() = screen {
        listOf("Notifications", "Backup & sync", "Connected apps", "About PLANR", "Back").forEach { phone.press(it) }
        assertEquals(listOf("notifications", "backup", "connected", "about", "back"), opened)
    }

    @Test fun saysWhenNotificationsAreOffOrAlarmsAreHeldBack() {
        app.allowAlarms(false)
        screen { hasRow("Notifications, Off, so reminders and alarms stay out of sight") }
        app.allowAlarms(true)
        FullScreenAllowance.allowed = false
        screen { hasRow("Notifications, Alarms could be late or missed") }
    }

    @Test fun saysHowTheBackupIsDoing() {
        screen { hasRow("Backup & sync, Keep a copy of everything you plan") }
        app.settings.edit { it.copy(autoBackupFolder = "content://com.example.files/tree/Backups") }
        screen { hasRow("Backup & sync, Nothing saved yet") }
        app.getSharedPreferences("auto_backup", 0).edit(commit = true) { putString("lastError", "The folder is gone") }
        screen { hasRow("Backup & sync, The last backup didn't work") }
    }

    // ── The phone's calendar ────────────────────────────────────────────

    @Test fun theCalendarShowsOnceAndroidAllowsIt() {
        val answers = Answers { shadowOf(app).grantPermissions(Manifest.permission.READ_CALENDAR); true }
        screen(answers) {
            phone.find("Phone calendar").assertIsOff()
            phone.press("Phone calendar")
            phone.find("Phone calendar").assertIsOn()
            assertEquals(listOf<Any?>(Manifest.permission.READ_CALENDAR), answers.asked)
            assertEquals("so Today doesn't ask about it", true to true, saved().let { it.deviceCalendar to it.calendarAsked })
            phone.press("Phone calendar")
            phone.find("Phone calendar").assertIsOff()
            phone.press("Phone calendar")
            assertEquals("it is allowed now", 1, answers.asked.size)
        }
        assertTrue(saved().deviceCalendar)
    }

    /** Android asks about something twice, and says between the two that it can ask again. */
    @Test fun aNoIsTakenForAnAnswer() {
        shadowOf(app.packageManager).setShouldShowRequestPermissionRationale(Manifest.permission.READ_CALENDAR, true)
        screen(Answers { false }) {
            phone.press("Phone calendar")
            phone.find("Phone calendar").assertIsOff()
            assertEquals("PLANR isn't allowed to read your calendar", nextMessage().text)
            assertNull(shadowOf(app).nextStartedActivity)
        }
    }

    @Test fun whereAndroidDoesNotAskAnyMoreItsSettingsOpen() = screen(Answers { false }) {
        phone.press("Phone calendar")
        val settings = shadowOf(app).nextStartedActivity
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS to Uri.parse("package:${app.packageName}"), settings.action to settings.data)
        assertEquals("Choose Permissions, then Calendar", ShadowToast.getTextOfLatestToast())
        phone.find("Phone calendar").assertIsOff()

        shadowOf(app).grantPermissions(Manifest.permission.READ_CALENDAR)
        phone.leaveAndReturn()
        phone.find("Phone calendar").assertIsOn()
        assertTrue(saved().deviceCalendar)
    }
}
