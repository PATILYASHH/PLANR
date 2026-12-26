package com.exosynk.planr.routine

import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.connect.PlaceNews
import com.exosynk.planr.phone.PairedDevices
import java.time.LocalDateTime

/** The phone as it is at one moment, as far as routines ask. Null is what PLANR doesn't know. */
data class PhoneNow(
    val time: LocalDateTime,
    val plugged: Boolean? = null,
    /** Whether the device with this address is connected. */
    val device: (String) -> Boolean? = { null },
    /** Whether you are at the place with this id. */
    val place: (Trigger.Place) -> Boolean? = { null },
    /** Whether the phone is on the network of this name. */
    val network: (String) -> Boolean? = { null },
) {
    companion object {
        fun read(app: PlanrApp): PhoneNow = PhoneNow(
            LocalDateTime.now(),
            // Android keeps the last word on the battery for whoever asks.
            plugged = app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1)?.takeIf { it >= 0 }?.let { it != 0 },
            device = { PairedDevices.isConnected(app, it) },
            place = { PlaceNews.isThere(app, it) },
            network = { PlaceNews.isOn(app, it) },
        )
    }
}

/** Something that happens and is over. */
sealed interface Moment {
    /** The time a routine asked to be woken [at], which may be a little ago. */
    data class Clock(val at: LocalDateTime) : Moment
    data class AlarmStopped(val alarmId: Long) : Moment
    /** ORBTR says the tag [uid] was tapped, and its own list agrees. */
    data class TagTapped(val uid: String) : Moment
}
