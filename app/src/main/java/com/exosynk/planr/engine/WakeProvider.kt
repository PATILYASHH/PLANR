package com.exosynk.planr.engine

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import com.exosynk.planr.connect.AiReceiver
import com.exosynk.planr.connect.Conectr
import com.exosynk.planr.routine.RoutineReceiver

/**
 * CONECTR's knock: "there is news". Nothing comes in through this door. PLANR wakes up and reads the news
 * from CONECTR itself, so another app that got here would learn nothing and change nothing.
 */
class WakeProvider : ContentProvider() {

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val c = context ?: return null
        if (method != "wake" || runCatching { callingPackage }.getOrNull() != Conectr.PACKAGE) return null
        // A receiver keeps PLANR awake until it's done, and CONECTR doesn't have to wait.
        when (arg) {
            "places" -> c.sendBroadcast(Intent(c, RoutineReceiver::class.java).setAction(RoutineReceiver.ACTION_NEWS))
            "ai" -> c.sendBroadcast(Intent(c, AiReceiver::class.java))
        }
        return Bundle().apply { putBoolean("ok", true) }
    }

    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?) = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?) = 0
}
