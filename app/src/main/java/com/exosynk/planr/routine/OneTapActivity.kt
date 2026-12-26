package com.exosynk.planr.routine

import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.exosynk.planr.phone.Radio
import com.exosynk.planr.phone.Radios

/**
 * Behind "Tap to turn Wi-Fi on": nothing of its own to see. It opens Android's switch and lets the
 * routine go on when that is closed, so that a speaker connects after Bluetooth is on.
 */
class OneTapActivity : ComponentActivity() {

    private val radio get() = Radio.entries.getOrNull(intent.getIntExtra(RADIO, -1))
    private val on get() = intent.getBooleanExtra(ON, true)

    private val closed = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { goOn() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Created again, for example because the phone was turned: the switch is still open.
        if (savedInstanceState != null) return
        val radio = radio
        if (radio == null || Radios.isOn(this, radio) == on || switches(radio, on).none { runCatching { closed.launch(it) }.isSuccess }) goOn()
    }

    private fun goOn() {
        val routine = intent.getLongExtra(RoutineReceiver.EXTRA_ID, 0)
        if (radio == Radio.BLUETOOTH && on) {
            sendBroadcast(Intent(this, RoutineReceiver::class.java).setAction(RoutineReceiver.ACTION_TAPPED).putExtra(RoutineReceiver.EXTRA_ID, routine))
        }
        finish()
    }

    companion object {
        private const val RADIO = "radio"
        private const val ON = "on"

        fun intent(c: Context, routineId: Long, radio: Radio, on: Boolean): Intent =
            Intent(c, OneTapActivity::class.java)
                .setData(Uri.parse("planr://tap/$routineId/${radio.name}"))
                .putExtra(RoutineReceiver.EXTRA_ID, routineId)
                .putExtra(RADIO, radio.ordinal)
                .putExtra(ON, on)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        /** Android's own switches, the smallest first. Not every phone has all of them. */
        internal fun switches(radio: Radio, on: Boolean): List<Intent> = when {
            radio == Radio.WIFI -> listOf(Settings.Panel.ACTION_WIFI, Settings.ACTION_WIFI_SETTINGS)
            on -> listOf(BluetoothAdapter.ACTION_REQUEST_ENABLE, Settings.ACTION_BLUETOOTH_SETTINGS)
            // Android has this question too, only not in its documentation.
            else -> listOf("android.bluetooth.adapter.action.REQUEST_DISABLE", Settings.ACTION_BLUETOOTH_SETTINGS)
        }.map(::Intent)
    }
}
