package com.exosynk.planr.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.Hue
import com.exosynk.planr.ui.theme.PlanrTheme
import com.exosynk.planr.ui.theme.moves
import com.exosynk.planr.ui.theme.tint
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * What swiping a row does.
 *
 * @param leaves whether the row is gone after it. One that stays, like a repeating reminder, comes back right away.
 */
class Swipe(val icon: Glyph, val hue: Hue, val leaves: Boolean = true, val onSwiped: () -> Unit)

/**
 * A row that can be swiped [on], the way reading goes, or [back]. Both have to be in the row's menu
 * too, for whoever doesn't swipe.
 */
@Composable
fun SwipeRow(on: Swipe, back: Swipe, content: @Composable () -> Unit) {
    val look = PlanrTheme.look
    val scope = rememberCoroutineScope()
    val feel = LocalHapticFeedback.current
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val both by rememberUpdatedState(on to back)
    // How far the row is moved, the way reading goes.
    val way = remember { Animatable(0f) }
    var width by remember { mutableIntStateOf(0) }
    var far by remember { mutableStateOf(false) }
    var gone by remember { mutableStateOf(false) }
    val dp = LocalDensity.current.density

    val drag = rememberDraggableState { by ->
        scope.launch { way.snapTo(way.value + by) }
        val isFar = abs(way.value + by) > width * .4f
        if (isFar && !far) feel.performHapticFeedback(HapticFeedbackType.LongPress)
        far = isFar
    }
    Box(
        Modifier.onSizeChanged { width = it.width }.draggable(
            drag, Orientation.Horizontal, enabled = !gone, reverseDirection = !ltr,
            onDragStopped = { speed ->
                val at = way.value
                val flung = abs(at) > 48 * dp && abs(speed) > 600 * dp && speed * at > 0
                val meant = abs(at) > width * .4f || flung
                val what = if (at > 0) both.first else both.second
                far = false
                if (meant && what.leaves) {
                    gone = true
                    way.animateTo(if (at > 0) width.toFloat() else -width.toFloat(), tween(160), speed)
                    what.onSwiped()
                    // If it is still there after a while, it didn't leave after all.
                    delay(1_500)
                    gone = false
                } else if (meant) {
                    what.onSwiped()
                }
                way.animateTo(0f, look.moves())
            },
        ),
    ) {
        if (way.value != 0f) {
            val what = if (way.value > 0) on else back
            val tint = look.tint(what.hue)
            Box(
                Modifier.matchParentSize().drawWithContent {
                    // Only where the row was: cards on Glass can be seen through.
                    val open = way.value
                    val fromLeft = (open > 0) == ltr
                    val wide = abs(open).coerceAtMost(size.width)
                    clipRect(left = if (fromLeft) 0f else size.width - wide, right = if (fromLeft) wide else size.width) { this@drawWithContent.drawContent() }
                }.background(tint.tile).padding(horizontal = 20.dp),
                contentAlignment = if (way.value > 0) Alignment.CenterStart else Alignment.CenterEnd,
            ) { Pic(what.icon, tint = tint.icon) }
        }
        Box(Modifier.offset { IntOffset(way.value.roundToInt(), 0) }) { content() }
    }
}
