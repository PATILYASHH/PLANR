package com.exosynk.planr.connect

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.exosynk.planr.routine.stayAwake

/** CONECTR brought new suggestions. What may happen without asking happens now, while PLANR stays closed. */
class AiReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = context.applicationContext.let { stayAwake { PlanrAi.takeIn(it) } }
}
