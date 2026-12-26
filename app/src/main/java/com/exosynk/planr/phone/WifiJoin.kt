package com.exosynk.planr.phone

import android.app.AppOpsManager
import android.content.Context
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSuggestion
import android.os.Process
import androidx.core.content.edit
import java.nio.charset.StandardCharsets

/**
 * Joining a Wi-Fi network: PLANR suggests it to Android, which joins when the network is near.
 * The first time Android asks the person whether PLANR may do that.
 *
 * Passwords stay here, on this phone: they are not part of a routine, so no backup and no AI app gets them.
 */
object WifiJoin {

    private const val PASSWORDS = "wifi_passwords"
    private const val QUESTION = "wifi_question"
    private const val ASKED = "asked"

    /** False when Android doesn't take the suggestion. */
    fun join(c: Context, name: String): Boolean = runCatching {
        val wifi = wifi(c) ?: return false
        val wanted = suggestions(wifi, name, password(c, name))
        val (there, old) = wifi.networkSuggestions.filter { it.ssid == name }.partition { s -> wanted.any { same(it, s) } }
        if (old.isNotEmpty()) wifi.removeNetworkSuggestions(old)
        val new = wanted.filter { w -> there.none { same(it, w) } }
        new.isEmpty() || wifi.addNetworkSuggestions(new) == WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS
    }.getOrDefault(false)

    /**
     * Lets Android's question come now, while the person has just typed [name], and not at the hour
     * when a routine wants to join it. The question stays, and its answer counts, although the
     * suggestion is taken back at once.
     */
    fun askAndroid(c: Context, name: String) {
        val question = c.getSharedPreferences(QUESTION, Context.MODE_PRIVATE)
        if (question.getBoolean(ASKED, false) || isSuggested(c, name) || !join(c, name)) return
        leave(c, name)
        question.edit { putBoolean(ASKED, true) }
    }

    /** Whether PLANR told Android to join it. */
    fun isSuggested(c: Context, name: String): Boolean = runCatching { wifi(c)?.networkSuggestions.orEmpty().any { it.ssid == name } }.getOrDefault(false)

    /** The phone leaves the network, and doesn't join it again by itself. */
    fun leave(c: Context, name: String) = forget(c) { it == name }

    /** Forgets every network that no routine joins any more, with its password. */
    fun tidy(c: Context, wanted: Set<String>) {
        forget(c) { it !in wanted }
        passwords(c).run { all.keys - wanted }.takeIf { it.isNotEmpty() }?.let { gone -> passwords(c).edit { gone.forEach(::remove) } }
    }

    private fun forget(c: Context, which: (String) -> Boolean) {
        runCatching {
            val wifi = wifi(c) ?: return
            // Removing an empty list would remove everything.
            wifi.networkSuggestions.filter { s -> s.ssid?.let(which) == true }.takeIf { it.isNotEmpty() }?.let(wifi::removeNetworkSuggestions)
        }
    }

    /** Whether the person said "No thanks" to Android's question. Android then takes the right to change Wi-Fi away. */
    fun refused(c: Context): Boolean =
        c.getSystemService(AppOpsManager::class.java)?.checkOpNoThrow("android:change_wifi_state", Process.myUid(), c.packageName) in
            setOf(AppOpsManager.MODE_IGNORED, AppOpsManager.MODE_ERRORED)

    /** Whether its password was typed on this phone, or that it has none. */
    fun knows(c: Context, name: String): Boolean = passwords(c).contains(name)

    /** False for a network that has none. */
    fun hasPassword(c: Context, name: String): Boolean = password(c, name) != null

    /** Nothing: the network has none. */
    fun setPassword(c: Context, name: String, password: String) = passwords(c).edit { putString(name, password) }

    /** What is wrong with what was typed, in words. Null when it can be a network. */
    fun wrong(name: String, password: String): String? = when {
        name.isBlank() -> "Type the network's name."
        name.toByteArray(StandardCharsets.UTF_8).size > 32 -> "This name is too long for a Wi-Fi network."
        password.isEmpty() -> null
        password.any { it !in ' '..'~' } -> "A Wi-Fi password has only plain letters, digits and signs."
        password.length < 8 -> "The password needs at least 8 characters."
        password.length > 63 -> "The password can have 63 characters at most."
        else -> null
    }

    /** One for each protection the network may have. PLANR can't see which one it is. */
    private fun suggestions(wifi: WifiManager, name: String, password: String?): List<WifiNetworkSuggestion> {
        fun one(how: WifiNetworkSuggestion.Builder.() -> Unit) = WifiNetworkSuggestion.Builder().setSsid(name).apply(how).build()
        return if (password == null) {
            listOfNotNull(one { }, if (wifi.isEnhancedOpenSupported) one { setIsEnhancedOpen(true) } else null)
        } else {
            listOfNotNull(one { setWpa2Passphrase(password) }, if (wifi.isWpa3SaeSupported) one { setWpa3Passphrase(password) } else null)
        }
    }

    /** For Android two with different passwords are equal. */
    private fun same(a: WifiNetworkSuggestion, b: WifiNetworkSuggestion) = a == b && a.passphrase == b.passphrase

    private fun password(c: Context, name: String): String? = passwords(c).getString(name, null)?.ifEmpty { null }

    private fun passwords(c: Context) = c.getSharedPreferences(PASSWORDS, Context.MODE_PRIVATE)

    private fun wifi(c: Context): WifiManager? = c.getSystemService(WifiManager::class.java)
}
