package com.exosynk.planr.ui

import android.os.Handler
import android.os.Looper
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadow.api.Shadow
import org.robolectric.util.ReflectionHelpers.ClassParameter

/**
 * Compose's own test setup lets a coroutine of the screen go on in whatever thread woke it, such
 * as the one that has just read the database. That thread then draws the screen while the main
 * thread may be drawing it too, and now and then a test fails somewhere inside Compose. On a
 * phone all of it goes on in the main thread, and so it does here. `robolectric.properties`
 * turns this on for every test.
 */
@Implements(className = "androidx.compose.ui.test.FrameDeferringContinuationInterceptor\$FrameDeferredContinuation", isInAndroidSdk = false)
class OneThread {
    @RealObject private lateinit var waiting: Any

    @Implementation fun resumeWith(result: Any?) {
        val main = Looper.getMainLooper()
        if (main.isCurrentThread) goOn(result) else Handler(main).post { goOn(result) }
    }

    private fun goOn(result: Any?) {
        Shadow.directlyOn<Any?>(waiting, waiting.javaClass.name, "resumeWith", ClassParameter.from(Any::class.java, result))
    }
}
