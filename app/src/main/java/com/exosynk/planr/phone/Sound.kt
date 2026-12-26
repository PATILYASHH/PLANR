package com.exosynk.planr.phone

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Where music plays and how loud. Android keeps a volume for the phone itself and for each speaker,
 * so whoever changes "the volume" has to know whose it is.
 */
@SuppressLint("InlinedApi")
object Sound {

    /** What music goes to now: the phone, a cable or a Bluetooth device. */
    fun output(c: Context): String {
        val to = playing(c)
        return when (to?.type) {
            in WIRELESS -> bluetooth(to?.address.orEmpty())
            in CABLES -> "cable"
            else -> "phone"
        }
    }

    /** Waits until music goes to the device with this [address]. A device connects a little before that. */
    suspend fun goesTo(c: Context, address: String): Boolean =
        withTimeoutOrNull(PairedDevices.patience) { while (output(c).let { it != bluetooth(address) && it != bluetooth("") }) delay(100); true } ?: false

    /** Waits a moment for music to go anywhere but [output]. */
    suspend fun leaves(c: Context, output: String) {
        withTimeoutOrNull(PairedDevices.patience / 4) { while (output(c) == output) delay(100) }
    }

    fun level(c: Context): Int = audio(c).getStreamVolume(AudioManager.STREAM_MUSIC)

    fun put(c: Context, level: Int) = audio(c).setStreamVolume(AudioManager.STREAM_MUSIC, level, 0)

    fun set(c: Context, percent: Int) = put(c, audio(c).getStreamMaxVolume(AudioManager.STREAM_MUSIC) * percent / 100)

    private fun playing(c: Context): AudioDeviceInfo? {
        val music = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
        val told = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) audio(c).getAudioDevicesForAttributes(music) else emptyList()
        // Older phones don't say, but they prefer a speaker over a cable, and a cable over themselves.
        return told.firstOrNull() ?: audio(c).getDevices(AudioManager.GET_DEVICES_OUTPUTS).maxByOrNull { if (it.type in WIRELESS) 2 else if (it.type in CABLES) 1 else 0 }
    }

    /** Android may hide all but the end of an address. */
    private fun bluetooth(address: String) = "bluetooth " + address.takeLast(5)

    private fun audio(c: Context): AudioManager = c.getSystemService(AudioManager::class.java)

    private val WIRELESS = setOf(
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER,
        AudioDeviceInfo.TYPE_BLE_BROADCAST, AudioDeviceInfo.TYPE_HEARING_AID,
    )

    private val CABLES = setOf(
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_ACCESSORY, AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_LINE_DIGITAL, AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_DOCK,
    )
}
