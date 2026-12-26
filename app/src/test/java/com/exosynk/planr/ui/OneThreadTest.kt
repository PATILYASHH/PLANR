package com.exosynk.planr.ui

import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.espresso.IdlingPolicies
import com.exosynk.planr.ui.theme.ClassicLight
import kotlinx.coroutines.channels.Channel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.util.ReflectionHelpers.getField
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.coroutines.ContinuationInterceptor

/** The tests' own part: see [OneThread] and [PassedOn]. */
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

    /** Between two tests the main thread's messages are thrown away, and one of Compose's may be among them. */
    @Test fun aLostMessageDoesNotStopTheScreensAfterIt() {
        val compose = AndroidUiDispatcher.Main[ContinuationInterceptor] as AndroidUiDispatcher
        val message = getField<Any>(compose, "dispatchCallback")
        compose.dispatch(compose) { }
        getField<Handler>(compose, "handler").removeCallbacks(message as Runnable)
        compose.choreographer.removeFrameCallback(message as Choreographer.FrameCallback)
        IdlingPolicies.setMasterPolicyTimeout(5, TimeUnit.SECONDS)
        try {
            phone.show(ClassicLight, content = {
                var pressed by remember { mutableStateOf(false) }
                Text(if (pressed) "Pressed" else "Press", Modifier.clickable { pressed = true })
            }) {
                // Not by touch: what takes in the touches would pass the change on.
                phone.onNodeWithText("Press").performSemanticsAction(SemanticsActions.OnClick)
                phone.waitForIdle()
                phone.onNodeWithText("Pressed").assertExists()
            }
        } finally {
            IdlingPolicies.setMasterPolicyTimeout(60, TimeUnit.SECONDS)
            message.run()
        }
    }
}
