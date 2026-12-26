package com.exosynk.planr.ui

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.snapshots.Snapshot
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/**
 * Compose hears of a change through a message to the main thread. It sends one and no other until
 * that has come. Between two tests every message is thrown away, now and then one of these too, and
 * then Compose waits for it forever: no later test in the same process gets past a change that no
 * touch made. A phone throws no messages away. So here it is looked up whether one is really on its
 * way. `robolectric.properties` turns this on for every test.
 */
@Implements(className = "androidx.compose.ui.platform.GlobalSnapshotManager", isInAndroidSdk = false)
class PassedOn {
    private var started = false

    @Implementation fun ensureStarted() {
        if (started) return
        started = true
        val main = Handler.createAsync(Looper.getMainLooper())
        val passOn = Runnable { Snapshot.sendApplyNotifications() }
        Snapshot.registerGlobalWriteObserver { if (!main.hasCallbacks(passOn)) main.post(passOn) }
    }
}
