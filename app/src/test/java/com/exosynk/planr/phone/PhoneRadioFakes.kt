package com.exosynk.planr.phone

import android.Manifest
import android.app.Application
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSuggestion
import android.os.ParcelUuid
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.AudioDeviceInfoBuilder
import org.robolectric.shadows.ShadowBluetoothA2dp
import org.robolectric.shadows.ShadowBluetoothAdapter
import org.robolectric.shadows.ShadowWifiManager
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/** Bluetooth devices this phone knows. For a test with the shadows [FakeSound] and [FakeBluetooth]. */
class FakeDevices(private val app: Application) {

    private val adapter: BluetoothAdapter = app.getSystemService(BluetoothManager::class.java).adapter
    private val sound: BluetoothA2dp = Shadow.newInstanceOf(BluetoothA2dp::class.java)
    private val audio = app.getSystemService(AudioManager::class.java)

    var on: Boolean
        get() = adapter.isEnabled
        set(value) = shadowOf(adapter).setEnabled(value)

    init {
        shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        shadowOf(adapter).setProfileProxy(BluetoothProfile.A2DP, sound)
        FakeSound.near.clear()
        FakeSound.changed = ::plays
        on = true
    }

    fun allowed(yes: Boolean) = shadowOf(app).run { if (yes) grantPermissions(Manifest.permission.BLUETOOTH_CONNECT) else denyPermissions(Manifest.permission.BLUETOOTH_CONNECT) }

    /** [near]: switched on and in reach, so that it answers. [volume]: how loud it was left. */
    fun pair(
        address: String, name: String, type: Int = BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER,
        plays: Boolean = true, near: Boolean = true, volume: Int = 7,
    ): BluetoothDevice {
        val device = adapter.getRemoteDevice(address)
        with(shadowOf(device)) {
            setName(name)
            setAlias(name)
            setBluetoothClass(ReflectionHelpers.callConstructor(BluetoothClass::class.java, ClassParameter.from(Int::class.java, type)))
            setUuids(if (plays) arrayOf(ParcelUuid.fromString("0000110b-0000-1000-8000-00805f9b34fb")) else arrayOf(ParcelUuid.fromString("00001101-0000-1000-8000-00805f9b34fb")))
        }
        shadowOf(adapter).setBondedDevices(adapter.bondedDevices.orEmpty() + device)
        if (near) FakeSound.near += address
        volumes[address] = volume
        return device
    }

    fun connected(address: String): Boolean = Shadow.extract<FakeSound>(sound).isConnected(adapter.getRemoteDevice(address))

    /** The device connects or goes, on its own. */
    fun connect(address: String, yes: Boolean) = Shadow.extract<FakeSound>(sound).set(adapter.getRemoteDevice(address), yes)

    /** Android keeps a volume for the phone itself and for each device. */
    private val volumes = mutableMapOf<String, Int>()
    private var playing = PHONE

    fun volumeOf(address: String): Int? = if (address == playing) audio.getStreamVolume(AudioManager.STREAM_MUSIC) else volumes[address]

    fun volumeOfThePhone(): Int? = volumeOf(PHONE)

    /** Sound goes to a device as soon as it is connected. */
    private fun plays(device: BluetoothDevice, yes: Boolean) {
        shadowOf(device).setConnected(yes)
        val out = AudioDeviceInfoBuilder.newBuilder().setType(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP).build()
        shadowOf(audio).setOutputDevices(if (yes) listOf(out) else emptyList())
        volumes[playing] = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        playing = if (yes) device.address else PHONE
        volumes[playing]?.let { audio.setStreamVolume(AudioManager.STREAM_MUSIC, it, 0) }
    }

    private companion object {
        const val PHONE = "phone"
    }
}

/** Android connects a device that is [near] when asked, and one that isn't never. */
@Implements(BluetoothA2dp::class)
class FakeSound : ShadowBluetoothA2dp() {

    @Implementation fun connect(device: BluetoothDevice): Boolean = !isConnected(device).also { if (!it && device.address in near) set(device, true) }

    @Implementation fun disconnect(device: BluetoothDevice): Boolean = isConnected(device).also { if (it) set(device, false) }

    fun isConnected(device: BluetoothDevice) = getConnectionState(device) == BluetoothProfile.STATE_CONNECTED

    fun set(device: BluetoothDevice, yes: Boolean) {
        removeDevice(device)
        if (yes) addDevice(device, BluetoothProfile.STATE_CONNECTED)
        changed(device, yes)
    }

    companion object {
        val near = mutableSetOf<String>()
        var changed: (BluetoothDevice, Boolean) -> Unit = { _, _ -> }
    }
}

/** Bluetooth can be asked again and again, as on a phone. */
@Implements(BluetoothAdapter::class)
class FakeBluetooth : ShadowBluetoothAdapter() {
    @Implementation public override fun closeProfileProxy(profile: Int, proxy: BluetoothProfile?) = Unit
}

/** Networks PLANR suggested to Android. */
@Implements(WifiManager::class)
class FakeWifi : ShadowWifiManager() {

    @Implementation public override fun addNetworkSuggestions(suggestions: List<WifiNetworkSuggestion>): Int {
        if (suggestions.any { it in given }) return WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_ADD_DUPLICATE
        given += suggestions
        ever += suggestions.mapNotNull { it.ssid }
        return WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS
    }

    @Implementation fun removeNetworkSuggestions(suggestions: List<WifiNetworkSuggestion>): Int {
        if (suggestions.isEmpty()) given.clear() else given -= suggestions.toSet()
        return WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS
    }

    @Implementation public override fun getNetworkSuggestions(): List<WifiNetworkSuggestion> = given.toList()

    @Implementation fun isEnhancedOpenSupported(): Boolean = true

    companion object {
        val given = mutableListOf<WifiNetworkSuggestion>()

        /** The names of all it was ever told, also what was taken back. */
        val ever = mutableListOf<String>()
    }
}
