package com.exosynk.planr.ui

import android.Manifest
import android.provider.Settings
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import com.exosynk.planr.Answers
import com.exosynk.planr.FullScreenAllowance
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.allowAlarms
import com.exosynk.planr.data.ThemeStyle
import com.exosynk.planr.forgetMessages
import com.exosynk.planr.settle
import com.exosynk.planr.showsItsIcon
import com.exosynk.planr.ui.onboarding.FirstRun
import com.exosynk.planr.ui.onboarding.Onboarding
import com.exosynk.planr.ui.theme.ClassicLight
import com.exosynk.planr.use24Hours
import kotlinx.coroutines.runBlocking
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

@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class, shadows = [FullScreenAllowance::class])
class FirstRunTest {

    @get:Rule val phone = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<PlanrApp>()
    private var finished = 0

    @Before fun ready() {
        app.settle()
        app.showsItsIcon()
        app.use24Hours(true)
        app.allowAlarms(false)
        forgetMessages()
    }

    @After fun leave() = forgetMessages()

    @Composable private fun Shown(answers: Answers = Answers { false }) = CompositionLocalProvider(LocalActivityResultRegistryOwner provides answers) {
        FirstRun(Modifier.padding(top = 28.dp)) { finished++ }
    }

    private fun screen(answers: Answers = Answers { false }, check: () -> Unit) =
        phone.show(ClassicLight, height = ALL_OF_IT, content = { Shown(answers) }, check = check)

    private val steps = listOf("Welcome to PLANR", "Make it yours", "Allow what you want to use", "Try it")

    /** Every step, from the first to the last. */
    private fun walk(at: (Int) -> Unit) = steps.forEachIndexed { i, title ->
        phone.waitTillShown(title)
        at(i)
        if (i < steps.lastIndex) phone.press("Next")
    }

    @Test fun readableAndReachableInEveryLook() = phone.forEachLook({ Shown() }, ALL_OF_IT) { walk { phone.assertAccessible() } }

    @Test fun drawnInEveryLook() = phone.forEachLook({ Shown() }) { look ->
        walk { step ->
            phone.assertAccessible()
            shot("FirstRun$step-${look.id}")
        }
    }

    @Test fun asksForNeitherAccessibilityNorUsageAccess() {
        val answers = Answers { true }
        val said = mutableListOf<String>()
        screen(answers) {
            walk {
                said += phone.spoken()
                phone.spoken().filter { it.startsWith("Allow: ") }.forEach { phone.press(it) }
            }
        }
        val opened = generateSequence { shadowOf(app).nextStartedActivity }.map { it.action }.toSet()
        assertEquals(
            setOf(
                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            ),
            opened,
        )
        assertEquals(setOf(Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.READ_CONTACTS, Manifest.permission.READ_CALENDAR), answers.asked.toSet())
        assertEquals(emptyList<String>(), said.filter { it.contains("accessib", true) || it.contains("usage", true) || it.contains("habit", true) })
    }

    @Test fun whatIsAllowedSaysSo() {
        app.allowAlarms(true)
        val answers = Answers { asked -> shadowOf(app).grantPermissions(asked as String); true }
        screen(answers) {
            phone.press("Next")
            phone.press("Next")
            assertTrue(phone.spoken().toString(), "Notifications, Allowed" in phone.spoken())
            phone.press("Allow: Calendar")
            assertTrue(phone.spoken().toString(), "Calendar, Allowed" in phone.spoken())
            assertTrue("its events show in Today", app.settings.current.deviceCalendar)
        }
    }

    @Test fun theThemeIsPickedHere() = screen {
        phone.press("Next")
        phone.find("Classic").assertIsSelected()
        phone.press("Glass")
        phone.find("Glass").assertIsSelected()
        phone.find("Classic").assertIsNotSelected()
        assertEquals(ThemeStyle.GLASS, app.settings.current.themeStyle)
    }

    @Test fun backGoesOneStepBack() = screen {
        phone.press("Next")
        phone.press("Next")
        phone.waitTillShown(steps[2])
        phone.press("Back")
        phone.waitTillShown(steps[1])
        Espresso.pressBack()
        phone.waitTillShown(steps[0])
        assertTrue("there is nothing before it", phone.gone("Back"))
    }

    @Test fun skippingIsForGood() = screen {
        assertTrue(Onboarding.shouldShow(app))
        phone.press("Skip")
        assertEquals(1, finished)
        assertFalse(Onboarding.shouldShow(app))
    }

    @Test fun theLastStepAddsWhatIsTyped() = screen {
        repeat(3) { phone.press("Next") }
        assertTrue("there is nothing left to skip", phone.gone("Skip"))
        phone.type("What do you want to plan?", "Call Mum tomorrow at 6pm")
        phone.press("Add reminder")
        phone.waitTill { finished == 1 && runBlocking { app.db.reminderDao().getAll() }.map { it.title } == listOf("Call Mum") }
        assertFalse(Onboarding.shouldShow(app))
    }

    @Test fun nothingHasToBeTyped() = screen {
        repeat(3) { phone.press("Next") }
        phone.press("Start using PLANR")
        assertEquals(1, finished)
        assertEquals(emptyList<Any>(), runBlocking { app.db.reminderDao().getAll() })
    }
}
