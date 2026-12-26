package com.exosynk.planr.phone

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass.Device
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import android.provider.Settings
import androidx.core.content.edit
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * The Bluetooth devices paired with this phone. Android has no official way for an app to connect
 * one; this asks the part of Android that does it, which answers apps with "Nearby devices" today.
 */
@SuppressLint("MissingPermission")
object PairedDevices {

    enum class Kind { CAR, HEADPHONES, SPEAKER, WATCH, OTHER }

    /** [plays]: music can go there. Only those can be connected by a routine. */
    data class Paired(val address: String, val name: String, val kind: Kind, val connected: Boolean, val plays: Boolean)

    /** How long a device may take to answer, in milliseconds. */
    internal var patience = 8_000L

    /** Whether PLANR may see the paired devices ("Nearby devices"). Up to Android 11 every app may. */
    fun allowed(c: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || c.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    /** What is connected first, then by name. Nothing while Bluetooth is off. */
    fun all(c: Context): List<Paired> = if (!allowed(c)) emptyList() else runCatching {
        adapter(c)?.bondedDevices.orEmpty().map { d ->
            Paired(d.address, nameOf(d), kindOf(d.bluetoothClass?.deviceClass, d.bluetoothClass?.majorDeviceClass), isConnected(c, d.address) == true, plays(d))
        }.sortedWith(compareBy({ !it.connected }, { it.name.lowercase() }))
    }.getOrDefault(emptyList())

    /** Null when PLANR can't know. */
    fun isConnected(c: Context, address: String): Boolean? {
        val adapter = adapter(c) ?: return null
        if (!allowed(c)) return null
        if (!adapter.isEnabled) return false
        return runCatching { BluetoothDevice::class.java.getMethod("isConnected").invoke(adapter.getRemoteDevice(address)) as Boolean }
            .getOrElse { heardOf(c, address) }
    }

    /** Remembers that the phone said a device connected or went. */
    fun heard(c: Context, address: String, connected: Boolean) = heard(c).run {
        val restarted = getInt(BOOT, -1) != boots(c)
        edit { if (restarted) clear().putInt(BOOT, boots(c)); putBoolean(address, connected) }
    }

    /** What was heard last. After a restart of the phone it says nothing any more. */
    internal fun heardOf(c: Context, address: String): Boolean? =
        heard(c).takeIf { it.contains(address) && it.getInt(BOOT, -1) == boots(c) }?.getBoolean(address, false)

    /** Connects a device that plays, and waits for it. False when it doesn't answer, because it is off or away. */
    suspend fun connect(c: Context, address: String): Boolean = withSound(c, address) { sound, device ->
        // Right after Bluetooth was switched on it may still say no.
        repeat(3) { attempt ->
            if (sound.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED) return@withSound true
            if (ask(sound, "connect", device)) return@withSound until { sound.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED }
            if (attempt < 2) delay(patience / 8)
        }
        false
    }

    suspend fun disconnect(c: Context, address: String): Boolean = withSound(c, address) { sound, device ->
        ask(sound, "disconnect", device) && until { sound.getConnectionState(device) == BluetoothProfile.STATE_DISCONNECTED }
    }

    private fun ask(sound: BluetoothProfile, what: String, device: BluetoothDevice): Boolean =
        runCatching { sound.javaClass.getMethod(what, BluetoothDevice::class.java).invoke(sound, device) as Boolean }.getOrDefault(false)

    private suspend fun until(so: () -> Boolean): Boolean = withTimeoutOrNull(patience) { while (!so()) delay(100); true } ?: false

    /** The part of Android that sends music to devices. */
    private suspend fun withSound(c: Context, address: String, then: suspend (BluetoothProfile, BluetoothDevice) -> Boolean): Boolean {
        val adapter = adapter(c)?.takeIf { it.isEnabled && allowed(c) } ?: return false
        val sound = withTimeoutOrNull(patience) {
            suspendCancellableCoroutine<BluetoothProfile?> { waiting ->
                val listener = object : BluetoothProfile.ServiceListener {
                    override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                        if (waiting.isActive) waiting.resume(proxy) else adapter.closeProfileProxy(profile, proxy)
                    }
                    override fun onServiceDisconnected(profile: Int) = Unit
                }
                if (!adapter.getProfileProxy(c.applicationContext, listener, BluetoothProfile.A2DP) && waiting.isActive) waiting.resume(null)
            }
        } ?: return false
        return try {
            runCatching { then(sound, adapter.getRemoteDevice(address)) }.getOrDefault(false)
        } finally {
            adapter.closeProfileProxy(BluetoothProfile.A2DP, sound)
        }
    }

    private fun nameOf(d: BluetoothDevice): String = (d.alias ?: d.name).orEmpty().ifBlank { d.address }

    private fun plays(d: BluetoothDevice): Boolean = d.uuids.orEmpty().any { it == SOUND }

    private fun kindOf(device: Int?, major: Int?): Kind = when {
        device == Device.AUDIO_VIDEO_CAR_AUDIO || device == Device.AUDIO_VIDEO_HANDSFREE -> Kind.CAR
        device == Device.AUDIO_VIDEO_HEADPHONES || device == Device.AUDIO_VIDEO_WEARABLE_HEADSET -> Kind.HEADPHONES
        major == Device.Major.AUDIO_VIDEO -> Kind.SPEAKER
        major == Device.Major.WEARABLE -> Kind.WATCH
        else -> Kind.OTHER
    }

    private fun adapter(c: Context): BluetoothAdapter? = c.getSystemService(BluetoothManager::class.java)?.adapter

    private fun heard(c: Context) = c.getSharedPreferences("devices_heard", Context.MODE_PRIVATE)

    private fun boots(c: Context): Int = Settings.Global.getInt(c.contentResolver, Settings.Global.BOOT_COUNT, 0)

    private const val BOOT = "boot"

    /** "Audio Sink": where music can go. */
    private val SOUND = ParcelUuid.fromString("0000110b-0000-1000-8000-00805f9b34fb")
}
