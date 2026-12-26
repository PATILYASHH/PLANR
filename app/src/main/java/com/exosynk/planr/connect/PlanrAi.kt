package com.exosynk.planr.connect

import android.content.Context
import android.content.SharedPreferences
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.core.content.edit
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.notes.Note
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderCategory
import com.exosynk.planr.reminder.Reminders
import com.exosynk.planr.ui.widget.PlanrWidget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeParseException
import java.util.UUID

/**
 * "Share with AI through CONECTR": AI apps the user connects to CONECTR
 * (Claude, ChatGPT) can read PLANR's lists, reminders and notes, and suggest
 * new ones. Nothing changes in PLANR until the user accepts a suggestion.
 *
 * PLANR stays offline. It hands CONECTR a `planr-ai` v1 snapshot
 * (`call("aiSnapshot")`); CONECTR uploads it to the user's own account and
 * brings the AI apps' suggestions back (`call("aiRequests")`). What the user
 * did with each goes back with `call("aiAnswer")`. Format and actions:
 * CONECTR's `docs/superpowers/specs/2026-12-23-ai-mcp-design.md`.
 *
 * The switch is per phone (its own preferences, not in backups) and off by
 * default.
 */
object PlanrAi {

    const val FORMAT = "planr-ai"
    const val VERSION = 1

    /** CONECTR keeps at most 2 MB; Binder carries about 1 MB of UTF-16. */
    const val MAX_CHARS = 450_000
    private const val MAX_NOTE_CHARS = 4_000
    private const val MAX_DONE = 200

    val ACTIONS = setOf("add_reminder", "complete_reminder", "update_reminder", "add_note")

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

    /** Keeps what was chosen, and shares more or less at once. */
    suspend fun choose(context: Context, c: AiChoices) {
        prefs(context).edit(commit = true) {
            putStringSet(WITHOUT, c.without.map { it.name }.toSet())
            putBoolean(REMINDERS, c.reminders).putBoolean(ALARMS, c.alarms).putBoolean(NAMES, c.names)
        }
        _choices.value = c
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

    // ── The snapshot ────────────────────────────────────────────────────────

    /** Pure: the snapshot. Open reminders all; the latest [MAX_DONE] done ones. */
    fun buildSnapshot(
        lists: List<ReminderCategory>,
        reminders: List<Reminder>,
        notes: List<Note>,
        now: Long,
    ): JSONObject {
        val done = reminders.filter { it.completed }
            .sortedByDescending { it.completedAt ?: 0L }.take(MAX_DONE)
        val shown = reminders.filterNot { it.completed } + done
        val root = JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("updatedAt", now)
            .put("lists", JSONArray().apply {
                lists.forEach { put(JSONObject().put("id", it.id).put("name", it.name)) }
            })
            .put("reminders", JSONArray().apply {
                shown.forEach { r ->
                    put(
                        JSONObject()
                            .put("id", r.id)
                            .put("title", r.title)
                            .put("notes", r.notes.ifBlank { null } ?: JSONObject.NULL)
                            .put("dueAt", r.dueAt ?: JSONObject.NULL)
                            .put("allDay", r.allDay)
                            .put("listId", r.categoryId ?: JSONObject.NULL)
                            .put("completed", r.completed)
                            .put("repeat", r.repeatRule.name.lowercase()),
                    )
                }
            })
        // Notes last, newest first, as many as fit.
        var room = MAX_CHARS - root.toString().length - 32
        val kept = JSONArray()
        for (n in notes.filterNot { it.archived || it.isEmpty }.sortedByDescending { it.updatedAt }) {
            val o = JSONObject()
                .put("id", n.id)
                .put("title", n.title)
                .put("body", n.preview.take(MAX_NOTE_CHARS))
                .put("updatedAt", n.updatedAt)
            val size = o.toString().length + 1
            if (size > room) break
            room -= size
            kept.put(o)
        }
        return root.put("notes", kept)
    }

    private val publishing = Mutex()

    /** Reads PLANR and hands CONECTR the snapshot, if the switch is on. Blocking IPC. */
    suspend fun publish(context: Context): Boolean = publishing.withLock {
        if (!isOn(context)) return@withLock false
        val db = PlanrApp.instance.db
        val json = buildSnapshot(
            db.reminderCategoryDao().getAll(),
            db.reminderDao().getAll(),
            db.noteDao().getAll(),
            System.currentTimeMillis(),
        ).toString()
        Conectr.sendAiSnapshot(context, json)
    }

    // ── Suggestions ─────────────────────────────────────────────────────────

    data class Suggestion(
        val id: String,
        val action: String,
        val payload: JSONObject,
        val summary: String,
    ) {
        val supported: Boolean get() = action in ACTIONS
    }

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
                Suggestion(id, action, payload, summary)
            }
        } catch (e: JSONException) {
            emptyList()
        }
    }

    private val _suggestions = MutableStateFlow<List<Suggestion>>(emptyList())

    /** What's waiting, as last read from CONECTR, minus what's been answered here. */
    val suggestions: StateFlow<List<Suggestion>> = _suggestions

    /** Reads CONECTR's list again, minus what this phone already answered. Blocking IPC. */
    fun refresh(context: Context) {
        _suggestions.value = if (isOn(context)) {
            val answered = answers(context).answered()
            parseSuggestions(Conectr.aiRequests(context)).filterNot { it.id in answered }
        } else {
            emptyList()
        }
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

    /** Why a suggestion can't be applied as it stands. */
    class ApplyException(message: String) : Exception(message)

    /** What one change will do to PLANR: pure, so it can be tested. */
    sealed interface Change {
        data class AddReminder(val reminder: Reminder) : Change
        data class Complete(val id: Long) : Change
        data class Update(val reminder: Reminder) : Change
        data class AddNote(val note: Note) : Change
    }

    private fun text(p: JSONObject, key: String, max: Int): String? =
        if (p.isNull(key)) null else p.optString(key).trim().takeIf { it.isNotEmpty() }?.take(max)

    private fun long(p: JSONObject, key: String): Long? {
        if (!p.has(key) || p.isNull(key)) return null
        val v = p.opt(key)
        return (v as? Number)?.toLong() ?: throw ApplyException("$key must be a number")
    }

    /**
     * Pure: turns [s] into a [Change] against PLANR as it is ([find] looks a
     * reminder up, [listExists] a list). Throws [ApplyException] when it can't.
     */
    fun plan(
        s: Suggestion,
        find: (Long) -> Reminder?,
        listExists: (Long) -> Boolean,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Change {
        val p = s.payload
        return when (s.action) {
            "add_reminder" -> {
                val title = text(p, "title", 120) ?: throw ApplyException("The reminder needs a title")
                val dueAt = long(p, "dueAt")
                val date = text(p, "date", 10)
                val allDay = dueAt == null && date != null
                val due = dueAt ?: date?.let {
                    try {
                        LocalDate.parse(it).atStartOfDay(zone).toInstant().toEpochMilli()
                    } catch (e: DateTimeParseException) {
                        throw ApplyException("date must be like 2026-12-24")
                    }
                } ?: throw ApplyException("The reminder needs a time or a date")
                val listId = long(p, "listId")?.takeIf(listExists)
                Change.AddReminder(
                    Reminder(
                        title = title,
                        notes = text(p, "notes", 1000).orEmpty(),
                        dueAt = due,
                        allDay = allDay,
                        categoryId = listId,
                        createdAt = now,
                    ),
                )
            }
            "complete_reminder" -> {
                val r = long(p, "id")?.let(find) ?: throw ApplyException("That reminder isn't in PLANR any more")
                if (r.completed) throw ApplyException("It's already done")
                Change.Complete(r.id)
            }
            "update_reminder" -> {
                val r = long(p, "id")?.let(find) ?: throw ApplyException("That reminder isn't in PLANR any more")
                if (r.fromXpenc) throw ApplyException("XPENC owns that reminder; change it in XPENC")
                val dueAt = long(p, "dueAt")
                val title = text(p, "title", 120)
                val notes = if (p.has("notes")) p.optString("notes").take(1000) else null
                if (title == null && notes == null && dueAt == null) throw ApplyException("Nothing to change")
                Change.Update(
                    r.copy(
                        title = title ?: r.title,
                        notes = notes ?: r.notes,
                        dueAt = dueAt ?: r.dueAt,
                        allDay = if (dueAt != null) false else r.allDay,
                    ),
                )
            }
            "add_note" -> {
                val title = text(p, "title", 120) ?: throw ApplyException("The note needs a title")
                val body = if (p.isNull("body")) "" else p.optString("body").take(8000)
                Change.AddNote(Note(title = title, body = body, createdAt = now, updatedAt = now))
            }
            else -> throw ApplyException("PLANR can't do \"${s.action}\" yet")
        }
    }

    /**
     * Applies [s] and tells CONECTR. Returns the error to show, or null when
     * it went in. Once per suggestion, whatever CONECTR still lists: the
     * answer is written down before PLANR changes anything, so not even
     * closing PLANR halfway can add it twice. Blocking IPC.
     */
    suspend fun accept(context: Context, s: Suggestion): String? {
        synchronized(answerLock) {
            if (s.id in answers(context).answered() || !answering.add(s.id)) return "Already answered"
        }
        try {
            remember(context, AiAnswers.Answer(s.id, "failed", failure(AiAnswers.INTERRUPTED)))
            val db = PlanrApp.instance.db
            var error: String? = null
            val answer = try {
                val lists = db.reminderCategoryDao().getAll().map { it.id }.toSet()
                val reminders = db.reminderDao().getAll().associateBy { it.id }
                val result = JSONObject()
                when (val change = plan(s, { reminders[it] }, { it in lists }, System.currentTimeMillis())) {
                    is Change.AddReminder -> result.put("reminderId", Reminders.save(context, change.reminder))
                    is Change.Complete -> Reminders.complete(context, change.id).also { result.put("reminderId", change.id) }
                    is Change.Update -> result.put("reminderId", Reminders.save(context, change.reminder))
                    is Change.AddNote -> {
                        result.put("noteId", db.noteDao().upsert(change.note))
                        PlanrWidget.refresh(context)
                    }
                }
                AiAnswers.Answer(s.id, "applied", result.toString())
            } catch (e: ApplyException) {
                error = e.message
                AiAnswers.Answer(s.id, "failed", failure(e.message ?: "PLANR refused it"))
            } catch (e: Exception) {
                // PLANR's own storage failing: say so to the AI app too, not just here.
                if (e is kotlinx.coroutines.CancellationException) throw e
                error = "Something went wrong"
                AiAnswers.Answer(s.id, "failed", failure("PLANR could not save it"))
            }
            remember(context, answer)
            answered(s.id)
            synchronized(answerLock) { answering.remove(s.id) }
            deliverAnswers(context)
            if (error == null) publish(context)
            return error
        } finally {
            synchronized(answerLock) { answering.remove(s.id) }
        }
    }

    private fun failure(message: String) = JSONObject().put("error", message).toString()

    /** Turns [s] down. Blocking IPC. */
    fun reject(context: Context, s: Suggestion) {
        synchronized(answerLock) {
            if (s.id in answering) return
            val all = answers(context)
            if (s.id !in all.answered()) all.remember(AiAnswers.Answer(s.id, "rejected"))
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

    /** What an Accept from CONECTR's notification came to. */
    data class AcceptOutcome(val message: String, val applied: Boolean)

    /**
     * Accept tapped on CONECTR's notification: applies suggestion [id] once
     * CONECTR confirms [token] (so no other app can accept one by launching
     * PLANR). Returns what to tell the user, or null when the token wasn't
     * CONECTR's. Blocking IPC.
     */
    suspend fun acceptFromNotification(context: Context, id: String, token: String): AcceptOutcome? {
        if (!Conectr.aiConfirmAccept(context, id, token)) return null
        if (!isOn(context)) return AcceptOutcome("Turn on Share with AI in Settings → Connected apps first", false)
        refresh(context)
        val s = suggestions.value.firstOrNull { it.id == id }
            ?: return AcceptOutcome("PLANR couldn't find that suggestion in CONECTR's list", false)
        if (!s.supported) return AcceptOutcome("PLANR can't do this one yet", false)
        val error = accept(context, s)
        return if (error == null) AcceptOutcome("Added: ${s.summary}", true)
        else AcceptOutcome("Couldn't add it: $error", false)
    }

    // ── Keeping in step ─────────────────────────────────────────────────────

    private var observer: ContentObserver? = null

    /** Reads the suggestions again whenever CONECTR's list changes, while PLANR is alive. */
    fun watch(context: Context) {
        if (observer != null) return
        val app = context.applicationContext
        val o = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                PlanrApp.instance.appScope.launch { runCatching { refresh(app) } }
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
        refresh(context)
    }
}
