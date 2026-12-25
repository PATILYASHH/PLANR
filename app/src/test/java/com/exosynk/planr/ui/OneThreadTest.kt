package com.exosynk.planr.ui

import android.os.Looper
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import com.exosynk.planr.ui.theme.ClassicLight
import kotlinx.coroutines.channels.Channel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.concurrent.thread

/** The tests' own part: see [OneThread]. */
@RunWith(RobolectricTestRunner::class)
class OneThreadTest {
    @get:Rule val phone = createEmptyComposeRule()

    @Test fun whatAnotherThreadBringsIsTakenInByTheMainThread() {
        val news = Channel<Unit>(1)
        var takenInBy: Thread? = null
        phone.show(ClassicLight, content = { LaunchedEffect(Unit) { news.receive(); takenInBy = Thread.currentThread() } }) {
            thread { news.trySend(Unit) }.join()
            phone.waitTill { takenInBy != null }
            assertEquals(Looper.getMainLooper().thread, takenInBy)
        }
    }
}
