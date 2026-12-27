package com.exosynk.planr.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.FakeConectr
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.connect.Conectr
import com.exosynk.planr.connect.PlaceNews
import com.exosynk.planr.connect.news
import com.exosynk.planr.hasApp
import com.exosynk.planr.routine.PlacesPage
import com.exosynk.planr.settle
import com.exosynk.planr.ui.theme.ClassicLight
import com.exosynk.planr.use24Hours
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Setting up CONECTR and ExoMaps, for routines that start at a place. */
@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class)
class PlacesPageTest {

    @get:Rule val phone = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<PlanrApp>()
    private var left = 0

    @Before fun ready() {
        app.settle()
        app.use24Hours(true)
    }

    @After fun leave() {
        PlaceNews.forget(app)
        FakeConectr.places = null
    }

    @Composable private fun Screen() = PlacesPage(Modifier.padding(top = 28.dp)) { left++ }
    private fun screen(check: () -> Unit) = phone.show(ClassicLight, height = ALL_OF_IT, content = { Screen() }, check = check)
    private fun installExoMaps() = app.hasApp(PlaceNews.EXOMAPS, "ExoMaps")

    private val conectr = "CONECTR, Carries the news between the apps, on your phone."
    private val exoMaps = "ExoMaps, Keeps your places and notices when you arrive or leave."
    private val yes = "Say yes in ExoMaps, It asks you once whether PLANR may hear when you arrive or leave."
    private val notOut = "It isn't published yet. Once it is, an update of PLANR brings you to it."

    /** The three things to do, as they are read out, and what can be pressed. */
    private fun steps() = phone.spoken().filter { s -> listOf("CONECTR, ", "ExoMaps, ").any { it in s } || s in listOf("Get CONECTR", "Update CONECTR", "Get ExoMaps", "Open ExoMaps", "Done") }

    // ── Looking ─────────────────────────────────────────────────────────

    @Test fun readableAndReachableInEveryLook() {
        phone.forEachLook({ Screen() }, ALL_OF_IT) { phone.assertAccessible() }
        FakeConectr.installApp(app)
        installExoMaps()
        phone.forEachLook({ Screen() }, ALL_OF_IT) {
            phone.waitTillShown("Open ExoMaps")
            phone.assertAccessible()
        }
    }

    @Test fun drawnInEveryLook() {
        FakeConectr.installApp(app)
        phone.forEachLook({ Screen() }) { look ->
            phone.waitTill { steps().first().endsWith("Installed") }
            phone.assertAccessible()
            shot("PlaceSetup-${look.id}")
        }
    }

    // ── Setting it up ───────────────────────────────────────────────────

    @Test fun oneThingAfterTheOther() = screen {
        assertEquals(listOf("1, $conectr", "Get CONECTR", "2, $exoMaps, $notOut", "3, $yes"), steps())
        phone.press("Get CONECTR")
        assertEquals(Intent.ACTION_VIEW to Uri.parse(Conectr.RELEASES), shadowOf(app).nextStartedActivity.let { it.action to it.data })

        FakeConectr.installApp(app)
        phone.leaveAndReturn()
        phone.waitTill { steps() == listOf("$conectr, Installed", "2, $exoMaps, $notOut", "3, $yes") }

        installExoMaps()
        phone.leaveAndReturn()
        phone.waitTill { steps() == listOf("$conectr, Installed", "$exoMaps, Installed", "3, $yes", "Open ExoMaps") }
        phone.press("Open ExoMaps")
        val opened = shadowOf(app).nextStartedActivity
        assertEquals(PlaceNews.EXOMAPS, opened.component?.packageName)
        assertTrue("so that ExoMaps asks its question", opened.getBooleanExtra("com.exosynk.exomaps.extra.TELL_PLANR", false))

        FakeConectr.places = news()
        phone.leaveAndReturn()
        phone.waitTill { steps() == listOf("$conectr, Installed", "$exoMaps, Installed", "$yes, You said yes", "Done") }
        assertEquals(0, left)
        phone.press("Done")
        assertEquals(1, left)
    }

    /** Whoever has ExoMaps already sees that only the other app is missing. */
    @Test fun whatIsThereAlreadyIsTicked() {
        installExoMaps()
        screen { assertEquals(listOf("1, $conectr", "Get CONECTR", "$exoMaps, Installed", "3, $yes"), steps()) }
    }

    @Test fun aConectrThatIsTooOldHasToBeUpdated() {
        FakeConectr.installApp(app)
        FakeConectr.carriesPlaces = false
        installExoMaps()
        screen {
            phone.waitTill { steps() == listOf("1, $conectr, Installed, but too old to tell PLANR about places.", "Update CONECTR", "$exoMaps, Installed", "3, $yes") }
            phone.press("Update CONECTR")
            assertEquals(Uri.parse(Conectr.RELEASES), shadowOf(app).nextStartedActivity.data)
        }
    }

    @Test fun aConectrThatDoesntKnowThisPlanrSaysSo() {
        FakeConectr.installApp(app)
        FakeConectr.refuses = true
        installExoMaps()
        screen {
            phone.waitTill { steps().first() == "1, $conectr, It doesn't recognise this PLANR, so it passes nothing on. The PLANR from ExoSynk Labs works." }
            assertTrue(phone.gone("Update CONECTR") && phone.gone("Open ExoMaps"))
        }
    }

    // ── What it says ────────────────────────────────────────────────────

    @Test fun saysWhatPlanrGetsToKnow() {
        app.use24Hours(false)
        screen {
            phone.find("PLANR does not track where you are. Two other ExoSynk apps do this part, and you set them up once.")
            assertTrue("Arrived at Home, 6:12 PM, Only the name of the place and the time. It stays on your phone." in phone.spoken())
            phone.press("Back")
            assertEquals(1, left)
        }
    }
}
