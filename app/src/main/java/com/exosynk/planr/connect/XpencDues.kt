package com.exosynk.planr.connect

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import androidx.core.content.edit
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderCategory
import com.exosynk.planr.reminder.Reminders
import com.exosynk.planr.ui.widget.PlanrWidget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * XPENC's dues as PLANR reminders: cash reminders, Auto rules (bills,
 * subscriptions, a loan's EMI, a goal's auto-save), loan EMIs with no Auto
 * rule, card bills, and money lent or borrowed with a due date.
 *
 * XPENC hands them to CONECTR (`XpencProvider.call("dues")`), and PLANR reads
 * them back from CONECTR (`PlanrProvider.call("dues")`). Each due becomes one
 * all-day reminder keyed `xpenc:<kind>:<id>`. XPENC owns it: every sync
 * updates its title and date and removes it once it's gone from XPENC. Ticking
 * it off in PLANR is only a note to self; paying is still done in XPENC.
 *
 * The feed, written by XPENC (`lib/core/connector/dues/dues_feed.dart`):
 * ```json
 * {"format": "xpenc-dues", "version": 1, "updatedAt": 1764480000000,
 *  "dues": [{"key": "bill:5", "kind": "bill", "title": "Netflix",
 *            "amount": "₹649", "direction": "pay", "due": "2026-12-05",
 *            "notifyDaysBefore": 3}]}
 * ```
 * An Auto rule into a loan or goal adds `"into": "loan" | "goal"` and
 * `"account"` (that loan's or goal's name); a loan with no Auto rule comes as
 * `kind: "emi"`.
 */
object XpencDues {

    const val KEY_PREFIX = "xpenc:"
    const val FORMAT = "xpenc-dues"
    const val CATEGORY_NAME = "XPENC"
    private const val CATEGORY_COLOR = 0xFF3DDC97.toInt()
    private const val MAX_DUES = 300
    private const val MAX_EARLY_DAYS = 7

    enum class Kind { REMINDER, BILL, INCOME, CARD, EMI, LENT, BORROWED }

    /** What an Auto rule pays into, when it isn't a plain bill. */
    enum class Into { LOAN, GOAL }

    data class Due(
        val key: String,
        val kind: Kind,
        val title: String,
        val amount: String?,
        /** True when the money comes in (collect, salary, a loan repaid to you). */
        val incoming: Boolean,
        val date: LocalDate,
        val notifyDaysBefore: Int,
        val into: Into? = null,
        /** The loan's or goal's name, with [into]. */
        val account: String? = null,
    )

    data class Feed(val updatedAt: Long, val dues: List<Due>)

    private val DAY: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    private val SHORT_DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())

    /** Parses CONECTR's reply. Null when it isn't a feed this version understands. */
    fun parse(json: String): Feed? {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
        if (root.optString("format") != FORMAT || root.optInt("version", 0) != 1) return null
        val list = root.optJSONArray("dues") ?: return Feed(root.optLong("updatedAt"), emptyList())
        val dues = (0 until minOf(list.length(), MAX_DUES)).mapNotNull { i ->
            val o = list.optJSONObject(i) ?: return@mapNotNull null
            val key = o.optString("key").takeIf { KEY.matches(it) } ?: return@mapNotNull null
            val kind = runCatching { Kind.valueOf(o.optString("kind").uppercase(Locale.ROOT)) }.getOrNull()
                ?: return@mapNotNull null
            val title = o.optString("title").trim().take(80).ifBlank { return@mapNotNull null }
            val date = runCatching { LocalDate.parse(o.optString("due"), DAY) }.getOrNull() ?: return@mapNotNull null
            Due(
                key = key,
                kind = kind,
                title = title,
                amount = o.optString("amount").trim().take(32).takeIf { it.isNotEmpty() },
                incoming = o.optString("direction") == "receive",
                date = date,
                notifyDaysBefore = o.optInt("notifyDaysBefore", 0).coerceIn(0, MAX_EARLY_DAYS),
                into = when (o.optString("into")) {
                    "loan" -> Into.LOAN
                    "goal" -> Into.GOAL
                    else -> null
                },
                account = o.optString("account").trim().take(80).takeIf { it.isNotEmpty() },
            )
        }.distinctBy { it.key }
        return Feed(root.optLong("updatedAt"), dues)
    }

    private val KEY = Regex("^[a-z]{1,16}:[0-9]{1,18}$")

    /** "Pay Rent", "Netflix auto-pay"… in words that say what to do. */
    fun titleFor(d: Due): String = when (d.kind) {
        Kind.REMINDER -> if (d.incoming) "Collect: ${d.title}" else "Pay: ${d.title}"
        Kind.BILL -> when (d.into) {
            Into.LOAN -> "${d.account ?: d.title} EMI"
            Into.GOAL -> "Save for ${d.account ?: d.title}"
            null -> "${d.title} auto-pay"
        }
        Kind.EMI -> "Pay ${d.title} EMI"
        Kind.INCOME -> "${d.title} expected"
        Kind.CARD -> "Pay ${d.title} card bill"
        Kind.LENT -> "Collect from ${d.title}"
        Kind.BORROWED -> "Repay ${d.title}"
    }

    fun notesFor(d: Due): String {
        val what = listOfNotNull(d.amount, "due ${d.date.format(SHORT_DAY)}").joinToString(" · ")
        val hint = when (d.kind) {
            Kind.BILL -> if (d.into == Into.LOAN) {
                "XPENC posts the EMI by itself on the day — keep the money in the account."
            } else {
                "XPENC posts it by itself on the day."
            }
            Kind.INCOME -> "XPENC records it by itself on the day."
            else -> "Mark it paid in XPENC."
        }
        return "$what\nFrom XPENC, through CONECTR. $hint"
    }

    /** The amount that [notesFor] put into a reminder's notes, if XPENC sent one. */
    fun amountIn(notes: String): String? = notes.lineSequence().first().substringBefore(" · ", "").ifBlank { null }

    /** What one sync writes: reminders to save, and ids to delete. */
    data class Plan(val upserts: List<Reminder>, val deletes: List<Long>) {
        val isEmpty get() = upserts.isEmpty() && deletes.isEmpty()
    }

    /**
     * Pure (unit-tested). [existing] are the reminders already carrying an
     * `xpenc:` key.
     *
     * - Ticked-off ones stay ticked off until XPENC moves the date (a bill's
     *   next month), then come back.
     * - One the user deleted ([dismissed]: key → the due it was deleted at)
     *   stays gone for that date, and returns only for a new one.
     * - A bill or income whose day has passed was posted by XPENC itself: an
     *   open reminder for it is ticked off, and none is made for it. (XPENC
     *   only moves the date the next time it opens.)
     * - Open ones XPENC no longer lists are removed; ticked-off ones are kept
     *   as history.
     */
    fun plan(
        existing: List<Reminder>,
        dues: List<Due>,
        categoryId: Long?,
        dismissed: Map<String, Long> = emptyMap(),
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Plan {
        val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val upserts = mutableListOf<Reminder>()
        val deletes = mutableListOf<Long>()
        val byKey = existing.groupBy { it.externalKey }
        // A key is only ever on one reminder; drop any stray copy.
        byKey.values.forEach { same -> same.drop(1).forEach { deletes += it.id } }
        val wanted = dues.associateBy { KEY_PREFIX + it.key }

        for ((key, d) in wanted) {
            val dueAt = d.date.atStartOfDay(zone).toInstant().toEpochMilli()
            val title = titleFor(d)
            val notes = notesFor(d)
            val early = d.notifyDaysBefore * 24 * 60
            val current = byKey[key]?.firstOrNull()
            val postsItself = (d.kind == Kind.BILL || d.kind == Kind.INCOME) && d.date.isBefore(today)
            when {
                current == null && (postsItself || dismissed[key] == dueAt) -> Unit
                current == null -> upserts += Reminder(
                    title = title, notes = notes, dueAt = dueAt, allDay = true, earlyMinutes = early,
                    categoryId = categoryId, externalKey = key,
                )
                current.completed && current.dueAt == dueAt -> Unit // done for this date
                postsItself -> upserts += current.copy(
                    title = title, notes = notes, dueAt = dueAt,
                    completed = true, completedAt = now, snoozedUntil = 0,
                )
                else -> {
                    val next = current.copy(
                        title = title, notes = notes, dueAt = dueAt, allDay = true, earlyMinutes = early,
                        completed = false, completedAt = null,
                        snoozedUntil = if (current.dueAt == dueAt) current.snoozedUntil else 0,
                        categoryId = current.categoryId ?: categoryId,
                    )
                    if (next != current) upserts += next
                }
            }
        }
        existing.forEach { r ->
            if (r.externalKey !in wanted && !r.completed && r.id !in deletes) deletes += r.id
        }
        return Plan(upserts, deletes)
    }

    // ── Running it ────────────────────────────────────────────────────────────

    /** How the last sync went, for Settings. */
    data class State(
        val status: Conectr.Status? = null,
        /** CONECTR answered, but XPENC isn't sharing (its switch is off, or it hasn't opened yet). */
        val xpencSharing: Boolean = false,
        val count: Int = 0,
        val syncedAt: Long = 0L,
        /** When XPENC last sent its dues (XPENC only does that while it's open). */
        val sentAt: Long = 0L,
    )

    private const val PREFS = "xpenc_dues"
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    private val mutex = Mutex()

    private fun load(context: Context) {
        if (_state.value.syncedAt != 0L) return
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _state.value = State(
            status = p.getString("status", null)?.let { runCatching { Conectr.Status.valueOf(it) }.getOrNull() },
            xpencSharing = p.getBoolean("sharing", false),
            count = p.getInt("count", 0),
            syncedAt = p.getLong("at", 0L),
            sentAt = p.getLong("sentAt", 0L),
        )
    }

    fun current(context: Context): State {
        load(context)
        return _state.value
    }

    private fun record(context: Context, s: State) {
        _state.value = s
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putString("status", s.status?.name)
            putBoolean("sharing", s.xpencSharing)
            putInt("count", s.count)
            putLong("at", s.syncedAt)
            putLong("sentAt", s.sentAt)
        }
    }

    /**
     * Reads CONECTR and brings the reminders in step. Does nothing while the
     * switch is off. If CONECTR can't be reached, existing reminders are kept:
     * only a real answer ("XPENC shares nothing") clears them.
     */
    suspend fun sync(context: Context): State = mutex.withLock {
        val app = PlanrApp.instance
        if (!app.settings.current.xpencDues) return@withLock current(context)
        val reply = Conectr.readDues(context)
        if (reply.status != Conectr.Status.OK) {
            return@withLock current(context).copy(status = reply.status).also { record(context, it) }
        }
        val feed = reply.json?.let { parse(it) }
        val dues = feed?.dues.orEmpty()
        val dao = app.db.reminderDao()
        val existing = dao.withExternalPrefix(KEY_PREFIX)
        val categoryId = if (dues.isEmpty()) null else category(app)
        val gone = dismissed(context)
        applyPlan(context, plan(existing, dues, categoryId, gone))
        // Forget dismissals for dues XPENC no longer lists.
        val live = dues.map { KEY_PREFIX + it.key }.toSet()
        if (gone.keys.any { it !in live }) saveDismissed(context, gone.filterKeys { it in live })
        State(
            Conectr.Status.OK,
            xpencSharing = feed != null,
            count = dues.size,
            syncedAt = System.currentTimeMillis(),
            sentAt = feed?.updatedAt ?: 0L,
        ).also { record(context, it) }
    }

    // ── Dismissed: deleted by the user, kept gone for that due date ─────────

    private const val K_DISMISSED = "dismissed"

    private fun dismissed(context: Context): Map<String, Long> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(K_DISMISSED, null) ?: return emptyMap()
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyMap()
        return o.keys().asSequence().associateWith { o.optLong(it) }
    }

    private fun saveDismissed(context: Context, map: Map<String, Long>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putString(K_DISMISSED, JSONObject().apply { map.forEach { (k, v) -> put(k, v) } }.toString())
        }
    }

    /** The user deleted [r] in PLANR: don't bring it back for this due date. */
    fun dismiss(context: Context, r: Reminder) {
        val key = r.externalKey?.takeIf { r.fromXpenc } ?: return
        val due = r.dueAt ?: return
        saveDismissed(context, dismissed(context) + (key to due))
    }

    /** The switch went off: removes XPENC reminders still open. Ticked-off ones stay as history. */
    suspend fun clear(context: Context) = mutex.withLock {
        val existing = PlanrApp.instance.db.reminderDao().withExternalPrefix(KEY_PREFIX)
        applyPlan(context, Plan(emptyList(), existing.filterNot { it.completed }.map { it.id }))
        record(context, State())
    }

    private suspend fun applyPlan(context: Context, plan: Plan) {
        if (plan.isEmpty) return
        val dao = PlanrApp.instance.db.reminderDao()
        plan.deletes.forEach { Reminders.delete(context, it, byUser = false) }
        plan.upserts.forEach { r ->
            val rowId = dao.upsert(r)
            Reminders.schedule(context, if (r.id != 0L) r.id else rowId)
        }
        PlanrWidget.refresh(context)
    }

    /** The "XPENC" list, made the first time a due arrives (and again if the user deleted it). */
    private suspend fun category(app: PlanrApp): Long {
        val dao = app.db.reminderCategoryDao()
        dao.getAll().firstOrNull { it.name == CATEGORY_NAME }?.let { return it.id }
        return dao.upsert(ReminderCategory(name = CATEGORY_NAME, color = CATEGORY_COLOR))
    }

    private var observer: ContentObserver? = null

    /**
     * Syncs as soon as CONECTR says XPENC sent something new, while PLANR's
     * process is alive. Opening PLANR and the hourly tick cover the rest.
     */
    fun watch(context: Context) {
        if (observer != null) return
        val app = context.applicationContext
        val o = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                PlanrApp.instance.appScope.launch { runCatching { sync(app) } }
            }
        }
        runCatching { app.contentResolver.registerContentObserver(Conectr.URI, true, o) }
            .onSuccess { observer = o }
    }
}
