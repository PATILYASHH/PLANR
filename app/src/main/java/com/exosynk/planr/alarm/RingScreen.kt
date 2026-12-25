package com.exosynk.planr.alarm

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.invisibleToUser
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.sp
import com.exosynk.planr.alarm.AlarmService.Kind
import com.exosynk.planr.reminder.ReminderContact
import com.exosynk.planr.reminder.icon
import com.exosynk.planr.reminder.said
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.ui.components.ButtonKind
import com.exosynk.planr.ui.components.ButtonPair
import com.exosynk.planr.ui.components.Pic
import com.exosynk.planr.ui.components.PlanrButton
import com.exosynk.planr.ui.components.PlanrField
import com.exosynk.planr.ui.components.fitting
import com.exosynk.planr.ui.components.rememberNow
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.PlanrTheme
import com.exosynk.planr.ui.theme.moves
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import kotlin.random.Random

/**
 * What rings, and Stop and Snooze: large, apart from each other and always in the same place, for
 * someone who is half asleep.
 */
@Composable
internal fun RingScreen(
    ring: AlarmService.Ring,
    onSnooze: () -> Unit,
    onStop: () -> Unit,
    onReach: (ReminderContact) -> Unit,
    clock: () -> LocalDateTime = LocalDateTime::now,
) {
    val look = PlanrTheme.look
    val isReminder = ring.kind == Kind.REMINDER
    // Alarms and reminders count for themselves, so an alarm and a reminder can have the same number.
    var solving by rememberSaveable(ring.kind, ring.id) { mutableStateOf(false) }
    val kind = when (ring.kind) {
        Kind.ALARM -> "Alarm"
        Kind.REMINDER -> "Reminder"
        Kind.TEST -> ring.subtitle
    }
    Column(Modifier.fillMaxSize().background(look.bg).semantics { paneTitle = kind }.safeDrawingPadding().padding(horizontal = 16.dp)) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 24.dp),
            Arrangement.Center, Alignment.CenterHorizontally,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Pic(if (isReminder) Glyph.REMINDER else Glyph.ALARM, tint = look.link)
                Text(kind, style = look.type.cardTitle, color = look.link)
            }
            if (solving) {
                BackHandler { solving = false }
                Sums(onSolved = onStop, onBack = { solving = false })
            } else {
                Now(clock)
                // Only the word again if it has no name.
                val name = if (isReminder) ring.title else ring.subtitle
                if (name != kind) Words(name, look.type.tabTitle, look.text, Modifier.padding(top = 28.dp).semantics { heading() })
                if (isReminder && ring.subtitle != kind) Words(ring.subtitle, look.type.cardTitle.copy(fontWeight = look.type.value.fontWeight), look.muted, Modifier.padding(top = 6.dp))
                ring.contact?.let { PlanrButton(it.said, { onReach(it) }, Modifier.padding(top = 24.dp), ButtonKind.TONAL, it.icon) }
            }
        }
        if (!solving) {
            Row(Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
                val half = Modifier.weight(1f)
                val snoozes = ring.canSnooze
                when {
                    ring.challenge == DismissChallenge.MATH -> RingButton(Glyph.STOP, "Stop", "Solve $SUMS sums", "to stop", half, strong = !snoozes, said = "Stop, solve $SUMS sums") { solving = true }
                    isReminder -> RingButton(Glyph.CHECK, "Done", TWICE, "to mark it done", half, strong = !snoozes, twice = true, onDone = onStop)
                    else -> RingButton(Glyph.STOP, "Stop", TWICE, "to stop", half, strong = !snoozes, twice = true, onDone = onStop)
                }
                if (snoozes) {
                    val hint = listOfNotNull(minutes(ring.snoozeMinutes), ring.snoozesLeft?.let { "$it left" }).joinToString(", ")
                    RingButton(Glyph.SNOOZE, "Snooze", hint, "to snooze", half, strong = true, said = "Snooze, $hint", onDone = onSnooze)
                }
            }
        }
    }
}

private const val TWICE = "Tap twice or drag"

/** The time, as large as fits on one line, and the date. */
@Composable
private fun Now(clock: () -> LocalDateTime) {
    val look = PlanrTheme.look
    val t = TimeText.of(LocalContext.current)
    val now = rememberNow(clock)
    val time = t.time(now.toLocalTime())
    BoxWithConstraints(Modifier.padding(top = 12.dp)) {
        val style = fitting(listOf(time), look.type.clock.copy(fontSize = 96.sp, letterSpacing = (-.03).em, lineHeight = 1.15.em), maxWidth)
        Text(time, style = style, color = look.text, maxLines = 1, softWrap = false)
    }
    Words(t.wholeDate(now.toLocalDate(), now.toLocalDate()), look.type.cardTitle.copy(fontWeight = look.type.value.fontWeight), look.muted)
}

@Composable
private fun Words(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) = Text(text, modifier, color, style = style, textAlign = TextAlign.Center)

/**
 * A large round button that can also be dragged away.
 *
 * @param hint how to use it, or what it does. Shown, but not read out: a screen reader has its own way.
 * @param purpose ends what it says meanwhile: "Tap again to stop".
 * @param strong is what stands out of the two.
 * @param twice asks for a second tap, so that a sleepy touch does nothing. A screen reader, a switch or a key needs one action.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun RingButton(
    icon: Glyph, title: String, hint: String, purpose: String, modifier: Modifier,
    strong: Boolean, twice: Boolean = false, said: String = title, onDone: () -> Unit,
) {
    val look = PlanrTheme.look
    val far = with(LocalDensity.current) { 90.dp.toPx() }
    var asked by remember { mutableStateOf(false) }
    var pulled by remember { mutableStateOf(Offset.Zero) }
    val isFar = pulled.getDistance() >= far

    // The phone's owner may have asked for more time to act.
    val patience = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(5_000, containsText = true, containsControls = true) ?: 5_000
    if (asked) LaunchedEffect(Unit) { delay(patience); asked = false }

    val tap by rememberUpdatedState { if (!twice || asked) onDone() else asked = true }
    val letGo by rememberUpdatedState(onDone)
    val touch = remember { MutableInteractionSource() }
    val focused by touch.collectIsFocusedAsState()
    val full = strong || asked || isFar
    val quiet = if (look.noir) Color.Transparent else look.track
    val fill by animateColorAsState(if (full) look.primary else quiet, look.moves(), label = "fill")
    val ink by animateColorAsState(if (full) look.onPrimary else look.text, look.moves(), label = "ink")
    val at by animateOffsetAsState(pulled, if (pulled == Offset.Zero) look.moves() else snap(), label = "pull")
    val edge = if (focused || isFar) look.link else if (look.noir || !full) look.outline else Color.Transparent

    Box(modifier) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.offset { at.round() }.size(112.dp).background(fill, CircleShape)
                    .border(if (focused || isFar) 4.dp else look.shape.controlEdge, edge, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Pic(icon, size = 44.dp, tint = ink) }
            Words(title, look.type.cardTitle.copy(fontSize = 19.sp), look.text, Modifier.padding(top = 10.dp).semantics { invisibleToUser() })
            val again = "Tap again $purpose"
            val ready = "Let go $purpose"
            // As high as the longest of the three, so that nothing moves under a finger when it changes.
            Box(Modifier.padding(horizontal = 4.dp), contentAlignment = Alignment.TopCenter) {
                listOf(hint, again, ready).forEach { Words(it, look.type.detail, look.muted, Modifier.alpha(0f).clearAndSetSemantics { }) }
                val now = if (isFar) ready else if (asked) again else hint
                Words(now, look.type.detail, if (now == hint) look.muted else look.link, Modifier.semantics { invisibleToUser() })
            }
        }
        Box(
            Modifier.matchParentSize()
                .clickable(touch, indication = null, role = Role.Button) { onDone() }
                .semantics { contentDescription = said }
                .tappedOrPulled(far, { pulled = it }, { tap() }, { letGo() }),
        )
    }
}

/** Takes every touch, so that what is clickable outside of it only gets keys and what a screen reader asks for. */
private fun Modifier.tappedOrPulled(far: Float, onPull: (Offset) -> Unit, onTap: () -> Unit, onFar: () -> Unit) = pointerInput(far) {
    awaitEachGesture {
        val finger = awaitFirstDown().also { it.consume() }
        // A finger isn't steady: this much is still a tap.
        var steady = true
        do {
            val now = awaitPointerEvent().changes.firstOrNull { it.id == finger.id } ?: break
            val takenAway = now.isConsumed
            val away = now.position - finger.position
            steady = steady && away.getDistance() <= 24.dp.toPx()
            now.consume()
            if (now.pressed) {
                if (!steady) onPull(away)
            } else if (!takenAway) {
                if (steady) onTap() else if (away.getDistance() >= far) onFar()
            }
        } while (now.pressed)
        onPull(Offset.Zero)
    }
}

// ── Sums ────────────────────────────────────────────────────────────────

private const val SUMS = 3

private class Sum(val shown: String, val said: String, val result: Int)

private fun Random.sum(): Sum = if (nextBoolean()) {
    val a = nextInt(12, 60)
    val b = nextInt(12, 60)
    Sum("$a + $b", "$a plus $b", a + b)
} else {
    val a = nextInt(3, 13)
    val b = nextInt(3, 13)
    Sum("$a × $b", "$a times $b", a * b)
}

/** A few quick sums, so that an alarm isn't stopped half asleep. */
@Composable
private fun Sums(onSolved: () -> Unit, onBack: () -> Unit) {
    val look = PlanrTheme.look
    var solved by rememberSaveable { mutableIntStateOf(0) }
    var seed by rememberSaveable { mutableLongStateOf(Random.nextLong()) }
    var answer by rememberSaveable { mutableStateOf("") }
    var wrong by rememberSaveable { mutableStateOf(false) }
    val sum = remember(seed) { Random(seed).sum() }
    val check = {
        wrong = answer.toIntOrNull() != sum.result
        if (!wrong) {
            answer = ""
            if (solved + 1 == SUMS) onSolved() else { solved++; seed = Random.nextLong() }
        }
    }
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { field.requestFocus() }
    Text("Sum ${solved + 1} of $SUMS", Modifier.padding(top = 20.dp).semantics { heading() }, look.muted, style = look.type.label)
    Text(sum.shown, Modifier.padding(top = 4.dp, bottom = 16.dp).clearAndSetSemantics { contentDescription = sum.said }, look.text, style = look.type.clock)
    PlanrField(
        "Your answer", answer, { answer = it.filter(Char::isDigit).take(4); wrong = false }, Modifier.focusRequester(field),
        error = if (wrong) "Not quite. Try again." else null,
        keyboard = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        actions = KeyboardActions(onDone = { check() }),
    )
    ButtonPair("Back", onBack, "Check", check, modifier = Modifier.padding(top = 16.dp))
}
