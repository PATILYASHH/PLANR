package com.exosynk.planr.connect

import android.content.Context
import androidx.core.content.edit
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.data.BackupManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * A backup CONECTR pulled from PLANR's cloud backup (another phone's), taken
 * in the way XPENC takes in its own (`XPENC/lib/features/connector/
 * connector_inbox_runner.dart`): CONECTR does all the cloud work, PLANR only
 * reads what's waiting from `PlanrProvider` on the phone.
 *
 * - Nothing of this phone's would be lost (its data is exactly what the last
 *   sync left) → taken in by itself.
 * - This phone has changes of its own → asked first ([asking]).
 * - Already taken in → CONECTR is only told.
 *
 * "What the last sync left" is CONECTR's `baseFileSha`: the file this phone's
 * data is built on. PLANR remembers, for each backup file it wrote or took in,
 * the fingerprint of the data it held ([recordWritten], [recordImported]), so
 * it can tell whether the data now is still that.
 */
object ConectrInbox {

    data class Pending(val sha: String, val deviceName: String, val backupModifiedAt: String)

    /** CONECTR's `planr/inbox.json` (the same shape as XPENC's). */
    data class Inbox(val baseFileSha: String?, val pending: Pending?)

    enum class Action {
        NOTHING,

        /** Already taken in: only tell CONECTR. */
        CONFIRM,

        /** This phone's data is exactly what the last sync left: take it in. */
        APPLY_NOW,

        /** This phone has data the waiting backup doesn't: the user decides. */
        ASK,
    }

    data class Entry(val sha: String, val fingerprint: String, val importedAt: Long?)

    fun parse(json: String): Inbox? = runCatching {
        val root = JSONObject(json)
        val p = root.optJSONObject("pending")
        Inbox(
            baseFileSha = root.optString("baseFileSha").takeIf { it.isNotEmpty() && it != "null" },
            pending = p?.let {
                Pending(
                    sha = it.getString("sha"),
                    deviceName = it.optString("deviceName").takeIf { n -> n.isNotBlank() && n != "null" }
                        ?: "another phone",
                    backupModifiedAt = it.optString("backupModifiedAt"),
                )
            },
        )
    }.getOrNull()

    /** Pure (unit-tested): XPENC's `decideInbox`. */
    fun decide(inbox: Inbox, currentFingerprint: String, memory: List<Entry>, dismissedSha: String?): Action {
        val pending = inbox.pending ?: return Action.NOTHING
        if (memory.any { it.sha == pending.sha && it.importedAt != null }) return Action.CONFIRM
        val base = inbox.baseFileSha
        if (base != null && memory.lastOrNull { it.sha == base }?.fingerprint == currentFingerprint) {
            return Action.APPLY_NOW
        }
        if (pending.sha == dismissedSha) return Action.NOTHING
        return Action.ASK
    }

    /** Keys of a backup that describe the phone or the moment, not the data. */
    private val DEVICE_ONLY = listOf("exportedAt", "appVersion", "device", "deviceName", "settings")

    /** The same for the same data whenever it's exported (unit-tested). */
    fun fingerprint(backupJson: String): String {
        val root = runCatching { JSONObject(backupJson) }.getOrNull() ?: return gitBlobSha(backupJson.toByteArray())
        DEVICE_ONLY.forEach { root.remove(it) }
        return gitBlobSha(canonical(root).toByteArray())
    }

    /** Keys sorted, so key order never changes the fingerprint. */
    private fun canonical(v: Any?): String = when (v) {
        is JSONObject -> v.keys().asSequence().sorted()
            .joinToString(",", "{", "}") { JSONObject.quote(it) + ":" + canonical(v.opt(it)) }
        is JSONArray -> (0 until v.length()).joinToString(",", "[", "]") { canonical(v.opt(it)) }
        is String -> JSONObject.quote(v)
        null, JSONObject.NULL -> "null"
        else -> v.toString()
    }

    /** git's blob sha of [bytes]: how CONECTR names a backup file (unit-tested). */
    fun gitBlobSha(bytes: ByteArray): String {
        val sha1 = java.security.MessageDigest.getInstance("SHA-1")
        sha1.update("blob ${bytes.size}\u0000".toByteArray(Charsets.UTF_8))
        sha1.update(bytes)
        return sha1.digest().joinToString("") { "%02x".format(it) }
    }

    // ── Memory: on this phone only, never in a backup ───────────────────────

    private const val PREFS = "conectr_inbox"
    private const val K_FILES = "files"
    private const val KEEP = 40

    fun memory(context: Context): List<Entry> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(K_FILES, null) ?: return emptyList()
        return runCatching {
            val a = JSONArray(raw)
            (0 until a.length()).map {
                val o = a.getJSONObject(it)
                Entry(o.getString("sha"), o.getString("fp"), if (o.has("at")) o.getLong("at") else null)
            }
        }.getOrDefault(emptyList())
    }

    private fun record(context: Context, entry: Entry) {
        val kept = (memory(context).filter { it.sha != entry.sha } + entry).takeLast(KEEP)
        val a = JSONArray()
        kept.forEach { e ->
            a.put(JSONObject().put("sha", e.sha).put("fp", e.fingerprint).apply { e.importedAt?.let { put("at", it) } })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString(K_FILES, a.toString()) }
    }

    /** PLANR wrote [json] as a backup file (the auto-backup CONECTR uploads). */
    fun recordWritten(context: Context, json: String) =
        record(context, Entry(gitBlobSha(json.toByteArray()), fingerprint(json), null))

    // ── Running it ──────────────────────────────────────────────────────────

    private val _asking = MutableStateFlow<Pending?>(null)

    /** A waiting backup the user has to answer for; null when there's none. */
    val asking: StateFlow<Pending?> = _asking

    private var dismissedSha: String? = null
    private val mutex = Mutex()

    /**
     * Looks at what CONECTR has waiting. Run when PLANR opens or comes back.
     * Returns the backup taken in by itself, if one was.
     */
    suspend fun check(context: Context): Pending? = mutex.withLock {
        if (Conectr.status(context) != Conectr.Status.OK) return@withLock null
        val inbox = Conectr.readInbox(context)?.let { parse(it) } ?: return@withLock null
        val pending = inbox.pending
        if (pending == null) {
            _asking.value = null
            return@withLock null
        }
        val app = PlanrApp.instance
        val memory = memory(context)
        when (decide(inbox, fingerprint(BackupManager.export(app)), memory, dismissedSha)) {
            Action.NOTHING -> null
            Action.CONFIRM -> {
                Conectr.confirmImport(context, pending.sha, memory.first { it.sha == pending.sha }.importedAt!!)
                null
            }
            Action.APPLY_NOW -> {
                apply(context, pending)
                pending
            }
            Action.ASK -> {
                _asking.value = pending
                null
            }
        }
    }

    /** The user chose to take [pending] in. Returns an error message, or null. */
    suspend fun takeIn(context: Context, pending: Pending): String? = mutex.withLock {
        _asking.value = null
        runCatching { apply(context, pending) }.exceptionOrNull()?.let { it.message ?: "Couldn't take it in" }
    }

    /** "Not now": not asked again for this backup until PLANR restarts. */
    fun notNow(pending: Pending) {
        dismissedSha = pending.sha
        _asking.value = null
    }

    /** Safety copy, restore, remember, tell CONECTR. */
    private suspend fun apply(context: Context, pending: Pending) {
        val app = PlanrApp.instance
        val bytes = Conectr.readPending(context) ?: error("The backup is no longer waiting.")
        // The exact file CONECTR described, or nothing changes.
        if (gitBlobSha(bytes) != pending.sha) error("The waiting backup changed. Try again.")
        safetyCopy(context, BackupManager.export(app))
        BackupManager.restore(app, String(bytes, Charsets.UTF_8))
        val at = System.currentTimeMillis()
        record(context, Entry(pending.sha, fingerprint(BackupManager.export(app)), at))
        Conectr.confirmImport(context, pending.sha, at)
    }

    /** This phone's data before it's replaced; the newest few kept, in PLANR's own storage. */
    private fun safetyCopy(context: Context, json: String) {
        val dir = File(context.filesDir, "before-conectr").apply { mkdirs() }
        File(dir, "planr-${System.currentTimeMillis()}.json").writeText(json)
        dir.listFiles()?.sortedByDescending { it.name }?.drop(3)?.forEach { it.delete() }
    }
}
