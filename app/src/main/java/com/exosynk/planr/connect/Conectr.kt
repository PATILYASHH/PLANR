package com.exosynk.planr.connect

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri

/**
 * CONECTR is ExoSynk Labs' online companion app. PLANR and XPENC stay offline;
 * CONECTR sits between them on the phone and passes along what they share.
 *
 * PLANR only ever talks to CONECTR's `PlanrProvider`, app to app on this phone.
 * PLANR still has no INTERNET permission. The provider answers PLANR alone
 * (checked by package name and signing certificate on CONECTR's side), and
 * PLANR only asks it if it really is CONECTR's.
 */
object Conectr {

    const val PACKAGE = "com.yash.xpenc.conectr"

    /** CONECTR's provider for PLANR. Keep in step with CONECTR's AndroidManifest.xml. */
    const val AUTHORITY = "com.yash.xpenc.conectr.planr"
    val URI: Uri = Uri.parse("content://$AUTHORITY")

    const val RELEASES = "https://github.com/PATILYASHH/CONECTR/releases/latest"

    enum class Status {
        /** CONECTR isn't on this phone. */
        NOT_INSTALLED,

        /** Installed, but a version from before it shared with PLANR. */
        OUTDATED,

        /** CONECTR refused: it didn't recognise this PLANR build's signature. */
        REFUSED,
        OK,
    }

    /**
     * What CONECTR answered. [json] is null when XPENC isn't sharing its dues, or ExoMaps its places (yet).
     * [watch]: the last list of [watch] that CONECTR has.
     */
    data class Reply(val status: Status, val json: String? = null, val watch: String? = null)

    fun installed(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(PACKAGE, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    /** The provider, when it's CONECTR's: never ask an impostor. */
    private fun providerIsConectr(context: Context): Boolean {
        @Suppress("DEPRECATION")
        val provider = context.packageManager.resolveContentProvider(AUTHORITY, 0)
        return provider != null && provider.packageName == PACKAGE
    }

    fun status(context: Context): Status = when {
        !installed(context) -> Status.NOT_INSTALLED
        !providerIsConectr(context) -> Status.OUTDATED
        else -> Status.OK
    }

    /** SHA-256 of the certificate ExoSynk Labs signs CONECTR with, read off its releases on GitHub. */
    private const val CERTIFICATE = "c2388a9eb1bde3ed6932cabb8f781d4c7c1b33048b58037a20724934bba859da"

    /**
     * Whether it is the CONECTR that ExoSynk Labs made. Anyone may build their own, and it shows them what
     * AI apps suggest; only this one gets something done without asking.
     */
    @OptIn(ExperimentalStdlibApi::class)
    fun isGenuine(context: Context): Boolean =
        // A PLANR made for trying things out meets a CONECTR made for the same.
        context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 ||
            (installed(context) && context.packageManager.hasSigningCertificate(PACKAGE, CERTIFICATE.hexToByteArray(), PackageManager.CERT_INPUT_SHA256))

    /** XPENC's dues, as CONECTR last received them. Blocking IPC: call off the main thread. */
    fun readDues(context: Context): Reply = read(context, "dues")

    /** The places in ExoMaps, and whether you're there: see [PlaceNews]. Blocking IPC. */
    fun readPlaces(context: Context): Reply = read(context, "places")

    /** Which places and networks routines ask for ([PlaceNews.watch]). False when CONECTR didn't take it. Blocking IPC. */
    fun watch(context: Context, json: String): Boolean = callOk(context, "watch", json)

    private fun read(context: Context, method: String): Reply {
        val s = status(context)
        if (s != Status.OK) return Reply(s)
        val bundle = try {
            context.contentResolver.call(URI, method, null, null)
        } catch (e: SecurityException) {
            return Reply(Status.REFUSED)
        } catch (e: RuntimeException) {
            return Reply(Status.OUTDATED)
        } ?: return Reply(Status.OUTDATED)
        return Reply(Status.OK, bundle.getString("json"), bundle.getString("watch"))
    }

    /**
     * Tells CONECTR PLANR took in the backup it pulled ([sha]: that file's git
     * blob sha), so its uploads from this phone can go on. Blocking IPC; quiet
     * when CONECTR isn't there or is too old to know it.
     */
    fun confirmImport(context: Context, sha: String, at: Long): Boolean {
        if (status(context) != Status.OK) return false
        return try {
            context.contentResolver.call(
                URI, "confirmImport", sha, android.os.Bundle().apply { putLong("at", at) },
            )?.getBoolean("ok") ?: false
        } catch (e: RuntimeException) {
            false
        }
    }

    /**
     * CONECTR's inbox for PLANR (`planr/inbox.json`): which pulled backup is
     * waiting and which file this phone's data is built on. Null when there's
     * nothing to read. Blocking IPC: call off the main thread.
     */
    fun readInbox(context: Context): String? = try {
        context.contentResolver.call(URI, "pendingBackup", null, null)?.getString("json")
    } catch (e: RuntimeException) {
        null
    }

    /** The waiting backup's bytes, or null. Blocking IPC. */
    fun readPending(context: Context): ByteArray? = try {
        context.contentResolver.openInputStream(Uri.parse("content://$AUTHORITY/pending-backup"))
            ?.use { it.readBytes() }
    } catch (e: Exception) {
        null
    }

    // ── Share with AI (PlanrAi.kt) ───────────────────────────────────────────

    /**
     * Hands CONECTR the `planr-ai` snapshot; null means PLANR stopped sharing,
     * so CONECTR deletes its copy. False when CONECTR isn't there or is too
     * old to know it. Blocking IPC.
     */
    fun sendAiSnapshot(context: Context, json: String?): Boolean = callOk(context, "aiSnapshot", json)

    /** The AI apps' suggestions CONECTR holds for PLANR (`requests.json`), or null. Blocking IPC. */
    fun aiRequests(context: Context): String? {
        if (status(context) != Status.OK) return null
        return try {
            context.contentResolver.call(URI, "aiRequests", null, null)?.getString("json")
        } catch (e: RuntimeException) {
            null
        }
    }

    /** What the user did with suggestion [id]: applied, rejected or failed. Blocking IPC. */
    fun aiAnswer(context: Context, id: String, status: String, result: String?): Boolean {
        if (status(context) != Status.OK) return false
        return try {
            val extras = android.os.Bundle().apply {
                putString("status", status)
                if (result != null) putString("result", result)
            }
            context.contentResolver.call(URI, "aiAnswer", id, extras)?.getBoolean("ok") ?: false
        } catch (e: RuntimeException) {
            false
        }
    }

    /**
     * True when CONECTR issued [token] for accepting suggestion [id] (once, for
     * a few minutes): the user really tapped Accept on its notification. Blocking IPC.
     */
    fun aiConfirmAccept(context: Context, id: String, token: String): Boolean {
        if (status(context) != Status.OK) return false
        return try {
            context.contentResolver.call(
                URI, "aiConfirmAccept", id, android.os.Bundle().apply { putString("token", token) },
            )?.getBoolean("ok") ?: false
        } catch (e: RuntimeException) {
            false
        }
    }

    /** Asks CONECTR for a fresh round with the server. Blocking IPC. */
    fun aiSync(context: Context): Boolean = callOk(context, "aiSync", null)

    private fun callOk(context: Context, method: String, arg: String?): Boolean {
        if (status(context) != Status.OK) return false
        return try {
            context.contentResolver.call(URI, method, arg, null)?.getBoolean("ok") ?: false
        } catch (e: RuntimeException) {
            false
        }
    }

    /** Opens CONECTR, or its download page when it isn't installed. */
    fun open(context: Context) {
        val launch = context.packageManager.getLaunchIntentForPackage(PACKAGE) ?: return download(context)
        runCatching { context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** Its download page, for whoever has none or an old one. */
    fun download(context: Context) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
