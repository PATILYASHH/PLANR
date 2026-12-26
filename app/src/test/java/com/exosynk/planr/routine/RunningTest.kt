package com.exosynk.planr.routine

import android.content.Context
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What PLANR remembers about routines while it isn't running itself. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class RunningTest {

    private val prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("routine_state", Context.MODE_PRIVATE)
    private val running = Running(prefs)

    /** Two routines may start in the same moment, and still one of them is the later one. */
    @Test fun oneStartsAfterTheOther() {
        running.start(5, now = 1000)
        running.start(6, now = 1000)
        running.start(7, now = 400)
        assertEquals(mapOf(5L to 1000L, 6L to 1001L, 7L to 1002L), running.since())
        assertEquals(listOf(6L, 7L), running.laterThan(5))
    }

    @Test fun whatItRemembersOfThePhone() {
        running.start(5, now = 1000)
        running.put(5, JSONObject().put("media", 9))
        assertEquals(9, running.before(5)!!.getInt("media"))
        assertFalse("only of the phone", running.before(5)!!.has("since"))
        assertEquals("when it started stays", 1000L, running.since()[5])
        assertTrue(running.isHalf(5))
        running.started(5)
        assertFalse(running.isHalf(5))
        assertEquals(9, running.before(5)!!.getInt("media"))
        running.forget(5)
        assertNull(running.before(5))
    }

    @Test fun whatWaitsAndWhatWasStopped() {
        assertEquals(emptySet<Int>(), running.waiting(5))
        running.setWaiting(5, setOf(0, 2))
        running.setStopped(5, true)
        assertEquals(setOf(0, 2), running.waiting(5))
        assertTrue(running.isStopped(5))
        assertFalse(running.isStopped(6))
        running.setWaiting(5, emptySet())
        running.setStopped(5, false)
        assertEquals("nothing to say, nothing kept", emptyMap<String, Any>(), prefs.all)
    }

    @Test fun oldAndBrokenRecords() {
        prefs.edit(commit = true) { putString("active:5", """{"dnd":1}"""); putString("active:6", "{oh"); putString("active:x", "{}"); putString("waiting:7", "0,b") }
        assertEquals(mapOf(5L to 0L, 6L to 0L), running.since())
        assertEquals(1, running.before(5)!!.getInt("dnd"))
        assertEquals("nothing is known, but it runs", 0, running.before(6)!!.length())
        assertEquals(setOf(0), running.waiting(7))
        running.start(8, now = 50)
        assertEquals(listOf(8L), running.laterThan(5))
    }
}
