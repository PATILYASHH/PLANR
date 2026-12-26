package com.exosynk.planr.smart

import com.exosynk.planr.time.TimeText
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.util.Locale

/**
 * What PLANR makes of plans as people type them. The website lets visitors type one too, with the
 * same rules in `website/parser.js`; `website-tests` checks them against this same table, so the
 * two can't drift apart.
 */
class TypedPlansTest {

    @Test fun everyPlanIsUnderstoodAsTheTableSays() {
        val table = checkNotNull(javaClass.getResource("/typed-plans.tsv")).readText().trimEnd('\n').lines()
        val today = table.joinToString("\n") { line ->
            val (now, typed) = line.split("\t")
            val at = LocalDateTime.parse(now)
            val r = SmartParser.parse(typed, at)
            val who = r.contact?.let { "${it.action} ${it.nameQuery}" } ?: "-"
            listOf(now, typed, SmartAdd.understood(r, TimeText(true, Locale.ENGLISH), at), r.title, who).joinToString("\t")
        }
        assertEquals(table.joinToString("\n"), today)
    }
}
