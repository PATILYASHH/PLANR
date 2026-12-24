package com.exosynk.planr.engine

/**
 * One usage event, reduced to what the foreground-time maths needs. Keeping it
 * free of Android types lets [ForegroundTime] run in plain JVM unit tests.
 */
data class UsageEvent(
    val type: Type,
    val timeStamp: Long,
    val packageName: String? = null,
    val className: String? = null,
) {
    enum class Type {
        RESUMED, PAUSED, STOPPED,
        SCREEN_ON, SCREEN_OFF, KEYGUARD_SHOWN, KEYGUARD_HIDDEN,
        SHUTDOWN, STARTUP,
    }
}

/**
 * Turns a stream of usage events into foreground time per package.
 *
 * Raw RESUMED/PAUSED pairs are not enough on real phones: the system sometimes
 * drops a PAUSED (often for Settings, whose panels and dialogs are separate
 * activities), and apps with several activities interleave their events. A
 * session that never sees its PAUSED then runs on until the end of the day, which
 * is how Settings could show hours of screen time. So a session also ends when:
 *  - the screen turns off, the lock screen shows, or the phone shuts down;
 *  - another app comes to the front (one app is in front at a time; in split
 *    screen this undercounts the other half a little rather than overcounting).
 * An app counts as open while any of its activities is resumed, so moving between
 * its own screens neither double counts nor loses time.
 */
object ForegroundTime {

    fun totals(events: Iterable<UsageEvent>, start: Long, end: Long): Map<String, Long> {
        val totals = HashMap<String, Long>()
        val openSince = LinkedHashMap<String, Long>() // package -> in front since
        val resumed = HashMap<String, MutableSet<String>>() // package -> resumed activities
        // True until the first app or screen event: only then can a lone PAUSED mean
        // "this app was already in front when the range began".
        var carryOver = true

        fun add(pkg: String, ms: Long) {
            if (ms > 0) totals[pkg] = (totals[pkg] ?: 0L) + ms
        }

        fun close(pkg: String, at: Long) {
            val since = openSince.remove(pkg) ?: return
            resumed.remove(pkg)
            add(pkg, minOf(at, end) - since)
        }

        fun closeAll(at: Long) {
            openSince.keys.toList().forEach { close(it, at) }
            resumed.clear()
        }

        for (e in events) {
            when (e.type) {
                UsageEvent.Type.RESUMED -> {
                    val pkg = e.packageName ?: continue
                    carryOver = false
                    // Another app in front ends any session whose PAUSED went missing.
                    openSince.keys.filter { it != pkg }.forEach { close(it, e.timeStamp) }
                    resumed.getOrPut(pkg) { HashSet() } += e.className.orEmpty()
                    if (pkg !in openSince) openSince[pkg] = e.timeStamp
                }
                UsageEvent.Type.PAUSED, UsageEvent.Type.STOPPED -> {
                    val pkg = e.packageName ?: continue
                    val activities = resumed[pkg]
                    if (activities == null) {
                        if (carryOver && e.type == UsageEvent.Type.PAUSED) {
                            add(pkg, e.timeStamp - start)
                            carryOver = false
                        }
                        continue
                    }
                    activities -= e.className.orEmpty()
                    if (activities.isEmpty()) close(pkg, e.timeStamp)
                }
                UsageEvent.Type.SCREEN_OFF,
                UsageEvent.Type.KEYGUARD_SHOWN,
                UsageEvent.Type.SHUTDOWN -> {
                    carryOver = false
                    closeAll(e.timeStamp)
                }
                UsageEvent.Type.STARTUP -> {
                    // Sessions open before a reboot with no shutdown event can't be
                    // trusted: the phone was off for an unknown time. Drop them.
                    carryOver = false
                    openSince.clear()
                    resumed.clear()
                }
                UsageEvent.Type.SCREEN_ON,
                UsageEvent.Type.KEYGUARD_HIDDEN -> carryOver = false
            }
        }
        // Apps still in front at the end of the range
        closeAll(end)
        return totals
    }
}
