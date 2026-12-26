package com.exosynk.planr.today

import android.Manifest
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.ui.components.Snack
import com.exosynk.planr.ui.components.rememberPermission

/** Whether Today shows what is in the phone's calendar. Android has to allow that first. */
class CalendarSwitch(val on: Boolean, val turn: (Boolean) -> Unit)

/** @param refused what to say when Android's question is answered with no. */
@Composable
fun rememberCalendarSwitch(refused: String? = null): CalendarSwitch {
    val store = PlanrApp.instance.settings
    val settings by store.state.collectAsState()
    // Today offers it until there is an answer.
    fun answer(show: Boolean) = store.edit { it.copy(deviceCalendar = show, calendarAsked = true) }
    val calendar = rememberPermission(
        Manifest.permission.READ_CALENDAR, "Choose Permissions, then Calendar",
        onNo = { answer(false); if (refused != null) Snack.show(refused) },
        onYes = { answer(true) },
    )
    return CalendarSwitch(settings.deviceCalendar && calendar.allowed) { show -> if (show && !calendar.allowed) calendar.ask() else answer(show) }
}
