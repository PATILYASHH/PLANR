package com.exosynk.planr.connect

import com.exosynk.planr.notes.ChecklistItem
import com.exosynk.planr.time.dayBit
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

/** Why PLANR can't do what an AI app suggests, in words for the person and for the AI app. */
class Refused(message: String) : Exception(message)

/** What an AI app wrote, one field at a time. Null where it says nothing, [Refused] where it makes no sense. */
internal class AiFields(private val o: JSONObject) {

    fun has(key: String): Boolean = o.has(key)

    /** It says that there should be none. */
    fun clears(key: String): Boolean = o.has(key) && o.isNull(key)

    private inline fun <reified T : Any> said(key: String, what: String): T? =
        if (o.isNull(key)) null else o.get(key) as? T ?: throw Refused("\"$key\" must be $what")

    /** Null if there is nothing in it either. */
    fun text(key: String, most: Int): String? = said<String>(key, "text")?.trim()?.cut(most)?.ifEmpty { null }

    /** For what is worth nothing once it is cut, like a link. */
    fun whole(key: String, most: Int): String? = text(key, most + 1)?.also { if (it.length > most) throw Refused("\"$key\" is too long") }

    fun number(key: String): Long? = said<Number>(key, "a number")?.toLong()

    fun yes(key: String): Boolean? = said(key, "true or false")

    fun number(key: String, allowed: IntRange, otherwise: String): Int? = number(key)?.let { if (it in allowed) it.toInt() else throw Refused(otherwise) }

    fun percent(key: String): Int? = number(key, 0..100, "The $key goes from 0 to 100")

    fun list(key: String): JSONArray? = said(key, "a list")

    /** One of a few words. */
    fun <T> choice(key: String, options: Map<String, T>): T? {
        val said = text(key, 40) ?: return null
        val words = options.keys.toList()
        return options[said.lowercase()] ?: throw Refused("\"$key\" can be ${words.dropLast(1).joinToString()} or ${words.last()}")
    }

    fun time(key: String): LocalTime? {
        val said = text(key, 20) ?: return null
        val (hour, minute) = Regex("""(\d{1,2}):(\d{2})""").matchEntire(said)?.destructured ?: throw Refused("$said is not a time")
        return runCatching { LocalTime.of(hour.toInt(), minute.toInt()) }.getOrElse { throw Refused("$said is not a time") }
    }

    fun date(key: String): LocalDate? {
        val said = text(key, 20) ?: return null
        return runCatching { LocalDate.parse(said) }.getOrElse { throw Refused("$said is not a date like 2026-12-24") }.also(::orWrongYear)
    }

    /** From 1, Monday, to 7, Sunday, as PLANR keeps them. */
    fun days(key: String): Int? {
        val all = list(key) ?: return null
        return (0 until all.length()).fold(0) { mask, i ->
            val day = (all.opt(i) as? Number)?.toInt()?.takeIf { it in 1..7 } ?: throw Refused("Days are numbers from 1, Monday, to 7, Sunday")
            mask or dayBit(DayOfWeek.of(day))
        }
    }

    /** The things of a checklist, each a text or a text that is done or not. */
    fun items(key: String): List<ChecklistItem>? {
        val all = list(key) ?: return null
        if (all.length() > MOST_ITEMS) throw Refused("$MOST_ITEMS items are the most")
        return (0 until all.length()).map { i ->
            when (val item = all.opt(i)) {
                is String -> ChecklistItem(item.trim().cut(LONGEST_ITEM))
                is JSONObject -> AiFields(item).run { ChecklistItem(text("text", LONGEST_ITEM).orEmpty(), yes("done") ?: false) }
                else -> throw Refused("An item is not what PLANR expects")
            }
        }.filter { it.text.isNotEmpty() }
    }

    /** It can't do without [key]. */
    fun <T : Any> T?.orMissing(key: String): T = this ?: throw Refused("\"$key\" is missing")

    companion object {
        /** A checklist, as far as AI apps can read and write it. */
        const val MOST_ITEMS = 200
        const val LONGEST_ITEM = 500

        /** Each thing of a list, which must be [what] PLANR expects. */
        fun each(a: JSONArray, what: String, most: Int): List<AiFields> {
            if (a.length() > most) throw Refused("$most ${what}s are the most")
            return (0 until a.length()).map { AiFields(a.optJSONObject(it) ?: throw Refused("A $what is not what PLANR expects")) }
        }

        /** Seconds instead of milliseconds, or a century that nobody plans for. */
        fun orWrongYear(d: LocalDate) {
            if (d.year !in 2000..2199) throw Refused("The year ${d.year} can't be right")
        }

        /** A day mask as AI apps read it. */
        fun days(mask: Int): JSONArray = JSONArray(DayOfWeek.entries.filter { mask and dayBit(it) != 0 }.map { it.value })
    }
}

/** At most [most] letters, and never half of one: some take two places. */
internal fun String.cut(most: Int): String = if (length <= most) this else take(if (this[most - 1].isHighSurrogate()) most - 1 else most)

/** Whether [said] means the thing with this name. Capitals, spaces and the kind of quotes don't matter. */
internal fun String.isCalled(said: String): Boolean = plain() == said.plain()

private fun String.plain() = trim().replace('’', '\'').replace(SPACES, " ").lowercase(Locale.ROOT)

private val SPACES = Regex("""\s+""")
