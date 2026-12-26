package com.exosynk.planr.routine

import com.exosynk.planr.PlanrApp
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
        fun read(app: PlanrApp): PhoneNow = PhoneNow(LocalDateTime.now())
    }
}

/** Something that happens and is over. */
sealed interface Moment {
    /** The time a routine asked to be woken [at], which may be a little ago. */
    data class Clock(val at: LocalDateTime) : Moment
    data class AlarmStopped(val alarmId: Long) : Moment
}
