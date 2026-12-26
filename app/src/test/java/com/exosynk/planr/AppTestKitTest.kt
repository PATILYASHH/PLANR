package com.exosynk.planr

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.isActive
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private var before: PlanrApp? = null

/** Every test starts a PLANR of its own, but they are all in one process. */
@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class)
class AppTestKitTest {

    @Test fun onePlanrAtATime() = theOneBeforeHasEnded()
    @Test fun andNotTheOneBeforeItEither() = theOneBeforeHasEnded()

    private fun theOneBeforeHasEnded() {
        val app = ApplicationProvider.getApplicationContext<PlanrApp>()
        app.settle()
        assertTrue(app.appScope.isActive)
        before?.let { assertFalse("It would still back up into the folder of this test", it.appScope.isActive) }
        before = app
    }
}
