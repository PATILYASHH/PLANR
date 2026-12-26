package com.exosynk.planr.smart

import android.content.Intent
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.settle
import com.exosynk.planr.ui.MainActivity
import com.exosynk.planr.ui.waitTill
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class)
class ShareActivityTest {

    @get:Rule val phone = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<PlanrApp>()

    @Before fun ready() = app.settle()

    private fun share(text: String, then: (ActivityScenario<ShareActivity>) -> Unit) {
        val sent = Intent(app, ShareActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        ActivityScenario.launch<ShareActivity>(sent).use { phone.waitForIdle(); then(it) }
    }

    private fun ActivityScenario<ShareActivity>.isClosing(): Boolean {
        var closing = false
        onActivity { closing = it.isFinishing }
        return closing
    }

    @Test fun sharedTextIsReadyToAdd() = share("Dentist\n  tomorrow 4pm") { screen ->
        phone.onNode(hasSetTextAction() and hasText("Dentist tomorrow 4pm")).assertExists()
        phone.onNodeWithText("Add reminder").performScrollTo().performClick()
        phone.waitTill { screen.isClosing() && ShadowToast.shownToastCount() > 0 }
        assertTrue(ShadowToast.getTextOfLatestToast(), ShadowToast.getTextOfLatestToast().startsWith("Added: Dentist, tomorrow at "))
    }

    @Test fun aFormOpensInPlanr() = share("Read the lease") { screen ->
        phone.onNodeWithText("Note").performScrollTo().performClick()
        phone.waitTill { screen.isClosing() }
        val next = shadowOf(app).nextStartedActivity
        assertEquals(MainActivity::class.java.name, next.component?.className)
        assertEquals(MainActivity.OPEN_NEW_NOTE, next.getStringExtra(MainActivity.EXTRA_OPEN))
        assertEquals("Read the lease", Drafts.note?.title)
        Drafts.note = null
    }

    @Test fun closingLeavesNothingBehind() = share("Never mind") { screen ->
        phone.onNodeWithContentDescription("Close").performClick()
        phone.waitTill { screen.isClosing() }
        assertEquals(null, shadowOf(app).nextStartedActivity)
    }
}
