package com.exosynk.planr.ui

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement

// What a person does with a screen. Things are found by the words that are seen or read out.

/** Has [text] among its words. A heading only counts if it does something. */
private fun says(text: String) = (hasText(text) or hasContentDescription(text)) and (!isHeading() or hasClickAction())

/** What is called [text], on the sheet that is open if there is one, brought onto the screen if it is further down. A row can be called by any of its words, if nothing else has that name. */
fun ComposeTestRule.find(text: String): SemanticsNodeInteraction {
    val list = hasScrollToNodeAction()
    val inFront = isInFront()
    // It may still be on its way, from the database for one.
    fun missing() = onAllNodes(says(text)).fetchSemanticsNodes().isEmpty()
    if (missing()) try {
        waitTill { !missing() || (onAllNodes(list).fetchSemanticsNodes().isNotEmpty() && runCatching { onAllNodes(list).onLast().performScrollToNode(says(text)) }.isSuccess) }
    } catch (e: ComposeTimeoutException) {
        throw AssertionError("Nothing is called \"$text\", only: " + spoken().joinToString("; "), e)
    }
    val named = says(text) and SemanticsMatcher("is called \"$text\"") { it.spokenName() == text }
    val it = inFront and if (onAllNodes(inFront and named).fetchSemanticsNodes().isNotEmpty()) named else says(text)
    if (onAllNodes(it and hasAnyAncestor(hasScrollAction())).fetchSemanticsNodes().isNotEmpty()) onNode(it).performScrollTo()
    return onNode(it)
}

/** On the sheet that is open, or in the menu, if there is one. */
private fun ComposeTestRule.isInFront(): SemanticsMatcher {
    val front = onAllNodes(isRoot()).fetchSemanticsNodes().last().id
    return SemanticsMatcher("is in front") { node -> generateSequence(node) { it.parent }.last().id == front }
}

fun ComposeTestRule.press(text: String) {
    find(text).performClick()
    waitForIdle()
}

/** Fills in the field that is called [label]. */
fun ComposeTestRule.type(label: String, text: String) {
    onNode(isInFront() and hasSetTextAction() and hasText(label)).performTextReplacement(text)
    waitForIdle()
}

/** Nothing says it, no heading either. */
fun ComposeTestRule.gone(text: String): Boolean = onAllNodes(hasText(text) or hasContentDescription(text)).fetchSemanticsNodes().isEmpty()

/**
 * Everything a screen reader finds on what is in front, in the order that Compose gives it: what is
 * beside each other is a row and is read from left to right, and the rows from top to bottom.
 */
@OptIn(ExperimentalComposeUiApi::class)
fun ComposeTestRule.spoken(): List<String> {
    fun SemanticsNode.all(): List<SemanticsNode> = listOf(this) + children.flatMap { it.all() }
    class Row(var top: Float, var bottom: Float, val nodes: MutableList<SemanticsNode>)
    val rows = mutableListOf<Row>()
    for (n in onAllNodes(isRoot()).onLast().fetchSemanticsNode().all().filter { it.spokenName().isNotEmpty() && SemanticsProperties.InvisibleToUser !in it.config }) {
        val top = n.positionInRoot.y
        val bottom = top + n.size.height
        val row = rows.firstOrNull { maxOf(it.top, top) < minOf(it.bottom, bottom) }
        if (row == null) rows += Row(top, bottom, mutableListOf(n))
        else {
            row.top = maxOf(row.top, top)
            row.bottom = minOf(row.bottom, bottom)
            row.nodes += n
        }
    }
    return rows.sortedWith(compareBy({ it.top }, { it.bottom })).flatMap { row -> row.nodes.sortedBy { it.positionInRoot.x } }.map { it.spokenName() }
}
