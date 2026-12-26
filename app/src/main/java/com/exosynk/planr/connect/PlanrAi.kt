package com.exosynk.planr.connect

import android.content.Context
import android.content.SharedPreferences
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.core.content.edit
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.engine.Notifier
import com.exosynk.planr.routine.RoutineNeeds
import com.exosynk.planr.time.TimeText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONException
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID

/**
 * "Share with AI through CONECTR": AI apps the person connects to CONECTR (Claude, ChatGPT) can read what
 * they share of PLANR ([AiSnapshot]) and suggest changes ([AiChange]). Nothing changes that they didn't
 * accept, or allow beforehand ([AiChoices]).
 *
 * PLANR stays offline. It hands CONECTR a `planr-ai` snapshot (`call("aiSnapshot")`); CONECTR uploads it to
 * the person's own account and brings the AI apps' suggestions back (`call("aiRequests")`). What became of
 * each goes back with `call("aiAnswer")`. The format is in `docs/superpowers/plans/2026-12-26-ai-apps.md`.
 *
 * What is chosen here is per phone (its own preferences, not in backups), and sharing is off at first.
 */
object PlanrAi {

    const val FORMAT = "planr-ai"
    const val VERSION = 1

    /** CONECTR keeps at most 2 MB; Binder carries about 1 MB of UTF-16. */
    const val MAX_CHARS = 450_000

    private const val PREFS = "planr_ai"
    private val AI_URI: Uri by lazy { Uri.parse("content://${Conectr.AUTHORITY}/ai") }

    // ── The switch ──────────────────────────────────────────────────────────

    private val _on = MutableStateFlow<Boolean?>(null)

    fun isOn(context: Context): Boolean =
        _on.value ?: prefs(context).getBoolean("on", false).also { _on.value = it }

    val on: StateFlow<Boolean?> get() = _on

    /** Turns sharing on or off. Off tells CONECTR to delete what AI apps could read. */
    suspend fun setOn(context: Context, on: Boolean) {
        val prefs = prefs(context)
        prefs.edit(commit = true) {
            putBoolean("on", on)
            // Who shared with PLANR 0.9 was never asked about the alarms, so turning it off and on again doesn't add them.
            if (!prefs.contains(ALARMS)) putBoolean(ALARMS, on)
        }
        _on.value = on
        _choices.value = read(prefs)
        if (on) {
            watch(context)
            publish(context)
            Conectr.aiSync(context)
        } else {
            Conectr.sendAiSnapshot(context, null)
            _suggestions.value = emptyList()
        }
    }

    // ── What they may do and see ────────────────────────────────────────────

    private const val WITHOUT = "without"
    private const val REMINDERS = "seesReminders"
    private const val ALARMS = "seesAlarms"
    private const val NAMES = "seesNames"
    private const val SALT = "salt"

    private val _choices = MutableStateFlow<AiChoices?>(null)

    /** Null until they are first asked for. */
    val choices: StateFlow<AiChoices?> get() = _choices

    fun choices(context: Context): AiChoices = _choices.value ?: read(prefs(context)).also { _choices.value = it }

    /** The same as far as it counts: a CONECTR that someone else built gets nothing done without asking. */
    private fun inForce(context: Context): AiChoices = choices(context).let { if (Conectr.isGenuine(context)) it else it.copy(without = emptySet()) }

    private val choosing = Mutex()

    /** Changes what was chosen, and shares more or less at once. */
    suspend fun choose(context: Context, how: AiChoices.() -> AiChoices) {
        // Two of them in a row both count.
        choosing.withLock {
            val c = choices(context).how()
            prefs(context).edit(commit = true) {
                putStringSet(WITHOUT, c.without.map { it.name }.toSet())
                putBoolean(REMINDERS, c.reminders).putBoolean(ALARMS, c.alarms).putBoolean(NAMES, c.names)
            }
            _choices.value = c
        }
        publish(context)
    }

    private fun read(prefs: SharedPreferences) = AiChoices().let { first ->
        AiChoices(
            without = prefs.getStringSet(WITHOUT, null).orEmpty().mapNotNull { name -> AiKind.entries.firstOrNull { it.name == name } }.toSet(),
            reminders = prefs.getBoolean(REMINDERS, first.reminders),
            alarms = prefs.getBoolean(ALARMS, first.alarms),
            names = prefs.getBoolean(NAMES, first.names),
        )
    }

    /** What this phone's [AiWorld.sign]s are made with. */
    internal fun salt(context: Context): String = prefs(context).run {
        getString(SALT, null) ?: UUID.randomUUID().toString().also { edit(commit = true) { putString(SALT, it) } }
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** For tests: as after a start of PLANR. */
    internal fun forget() {
        _on.value = null
        _choices.value = null
        observer = null
    }

    // ── What they can read ──────────────────────────────────────────────────

    private val publishing = Mutex()

    /** Reads PLANR and hands CONECTR what the person shares, if the switch is on. Blocking IPC. */
    suspend fun publish(context: Context): Boolean = publishing.withLock {
        if (!isOn(context)) return@withLock false
        val needs = RoutineNeeds(context)
        val json = AiSnapshot.build(AiWorld.read(PlanrApp.instance), inForce(context), TimeText.of(context), LocalDateTime.now(), ZoneId.systemDefault()) { r, names ->
            needs.of(r).map { if (names) it.short else it.unnamed }
        }
        Conectr.sendAiSnapshot(context, json.toString())
    }

    // ── Suggestions ─────────────────────────────────────────────────────────

    /** @param from the AI app it came from, as CONECTR knows it: "Claude". */
    data class Suggestion(val id: String, val action: String, val payload: JSONObject, val summary: String, val from: String? = null)

    /** Pure: CONECTR's `requests.json`. Empty when missing, signed out or unreadable. */
    fun parseSuggestions(json: String?): List<Suggestion> {
        if (json == null) return emptyList()
        return try {
            val root = JSONObject(json)
            if (!root.optBoolean("signedIn")) return emptyList()
            val list = root.optJSONArray("requests") ?: return emptyList()
            (0 until list.length()).mapNotNull { i ->
                val r = list.optJSONObject(i) ?: return@mapNotNull null
                val id = r.optString("id").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val action = r.optString("action").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val payload = r.optJSONObject("payload") ?: return@mapNotNull null
                val summary = r.optString("summary").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                Suggestion(id, action, payload, summary, name(r))
            }
        } catch (e: JSONException) {
            emptyList()
        }
    }

    /** Whatever an AI app calls itself, on one short line. */
    private fun name(r: JSONObject): String? =
        if (r.isNull("clientName")) null else r.optString("clientName").trim().replace(Regex("\\s+"), " ").cut(40).ifEmpty { null }

    private val _suggestions = MutableStateFlow<List<Suggestion>>(emptyList())

    /** What waits for an answer, as last read from CONECTR. */
    val suggestions: StateFlow<List<Suggestion>> = _suggestions

    /** CONECTR's list, minus what this phone already answered. */
    private fun waiting(context: Context): List<Suggestion> {
        val answered = answers(context).answered()
        return parseSuggestions(Conectr.aiRequests(context)).filterNot { it.id in answered }
    }

    private val takingIn = Mutex()

    /**
     * Reads CONECTR's list again. What the person lets happen without asking happens now, in the order it
     * was suggested, and they are told; the rest waits for their answer. Blocking IPC.
     */
    suspend fun takeIn(context: Context) = takingIn.withLock {
        if (!isOn(context)) {
            _suggestions.value = emptyList()
            return@withLock
        }
        val chosen = inForce(context)
        val (allowed, asked) = waiting(context).partition { s -> AiAction.of(s.action)?.let { !chosen.asksFirst(it) } == true }
        _suggestions.value = asked
        if (allowed.isEmpty()) return@withLock
        allowed.forEach { s ->
            val outcome = carryOut(context, s)
            // What couldn't be done is between PLANR and the AI app.
            val text = outcome.text ?: return@forEach
            Notifier.aiDid(context, s.id, s.from?.let { "$it ${text.told}" } ?: text.told.replaceFirstChar(Char::uppercase), text.news(), outcome.open)
        }
        deliverAnswers(context)
        publish(context)
    }

    // ── Answers ─────────────────────────────────────────────────────────────

    private fun answers(context: Context): AiAnswers {
        val prefs = prefs(context)
        return AiAnswers(
            read = { prefs.getString("answers", null) },
            write = { prefs.edit(commit = true) { putString("answers", it) } },
        )
    }

    /** Guards the answers list, and the suggestions being answered right now (a double tap, two screens). */
    private val answerLock = Any()
    private val answering = mutableSetOf<String>()

    private fun remember(context: Context, answer: AiAnswers.Answer) =
        synchronized(answerLock) { answers(context).remember(answer) }

    /** Hands CONECTR every answer it hasn't taken yet; the rest go on the next open. Blocking IPC. */
    fun deliverAnswers(context: Context) {
        val waiting = synchronized(answerLock) { answers(context).undelivered() }
        for (a in waiting) {
            // Still being applied: its real answer follows.
            if (a.result?.contains(AiAnswers.INTERRUPTED) == true && synchronized(answerLock) { a.id in answering }) continue
            if (Conectr.aiAnswer(context, a.id, a.status, a.result)) remember(context, a.asDelivered)
        }
    }

    /**
     * What an Accept came to.
     *
     * @param said what to tell the person: "Added: Buy a cake", "Couldn't do that: It's already done".
     * @param text what was done, null if nothing was.
     * @param open where it can be seen, as [com.exosynk.planr.ui.destinationFor] knows it.
     */
    data class Outcome(val said: String, val text: SuggestionText? = null, val open: String? = null) {
        val applied: Boolean get() = text != null
    }

    /** Does what [s] asks for, and tells CONECTR. Blocking IPC. */
    suspend fun accept(context: Context, s: Suggestion): Outcome {
        val outcome = carryOut(context, s)
        deliverAnswers(context)
        if (outcome.applied) publish(context)
        return outcome
    }

    /** One after the other: what the second one finds is what the first one left. */
    private val changing = Mutex()

    /**
     * Changes PLANR, once per suggestion, whatever CONECTR still lists: the answer is written down before
     * anything changes, so not even closing PLANR halfway can do it twice.
     */
    private suspend fun carryOut(context: Context, s: Suggestion): Outcome {
        synchronized(answerLock) {
            if (s.id in answers(context).answered() || !answering.add(s.id)) return Outcome("That one is answered already")
        }
        try {
            remember(context, AiAnswers.Answer(s.id, "failed", failure(AiAnswers.INTERRUPTED)))
            val (outcome, answer) = try {
                changing.withLock {
                    val app = PlanrApp.instance
                    val world = AiWorld.read(app)
                    val now = LocalDateTime.now()
                    val change = planned(s, world, now)
                    val text = said(change, world, TimeText.of(context), now, done = true)
                    val result = change.apply(app)
                    Outcome("${text.did}: ${text.title}", text, change.open(result)) to AiAnswers.Answer(s.id, "applied", result.toString())
                }
            } catch (e: Refused) {
                Outcome("Couldn't do that: ${e.message}") to AiAnswers.Answer(s.id, "failed", failure(e.message))
            } catch (e: Exception) {
                // PLANR's own storage failing: say so to the AI app too, not just here.
                if (e is CancellationException) throw e
                Outcome("Something went wrong") to AiAnswers.Answer(s.id, "failed", failure("PLANR could not save it"))
            }
            remember(context, answer)
            answered(s.id)
            return outcome
        } finally {
            synchronized(answerLock) { answering.remove(s.id) }
        }
    }

    private fun failure(message: String?) = JSONObject().put("error", message ?: "PLANR refused it").toString()

    /** Turns [s] down. [why]: it couldn't have been done anyway, which the AI app should know. Blocking IPC. */
    fun reject(context: Context, s: Suggestion, why: String? = null) {
        synchronized(answerLock) {
            if (s.id in answering) return
            val all = answers(context)
            if (s.id !in all.answered()) all.remember(AiAnswers.Answer(s.id, "rejected", why?.let(::failure)))
        }
        answered(s.id)
        deliverAnswers(context)
    }

    private fun answered(id: String) {
        _suggestions.value = _suggestions.value.filterNot { it.id == id }
    }

    // ── From CONECTR's notification ─────────────────────────────────────────

    /** Extras CONECTR puts on PLANR's launch intent (its MainActivity). */
    const val EXTRA_ACCEPT = "com.yash.xpenc.conectr.extra.AI_ACCEPT"
    const val EXTRA_TOKEN = "com.yash.xpenc.conectr.extra.AI_TOKEN"
    const val EXTRA_OPEN = "com.yash.xpenc.conectr.extra.AI_OPEN"

    /**
     * Accept tapped on CONECTR's notification: does what suggestion [id] asks for once CONECTR confirms
     * [token] (so no other app can accept one by launching PLANR). Null when the token wasn't CONECTR's.
     * Blocking IPC.
     */
    suspend fun acceptFromNotification(context: Context, id: String, token: String): Outcome? {
        if (!Conectr.aiConfirmAccept(context, id, token)) return null
        if (!isOn(context)) return Outcome("Turn on Share with AI in Settings → Connected apps first")
        val s = parseSuggestions(Conectr.aiRequests(context)).firstOrNull { it.id == id } ?: return Outcome("PLANR couldn't find that suggestion in CONECTR's list")
        return accept(context, s)
    }

    // ── Keeping in step ─────────────────────────────────────────────────────

    private var observer: ContentObserver? = null

    /** Reads the suggestions again whenever CONECTR's list changes, while PLANR is alive. */
    fun watch(context: Context) {
        if (observer != null) return
        val app = context.applicationContext
        val o = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                PlanrApp.instance.appScope.launch { runCatching { takeIn(app) } }
            }
        }
        runCatching { app.contentResolver.registerContentObserver(AI_URI, true, o) }
            .onSuccess { observer = o }
    }

    /** PLANR opened: answers CONECTR missed, a fresh snapshot, a fresh round of suggestions. */
    suspend fun onOpen(context: Context) {
        if (!isOn(context)) return
        watch(context)
        deliverAnswers(context)
        publish(context)
        Conectr.aiSync(context)
        takeIn(context)
    }
}
