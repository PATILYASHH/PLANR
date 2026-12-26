package com.exosynk.planr.ui

import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.data.CrashLog
import com.exosynk.planr.forgetMessages
import com.exosynk.planr.nextMessage
import com.exosynk.planr.settle
import com.exosynk.planr.showsItsIcon
import com.exosynk.planr.ui.settings.AboutPage
import com.exosynk.planr.ui.theme.ClassicLight
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class)
class AboutScreenTest {

    @get:Rule val phone = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<PlanrApp>()

    @Before fun ready() {
        app.settle()
        app.showsItsIcon()
        forgetMessages()
    }

    @After fun leave() = forgetMessages()

    private fun screen(check: () -> Unit) = phone.show(ClassicLight, height = ALL_OF_IT, content = { AboutPage(Modifier.padding(top = 28.dp), {}) }, check = check)

    private fun crashed() {
        File(app.filesDir, "crashes").mkdirs()
        File(app.filesDir, "crashes/crash-1.txt").writeText("PLANR 0.8.2 crash: it went wrong")
    }

    @Test fun readableAndReachableInEveryLook() {
        crashed()
        phone.forEachLook({ AboutPage(Modifier.padding(top = 28.dp), {}) }, ALL_OF_IT) { phone.assertAccessible() }
    }

    @Test fun drawnInEveryLook() = phone.forEachLook({ AboutPage(Modifier.padding(top = 28.dp), {}) }) { look ->
        phone.assertAccessible()
        shot("About-${look.id}")
        phone.find("GitHub")
        shot("AboutLinks-${look.id}")
        phone.find("Sora")
        shot("AboutCredits-${look.id}")
    }

    /** The fonts may only be passed on with their licence. */
    @Test fun creditsTheFontsAndShowsTheirLicences() = screen {
        for (font in listOf("Sora", "Manrope", "Inter")) {
            phone.press(font)
            phone.waitTill { phone.spoken().any { "SIL OPEN FONT LICENSE Version 1.1" in it } }
            assertTrue(phone.spoken().any { "The $font Project Authors" in it })
            phone.press("Close")
            phone.waitTill { phone.spoken().none { "SIL OPEN FONT LICENSE" in it } }
        }
    }

    /** Sharing with AI sends a copy out through CONECTR, so the page can't promise that nothing ever leaves the phone. */
    @Test fun saysWhenSomethingLeavesThePhone() = screen {
        val said = phone.spoken().joinToString("\n")
        assertFalse(said, "Nothing leaves" in said)
        assertTrue(said, "Only what you turn on under Connected apps leaves PLANR, through CONECTR." in said)
    }

    /** A bug report needs the exact build. */
    @Test fun theVersionCanBeCopied() = screen {
        val version = phone.spoken().single { it.startsWith("Version ") && it.endsWith("tap to copy") }.removePrefix("Version ").substringBefore(",")
        phone.press("Version $version, tap to copy")
        assertEquals("PLANR $version", app.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text)
        assertEquals("Version copied", nextMessage().text)
    }

    @Test fun linksOpenInTheBrowser() = screen {
        for ((name, link) in listOf(
            "Website" to "https://planr.exosynk.com",
            "Source code" to "https://github.com/PATILYASHH/PLANR",
            "Report a bug" to "https://github.com/PATILYASHH/PLANR/issues/new/choose",
            "Privacy policy" to "https://planr.exosynk.com/privacy.html",
            "XPENC" to "https://exosynk.com/exosynk-labs",
        )) {
            phone.press(name)
            assertEquals(Intent.ACTION_VIEW to Uri.parse(link), shadowOf(app).nextStartedActivity.let { it.action to it.data })
        }
    }

    @Test fun updatesComeFromWhereItWasInstalled() = screen {
        phone.press("Get updates")
        phone.waitTillShown("F-Droid")
        phone.press("GitHub Releases")
        assertEquals(Uri.parse("https://github.com/PATILYASHH/PLANR/releases/latest"), shadowOf(app).nextStartedActivity.data)
    }

    @Test fun crashReportsAreOnlyThereAfterACrash() {
        screen { assertTrue(phone.gone("Share reports")) }
        crashed()
        screen {
            phone.press("Share reports")
            val shared = shadowOf(app).nextStartedActivity.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!
            assertTrue("it went wrong" in shared.getStringExtra(Intent.EXTRA_TEXT)!!)
            phone.press("Delete reports")
            assertTrue(phone.gone("Share reports"))
            assertEquals(emptyList<File>(), CrashLog.reports(app))
        }
    }
}
