package com.exosynk.planr.connect

import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.FakeOrbtr
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.routine.Orbtr
import com.exosynk.planr.settle
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What AI apps can use of this phone. */
@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class)
class AiWorldTest {

    private val app get() = ApplicationProvider.getApplicationContext<PlanrApp>()
    private fun world() = runBlocking { AiWorld.read(app) }

    @Before fun ready() = app.settle()

    @Test fun whyThereAreNoTagsAndNoComputer() {
        world().run {
            assertEquals("Tags need ORBTR, which isn't on this phone", tagsHidden)
            assertEquals("Steps on a computer need ORBTR, which isn't on this phone", computerMissing)
        }
        FakeOrbtr.install(app, Orbtr.Tag("04:A2", "Desk", null), allowed = emptyList())
        world().run {
            assertEquals("PLANR isn't allowed to see ORBTR's tags yet", tagsHidden)
            assertEquals("PLANR isn't allowed to use ORBTR for a computer yet", computerMissing)
            assertEquals(emptyList<Orbtr.Tag>(), tags)
        }
    }

    @Test fun theTagsThatTellPlanr() {
        val desk = Orbtr.Tag("04:A2", "Desk", null)
        FakeOrbtr.install(app, desk)
        world().run {
            assertNull(tagsHidden)
            assertNull(computerMissing)
            assertEquals(listOf(desk), tags)
        }
    }
}
