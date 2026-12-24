package com.exosynk.planr

import com.exosynk.planr.connect.AiAnswers
import com.exosynk.planr.connect.AiAnswers.Answer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiAnswersTest {
    private var stored: String? = null
    private val answers = AiAnswers(read = { stored }, write = { stored = it })

    @Test fun nothingAnsweredAtFirst() {
        assertTrue(answers.all().isEmpty())
        assertTrue(answers.answered().isEmpty())
    }

    @Test fun aSuggestionStaysAnsweredUntilCONECTRTakesIt() {
        answers.remember(Answer("a", "failed", """{"error":"${AiAnswers.INTERRUPTED}"}"""))
        answers.remember(Answer("a", "applied", """{"reminderId":4}"""))
        assertEquals(setOf("a"), answers.answered())
        val waiting = answers.undelivered().single()
        assertEquals("applied", waiting.status)
        assertEquals("""{"reminderId":4}""", waiting.result)

        answers.remember(waiting.asDelivered)
        assertTrue(answers.undelivered().isEmpty())
        // Still answered: CONECTR may list it again before the server catches up.
        assertEquals(setOf("a"), answers.answered())
    }

    @Test fun aRejectionHasNoResult() {
        answers.remember(Answer("r", "rejected"))
        assertEquals(Answer("r", "rejected", null, false), answers.all().single())
    }

    @Test fun oldDeliveredAnswersMakeRoomButUndeliveredOnesStay() {
        answers.remember(Answer("waiting", "rejected"))
        for (i in 0 until AiAnswers.KEEP + 5) answers.remember(Answer("d$i", "rejected", delivered = true))
        val all = answers.all()
        assertEquals(AiAnswers.KEEP, all.size)
        assertTrue("waiting" in answers.answered())
        assertTrue("d0" !in answers.answered())
        assertTrue("d${AiAnswers.KEEP + 4}" in answers.answered())
    }

    @Test fun anUnreadableListCountsAsEmpty() {
        stored = "not json"
        assertTrue(answers.all().isEmpty())
        answers.remember(Answer("x", "rejected"))
        assertEquals(setOf("x"), answers.answered())
    }
}
