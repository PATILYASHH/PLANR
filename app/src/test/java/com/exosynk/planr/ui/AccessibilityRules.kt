package com.exosynk.planr.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.text.TextLayoutResult
import org.junit.Assert.assertEquals
import kotlin.math.roundToInt

/**
 * What PLANR promises for every screen: each control has a name and is at least 48 dp each way,
 * none is pushed off the side of the screen, and no words are cut off or broken in the middle.
 * Only the days of a calendar may be narrower, on screens too narrow for seven times 48 dp.
 */
fun SemanticsNodeInteractionsProvider.assertAccessible() {
    // Merged is how a screen reader meets controls; each piece of text is only in the other one.
    val controls = nodes(merged = true).filter { it.isControl() }.flatMap { it.problems() }
    val words = nodes(merged = false).flatMap { it.cutOffWords() }
    assertEquals("", (controls + words).distinct().joinToString("\n"))
}

private fun SemanticsNodeInteractionsProvider.nodes(merged: Boolean): List<SemanticsNode> {
    fun SemanticsNode.andBelow(): List<SemanticsNode> = listOf(this) + children.flatMap { it.andBelow() }
    return onAllNodes(isRoot(), useUnmergedTree = !merged).fetchSemanticsNodes().flatMap { it.andBelow() }
}

/** A day of a calendar: "Friday 8 January 2027", "Saturday 26 December, selected, 2 planned". */
private val DAY = Regex("""\p{L}+ \d{1,2} \p{L}+( \d{4})?(, .*)?""")

private fun SemanticsNode.isControl(): Boolean =
    listOf(SemanticsActions.OnClick, SemanticsActions.SetText, SemanticsActions.SetProgress).any { config.contains(it) }

/** What a screen reader says for this, without what kind of control it is and its state. */
fun SemanticsNode.spokenName(): String {
    val described = config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
    val written = config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    return (described + written).joinToString(", ").trim()
}

private fun SemanticsNode.problems(): List<String> {
    val name = spokenName()
    val density = layoutInfo.density.density
    val width = size.width / density
    val height = size.height / density
    val screen = generateSequence(this) { it.parent }.last().size.width
    val left = positionInRoot.x
    val narrowest = if (DAY.matches(name)) minOf(48f, (screen / density - 24) / 7) else 48f
    val scrollsSideways = generateSequence(this) { it.parent }.any { it.config.contains(SemanticsProperties.HorizontalScrollAxisRange) }
    return listOfNotNull(
        "a control without a name at $boundsInRoot".takeIf { name.isEmpty() },
        "\"$name\" is only ${width.roundToInt()} by ${height.roundToInt()} dp".takeIf { width < narrowest - .5f || height < 47.5f },
        "\"$name\" reaches past the side of the screen".takeIf { !scrollsSideways && (left < -1 || left + size.width > screen + 1) },
    )
}

private fun SemanticsNode.cutOffWords(): List<String> {
    val drawn = mutableListOf<TextLayoutResult>()
    config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(drawn)
    return drawn.flatMap { t ->
        val lines = 0 until t.lineCount
        val words = t.layoutInput.text
        // What was typed into a field that doesn't grow is as wide as it wants to be, and mostly out of sight.
        val outOfSight = config.contains(SemanticsActions.SetText) && t.size.width > size.width
        val tooWide = outOfSight || lines.any { t.isLineEllipsized(it) || t.getLineRight(it) - t.getLineLeft(it) > t.size.width + 1 }
        val tooHigh = t.multiParagraph.didExceedMaxLines || t.multiParagraph.height > t.size.height + 1
        val broken = lines.map(t::getLineEnd).any { it in 1 until words.length && words[it - 1].isLetterOrDigit() && words[it].isLetterOrDigit() }
        listOfNotNull("\"$words\" is cut off".takeIf { tooWide || tooHigh }, "\"$words\" is broken in the middle of a word".takeIf { broken })
    }
}
