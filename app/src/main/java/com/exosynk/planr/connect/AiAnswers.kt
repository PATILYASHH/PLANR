package com.exosynk.planr.connect

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * What PLANR did with each AI suggestion, kept on this phone so one can't be
 * applied twice: CONECTR keeps listing a suggestion until its answer reaches
 * the server, and it may miss the answer (CONECTR busy, updated, killed).
 * Answers it hasn't taken yet are handed over again on the next open.
 *
 * Pure apart from [read] and [write], which keep the list as JSON (PLANR's
 * own preferences, never in backups), so it can be tested without Android.
 */
class AiAnswers(
    private val read: () -> String?,
    private val write: (String) -> Unit,
) {
    /** `applied`, `rejected` or `failed`, with what the AI app may read. */
    data class Answer(
        val id: String,
        val status: String,
        val result: String? = null,
        val delivered: Boolean = false,
    ) {
        val asDelivered: Answer get() = copy(delivered = true)
    }

    fun all(): List<Answer> {
        val text = read() ?: return emptyList()
        return try {
            val list = JSONArray(text)
            (0 until list.length()).mapNotNull { i ->
                val o = list.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val status = o.optString("status").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                Answer(
                    id = id,
                    status = status,
                    result = if (o.isNull("result")) null else o.optString("result"),
                    delivered = o.optBoolean("delivered"),
                )
            }
        } catch (e: JSONException) {
            emptyList()
        }
    }

    /** Every suggestion answered on this phone. */
    fun answered(): Set<String> = all().mapTo(mutableSetOf()) { it.id }

    /** Answers CONECTR hasn't taken yet, oldest first. */
    fun undelivered(): List<Answer> = all().filterNot { it.delivered }

    /**
     * Keeps [answer] in place of an earlier one to the same suggestion. The
     * oldest delivered ones go first once there are more than [KEEP]; one
     * CONECTR hasn't taken is never dropped.
     */
    fun remember(answer: Answer) {
        val list = all().filterNot { it.id == answer.id }.toMutableList()
        list += answer
        while (list.size > KEEP) {
            val i = list.indexOfFirst { it.delivered }
            if (i < 0) break
            list.removeAt(i)
        }
        write(
            JSONArray().apply {
                list.forEach {
                    put(
                        JSONObject()
                            .put("id", it.id)
                            .put("status", it.status)
                            .put("result", it.result ?: JSONObject.NULL)
                            .put("delivered", it.delivered),
                    )
                }
            }.toString(),
        )
    }

    companion object {
        /** Far more than ever wait at once (CONECTR's server allows 50). */
        const val KEEP = 300

        /** Written before a suggestion is applied, so a crash halfway still counts as answered. */
        const val INTERRUPTED = "PLANR closed before it finished"
    }
}
