package com.exosynk.planr.routine

import android.app.AlarmManager
import android.app.PendingIntent
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.AlarmScheduler
import com.exosynk.planr.connect.PlaceNews
import com.exosynk.planr.phone.PairedDevices
import kotlinx.coroutines.delay

/** What wakes PLANR for its routines beside the clock, and only as long as one of them asks for it. */
object Waking {

    /**
     * Android tells a closed app nothing about the charger, so PLANR looks now and then. That never
     * wakes the phone: plugging in lights the screen, and a look that is due by then happens at once.
     * More often than ten times an hour Android wouldn't let it.
     */
    private const val LOOK_EVERY = 7 * 60_000L

    fun sync(app: PlanrApp, routines: List<Routine>, now: PhoneNow) {
        val on = routines.filter { it.enabled }
        hearDevices(app, on.any { r -> r.parsedTrigger.conditions.any { it is Trigger.Bluetooth } })
        lookAtTheCharger(app, on.any { RoutineLogic.asksForTheCharger(it.parsedTrigger, now, Running(app).waiting(it.id)) })
        noticeSilence(app, on.any { r -> Running(app).isRunning(r.id) && r.parsedTrigger.conditions.any { it is Trigger.Place || it is Trigger.Wifi } })
    }

    private fun hearDevices(app: PlanrApp, wanted: Boolean) {
        val receiver = ComponentName(app, DeviceReceiver::class.java)
        val state = if (wanted) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        app.packageManager.run { if (getComponentEnabledSetting(receiver) != state) setComponentEnabledSetting(receiver, state, PackageManager.DONT_KILL_APP) }
    }

    private fun lookAtTheCharger(app: PlanrApp, wanted: Boolean) {
        val alarms = app.getSystemService(AlarmManager::class.java) ?: return
        val look = look(app, CHARGER)
        if (!wanted) return alarms.cancel(look)
        val at = SystemClock.elapsedRealtime() + LOOK_EVERY
        if (AlarmScheduler.canScheduleExact(app)) alarms.setExact(AlarmManager.ELAPSED_REALTIME, at, look) else alarms.set(AlarmManager.ELAPSED_REALTIME, at, look)
        hearTheCharger(app)
    }

    /**
     * CONECTR wakes PLANR when you arrive or leave. If ExoMaps is stopped nobody does, and a routine that
     * runs at a place must not run on for ever. So PLANR looks once more when the last word is too old.
     */
    private fun noticeSilence(app: PlanrApp, wanted: Boolean) {
        val alarms = app.getSystemService(AlarmManager::class.java) ?: return
        val look = look(app, SILENCE)
        val at = PlaceNews.goodUntil(app)
        if (wanted && at != null) alarms.set(AlarmManager.RTC, at + 1_000, look) else alarms.cancel(look)
    }

    private fun look(app: PlanrApp, why: Int) =
        PendingIntent.getBroadcast(app, why, Intent(app, RoutineReceiver::class.java).setAction(RoutineReceiver.ACTION_LOOK), PendingIntent.FLAG_IMMUTABLE)

    private const val CHARGER = 0
    private const val SILENCE = 1

    /** While PLANR is there anyway, it hears of the charger at once. */
    private fun hearTheCharger(app: PlanrApp) {
        if (hearing === app) return
        hearing = app
        val plugged = IntentFilter(Intent.ACTION_POWER_CONNECTED).apply { addAction(Intent.ACTION_POWER_DISCONNECTED) }
        ContextCompat.registerReceiver(app, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = stayAwake { RoutineEngine.handleNow(RoutineEvent.Evaluate) }
        }, plugged, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    private var hearing: PlanrApp? = null
}

/** A paired device connected or went. Android wakes a closed app for this. Only on while a routine asks, see [Waking]. */
class DeviceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val connected = when (intent.action) {
            BluetoothDevice.ACTION_ACL_CONNECTED -> true
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> false
            else -> return
        }
        val device = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)?.address ?: return
        PairedDevices.heard(context, device, connected)
        stayAwake {
            RoutineEngine.handleNow(RoutineEvent.Evaluate)
            // Some have two connections, and the other one may take a moment to follow.
            if (PairedDevices.isConnected(context, device) == !connected) {
                delay(2_000)
                RoutineEngine.handleNow(RoutineEvent.Evaluate)
            }
        }
    }
}
