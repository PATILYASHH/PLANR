package com.exosynk.planr.ui

import android.graphics.Bitmap
import android.graphics.HardwareRenderer
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.hardware.HardwareBuffer
import android.media.ImageReader
import android.view.Gravity
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onRoot
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import com.exosynk.planr.ui.theme.LOOKS
import com.exosynk.planr.ui.theme.Look
import com.exosynk.planr.ui.theme.PlanrTheme
import org.robolectric.RuntimeEnvironment
import java.io.File

private val shots: String? = System.getenv("PLANR_SHOTS")

/** A phone high enough that nothing in a list is still out of sight, and so not made yet. */
const val ALL_OF_IT = 4000

private var shown: ActivityScenario<ComponentActivity>? = null

/** To another app and back, as a visit to the phone's settings is. */
fun ComposeTestRule.leaveAndReturn() {
    shown!!.moveToState(Lifecycle.State.CREATED)
    shown!!.moveToState(Lifecycle.State.RESUMED)
    waitForIdle()
}

/** Shows [content] in [look] on a phone [width] by [height] dp large with text [text] times as large, then runs [check]. */
fun ComposeTestRule.show(look: Look, text: Float = 1f, width: Int = 360, height: Int = 780, content: @Composable () -> Unit, check: () -> Unit) {
    // Pictures are drawn at the preview's size, to be put beside it, unless a test needs a higher phone.
    RuntimeEnvironment.setQualifiers(if (shots == null) "w${width}dp-h${height}dp-xhdpi" else "w390dp-h${maxOf(height, 844)}dp-xhdpi")
    RuntimeEnvironment.setFontScale(text)
    try {
        ActivityScenario.launch(ComponentActivity::class.java).use { phone ->
            shown = phone
            phone.onActivity {
                it.setContent { PlanrTheme(look) { Box(Modifier.fillMaxSize().background(look.bg)) { content() } } }
            }
            waitForIdle()
            try {
                check()
            } catch (e: Throwable) {
                throw AssertionError("${look.id}, text size $text: ${e.message}", e)
            }
        }
    } finally {
        shown = null
        RuntimeEnvironment.setFontScale(1f)
    }
}

/**
 * All five looks, on an ordinary phone and on one set up for someone who sees little: text at
 * double size and everything else enlarged too, which leaves a screen 320 dp wide.
 */
fun ComposeTestRule.forEachLook(content: @Composable () -> Unit, height: Int = 780, check: (Look) -> Unit) = LOOKS.forEach { look ->
    show(look, height = height, content = content) { check(look) }
    show(look, text = 2f, width = 320, height = height, content = content) { check(look) }
}

/** Waits for work outside the screen too, such as saving: [ComposeTestRule.waitUntil] alone lets none of it report back. */
fun ComposeTestRule.waitTill(done: () -> Boolean) = waitUntil(5_000) { waitForIdle(); done() }

/** Waits until [text] can be read somewhere, exactly like this. */
fun ComposeTestRule.waitTillShown(text: String) = waitTill { onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

/** How well [a] can be told from [b], as WCAG counts it: 1 for the same colour, 21 for black on white. */
fun contrast(a: Color, b: Color): Float {
    val (x, y) = a.luminance() to b.luminance()
    return (maxOf(x, y) + .05f) / (minOf(x, y) + .05f)
}

/** The phone gets buttons at the bottom, [high] dp high, and says so to PLANR. */
fun ComposeTestRule.withButtons(high: Int) {
    val view = (onRoot().fetchSemanticsNode().root as ViewRootForTest).view
    val insets = Insets.of(0, 0, 0, (high * view.resources.displayMetrics.density).toInt())
    ViewCompat.dispatchApplyWindowInsets(view, WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.navigationBars(), insets).build())
    waitForIdle()
}

/**
 * Draws the phone's screen into `<PLANR_SHOTS>/<name>.png` for a person to look at. Does nothing
 * unless that environment variable names a folder.
 */
fun shot(name: String) {
    val folder = File(shots ?: return).apply { mkdirs() }
    val scale = RuntimeEnvironment.getApplication().resources.configuration.fontScale
    File(folder, name + (if (scale > 1f) "-large" else "") + ".png").outputStream().use { picture().compress(Bitmap.CompressFormat.PNG, 100, it) }
}

/** What the phone's screen shows now. */
fun picture(): Bitmap {
    val m = RuntimeEnvironment.getApplication().resources.displayMetrics
    val screen = RenderNode("screen").apply { setPosition(0, 0, m.widthPixels, m.heightPixels) }
    val canvas = screen.beginRecording()
    WindowInspector.getGlobalWindowViews().forEach { v ->
        // The phone's window manager would put them in their places, but isn't here: a menu where it asks to be, a dialog in the middle.
        val window = v.layoutParams as? WindowManager.LayoutParams
        canvas.save()
        if (window != null && window.gravity and Gravity.TOP == Gravity.TOP) canvas.translate(window.x.toFloat(), window.y.toFloat())
        else canvas.translate((m.widthPixels - v.width) / 2f, (m.heightPixels - v.height) / 2f)
        v.draw(canvas)
        canvas.restore()
    }
    screen.endRecording()
    return ImageReader.newInstance(
        m.widthPixels, m.heightPixels, PixelFormat.RGBA_8888, 1, HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_CPU_READ_OFTEN,
    ).use { reader ->
        val renderer = HardwareRenderer().apply { setSurface(reader.surface); setContentRoot(screen) }
        renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
        val picture = reader.acquireNextImage().use { image ->
            val plane = image.planes[0]
            Bitmap.createBitmap(plane.rowStride / plane.pixelStride, m.heightPixels, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(plane.buffer) }
        }
        renderer.destroy()
        Bitmap.createBitmap(picture, 0, 0, m.widthPixels, m.heightPixels)
    }
}
