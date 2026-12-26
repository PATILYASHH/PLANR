package com.exosynk.planr.connect

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.edit
import com.exosynk.planr.routine.Routine
import com.exosynk.planr.routine.Trigger
import org.json.JSONArray
import org.json.JSONObject

/**
 * Where you are, as far as your routines ask: "at Home since 18:12". PLANR doesn't follow anyone. ExoMaps
 * notices it, CONECTR carries it over on this phone, and PLANR keeps only the last word: names and times,
 * no coordinates and no addresses.
 */
object PlaceNews {

    const val EXOMAPS = "com.exosynk.exomaps"

    /** Keep in step with MainActivity in ExoMaps. */
    private const val TELL_PLANR = "com.exosynk.exomaps.extra.TELL_PLANR"

    data class Place(val id: String, val name: String)

    /** The next thing to set up before PLANR hears anything. */
    enum class Missing { CONECTR, NEWER_CONECTR, REFUSED, EXOMAPS, YES }

    /** Null values: ExoMaps watches it, and doesn't know yet. */
    private class News(val places: Map<Pair<String, Int>, Boolean?>, val networks: Map<String, Boolean?>)

    fun missing(c: Context): Missing? = when {
        !Conectr.installed(c) -> Missing.CONECTR
        said(c) == Conectr.Status.OUTDATED -> Missing.NEWER_CONECTR
        said(c) == Conectr.Status.REFUSED -> Missing.REFUSED
        !hasExoMaps(c) -> Missing.EXOMAPS
        last(c) == null -> Missing.YES
        else -> null
    }

    /** The places in ExoMaps, in its own order. */
    fun places(c: Context): List<Place> = last(c)?.optJSONArray("places").objects().mapNotNull { p ->
        val id = p.optString("id")
        val name = p.optString("name").trim().take(80)
        if (id.isEmpty() || name.isEmpty()) null else Place(id, name)
    }.distinctBy { it.id }

    /** Null when PLANR doesn't know. */
    fun isThere(c: Context, p: Trigger.Place): Boolean? = news(c)?.places?.get(p.id to p.metres)

    fun isOn(c: Context, network: String): Boolean? = news(c)?.networks?.get(network)

    /** Whether ExoMaps looks out for it, even if it doesn't know yet. */
    fun isWatched(c: Context, t: Trigger): Boolean = when (t) {
        is Trigger.Place -> news(c)?.places?.containsKey(t.id to t.metres) == true
        is Trigger.Wifi -> news(c)?.networks?.containsKey(t.name) == true
        else -> true
    }

    /** Until when PLANR goes by the last word if nothing newer comes. Null when there is none to go by. */
    fun goodUntil(c: Context): Long? = last(c)?.optJSONObject("news")?.let { it.optLong("at") + GOOD_FOR }?.takeIf { it > System.currentTimeMillis() }

    /** Whether CONECTR was asked just now. What it said before that may not be true any more. */
    fun isFresh(c: Context): Boolean = System.currentTimeMillis() - prefs(c).getLong(READ, 0) in 0..ASK_AFTER

    /** Asks CONECTR for the last word. Blocking, off the main thread. */
    @Synchronized
    fun refresh(c: Context) {
        val reply = Conectr.readPlaces(c)
        prefs(c).edit {
            putLong(READ, System.currentTimeMillis())
            putString(SAID, reply.status.name)
            if (understood(reply.json) == null) remove(NEWS) else putString(NEWS, reply.json)
            // CONECTR has forgotten what to watch for, or never heard it.
            if (reply.watch != prefs(c).getString(TOLD, null)) remove(TOLD)
        }
    }

    /** Has only what the switched-on routines ask for watched: which place and how close, and which networks. */
    fun watch(c: Context, routines: List<Routine>) {
        val asked = routines.filter { it.enabled }.flatMap { it.parsedTrigger.conditions }
        val places = asked.filterIsInstance<Trigger.Place>().filter { it.id.isNotEmpty() }.map { it.id to it.metres }.distinct().sortedWith(compareBy({ it.first }, { it.second }))
        val networks = asked.filterIsInstance<Trigger.Wifi>().map { it.name }.filter { it.isNotEmpty() }.distinct().sorted()
        val told = prefs(c).getString(TOLD, null)
        if (told == null && places.isEmpty() && networks.isEmpty()) return
        val list = JSONObject().put("version", VERSION)
            .put("places", JSONArray(places.map { (id, metres) -> JSONObject().put("id", id).put("metres", metres) }))
            .put("wifi", JSONArray(networks)).toString()
        if (list != told && Conectr.watch(c, list)) prefs(c).edit { putString(TOLD, list) }
    }

    /** ExoMaps, which then asks whether PLANR may hear when you arrive or leave, or says that it does. */
    fun openExoMaps(c: Context): Intent? = c.packageManager.getLaunchIntentForPackage(EXOMAPS)?.putExtra(TELL_PLANR, true)

    fun hasExoMaps(c: Context): Boolean = try {
        c.packageManager.getPackageInfo(EXOMAPS, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    private fun news(c: Context): News? {
        // It is told of what changes. Asking now and then is for when that got lost.
        if (!isFresh(c)) refresh(c)
        val news = last(c)?.optJSONObject("news") ?: return null
        // ExoMaps looks at least once an hour. If it doesn't, a routine must not run on for ever.
        if (System.currentTimeMillis() - news.optLong("at") !in -SLACK..GOOD_FOR) return null
        return News(
            news.optJSONArray("places").objects().associate { (it.optString("id") to it.optInt("metres")) to it.opt("there") as? Boolean },
            news.optJSONArray("wifi").objects().associate { it.optString("name") to it.opt("on") as? Boolean },
        )
    }

    /** Null until ExoMaps has said yes. */
    private fun last(c: Context): JSONObject? = understood(prefs(c).getString(NEWS, null))

    private fun understood(json: String?): JSONObject? {
        if (json == null || json.length > 500_000) return null
        val all = runCatching { JSONObject(json) }.getOrNull() ?: return null
        return all.takeIf { it.optInt("version") == VERSION && it.optJSONArray("places") != null }
    }

    private fun said(c: Context): Conectr.Status? = prefs(c).getString(SAID, null)?.let { s -> Conectr.Status.entries.firstOrNull { it.name == s } }

    private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull(::optJSONObject)

    private fun prefs(c: Context) = c.getSharedPreferences("place_news", Context.MODE_PRIVATE)

    /** For tests. */
    internal fun forget(c: Context) = prefs(c).edit(commit = true) { clear() }
    internal fun makeOld(c: Context) = prefs(c).edit(commit = true) { putLong(READ, System.currentTimeMillis() - ASK_AFTER - 1) }

    private const val VERSION = 1
    private const val READ = "read"
    private const val SAID = "said"
    private const val NEWS = "news"
    private const val TOLD = "told"
    private const val MINUTE = 60_000L
    private const val ASK_AFTER = 10 * MINUTE
    private const val GOOD_FOR = 120 * MINUTE
    private const val SLACK = 5 * MINUTE
}
