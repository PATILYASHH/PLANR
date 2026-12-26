package com.exosynk.planr.phone

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

enum class Radio(val title: String) { WIFI("Wi-Fi"), BLUETOOTH("Bluetooth") }

/**
 * Wi-Fi and Bluetooth, on or off. Android keeps these switches away from apps: Wi-Fi since
 * Android 10, Bluetooth since Android 13. What PLANR can't switch, the person switches with one tap.
 */
object Radios {

    /** Null when the phone doesn't have it. */
    fun isOn(c: Context, r: Radio): Boolean? = runCatching {
        when (r) {
            Radio.WIFI -> c.getSystemService(WifiManager::class.java)?.isWifiEnabled
            Radio.BLUETOOTH -> c.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled
        }
    }.getOrNull()

    /** Whether PLANR can switch it without a tap. */
    fun canBySelf(c: Context, r: Radio): Boolean = r == Radio.BLUETOOTH && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && PairedDevices.allowed(c)

    /** Switches it without a tap and waits until it is so. False if that doesn't work. */
    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    suspend fun set(c: Context, r: Radio, on: Boolean): Boolean {
        if (!canBySelf(c, r)) return false
        val adapter = c.getSystemService(BluetoothManager::class.java)?.adapter ?: return false
        val done = runCatching { if (on) adapter.enable() else adapter.disable() }.getOrDefault(false)
        return done && becomes(c, r, on)
    }

    /** Waits until it is [on], or not. Switching takes a moment, and on a slow phone Bluetooth took longer than six seconds. */
    suspend fun becomes(c: Context, r: Radio, on: Boolean): Boolean =
        withTimeoutOrNull(20_000) { while (isOn(c, r) != on) delay(100); true } ?: false
}
