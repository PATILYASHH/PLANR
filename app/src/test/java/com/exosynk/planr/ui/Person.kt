package com.exosynk.planr.ui

import androidx.compose.ui.semantics.SemanticsNode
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
    if (gone(text)) try {
        waitTill { !gone(text) || (onAllNodes(list).fetchSemanticsNodes().isNotEmpty() && runCatching { onAllNodes(list).onLast().performScrollToNode(says(text)) }.isSuccess) }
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

fun ComposeTestRule.gone(text: String): Boolean = onAllNodes(says(text)).fetchSemanticsNodes().isEmpty()

/** Everything a screen reader finds from top to bottom, on what is in front. */
fun ComposeTestRule.spoken(): List<String> {
    fun SemanticsNode.all(): List<SemanticsNode> = listOf(this) + children.flatMap { it.all() }
    return onAllNodes(isRoot()).onLast().fetchSemanticsNode().all().sortedBy { it.positionInRoot.y }.map { it.spokenName() }.filter { it.isNotEmpty() }
}
