package com.exosynk.planr.routine

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class StepsTest {

    private fun written(o: JSONObject): Map<String, Any> = o.keys().asSequence().associateWith { k -> o.get(k).let { if (it is JSONObject) written(it) else it } }

    /** What the one still running changed too is kept for it, and everything else goes back now. */
    @Test fun whatIsHandedOn() {
        val ends = JSONObject("""{"media":10,"dnd":1,"groups":{"1":true,"2":false},"devices":{"A":false}}""")
        val stays = JSONObject("""{"media":6,"ringer":2,"groups":{"2":true,"3":true}}""")
        val back = Steps.handOver(from = ends, to = stays)
        assertEquals(mapOf("dnd" to 1, "groups" to mapOf("1" to true), "devices" to mapOf("A" to false)), written(back))
        assertEquals(mapOf("media" to 10, "ringer" to 2, "groups" to mapOf("2" to false, "3" to true)), written(stays))
    }

    @Test fun nothingInCommon() {
        val ends = JSONObject("""{"media":10}""")
        val stays = JSONObject("""{"ringer":2}""")
        assertEquals(mapOf("media" to 10), written(Steps.handOver(ends, stays)))
        assertEquals(mapOf("ringer" to 2), written(stays))
    }
}
