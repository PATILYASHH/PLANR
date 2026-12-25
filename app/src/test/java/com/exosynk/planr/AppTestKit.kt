package com.exosynk.planr

import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/**
 * Waits until PLANR has done what it does in the background when it starts (register alarms,
 * check routines, tidy up), so a test sees only what it does itself.
 */
fun PlanrApp.settle() = runBlocking {
    val work = appScope.coroutineContext[Job]!!
    var last = -1
    var steady = 0
    withTimeout(15_000) {
        while (steady < 10) {
            val running = work.children.count { it.isActive }
            steady = if (running == last) steady + 1 else 0
            last = running
            delay(20)
        }
    }
}
