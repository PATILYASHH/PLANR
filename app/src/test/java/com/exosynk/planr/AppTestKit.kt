package com.exosynk.planr

import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

private var latest: PlanrApp? = null

/**
 * Waits until PLANR has done what it does in the background when it starts (register alarms,
 * check routines, tidy up), so a test sees only what it does itself.
 */
fun PlanrApp.settle() = runBlocking {
    // The one of the test before is in the same process, and would back up into the folder of this test.
    latest?.takeIf { it !== this@settle }?.appScope?.cancel()
    latest = this@settle
    val work = appScope.coroutineContext[Job]!!
    var last = -1
    var steady = 0
    withTimeout(15_000) {
        while (steady < 10) {
            val running = work.children.filter { it.isActive }.toList()
            // On a busy computer the start takes long, and looks steady meanwhile.
            steady = if (running.none { it.isTheStart } && running.size == last) steady + 1 else 0
            last = running.size
            delay(20)
        }
    }
}

private val Job.isTheStart: Boolean get() = (this as? CoroutineScope)?.coroutineContext?.get(CoroutineName) == PlanrApp.STARTING
