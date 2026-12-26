package com.exosynk.planr

import com.exosynk.planr.connect.AiAction
import com.exosynk.planr.connect.PlanrAi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** CONECTR's list of what AI apps suggested. */
class PlanrAiTest {

    private fun ids(json: String?) = PlanrAi.parseSuggestions(json).map { it.id }

    @Test fun parsesConectrRequestsAndSkipsBadRows() {
        val list = PlanrAi.parseSuggestions(
            """{"version":1,"signedIn":true,"requests":[
                {"id":"a","action":"add_reminder","payload":{"title":"Buy milk","dueAt":1},"summary":"Add \"Buy milk\"","clientName":"Claude"},
                {"id":"b","action":"delete_all","payload":{},"summary":"Delete everything","clientName":null},
                {"id":"c","action":"add_note","summary":"No payload"},
                {"action":"add_note","payload":{},"summary":"No id"},
                "nonsense"]}""",
        )
        assertEquals(listOf("a", "b"), list.map { it.id })
        assertEquals("Buy milk", list[0].payload.getString("title"))
        assertEquals("Claude", list[0].from)
        assertNull("a missing name isn't called null", list[1].from)
        assertEquals(AiAction.ADD_REMINDER, AiAction.of(list[0].action))
        assertNull("what this PLANR doesn't know stays in the list, to be rejected", AiAction.of(list[1].action))
    }

    @Test fun nothingWithoutSignInOrFromNonsense() {
        assertTrue(ids("""{"signedIn":false,"requests":[{"id":"a","action":"x","payload":{},"summary":"y"}]}""").isEmpty())
        assertTrue(ids("{").isEmpty())
        assertTrue(ids(null).isEmpty())
    }

    @Test fun whateverAnAppCallsItselfFitsOnALine() {
        val name = "  An \n app with   a name that goes on and on and on and on  "
        val list = PlanrAi.parseSuggestions(org.json.JSONObject().put("signedIn", true).put("requests", org.json.JSONArray().put(FakeConectr.suggestion("a", "add_note", org.json.JSONObject(), from = name))).toString())
        assertEquals("An app with a name that goes on and on a", list.single().from)
    }
}
