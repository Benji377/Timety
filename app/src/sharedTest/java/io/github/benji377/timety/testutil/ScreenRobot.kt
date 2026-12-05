package io.github.benji377.timety.testutil

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.espresso.Espresso
import io.github.benji377.timety.R
import io.github.benji377.timety.ui.navigation.BottomNavItem

/**
 * Drives the app's screens the way a user does, shared by the JVM sweep and the device journeys:
 * find by visible text or accessibility label, scroll there, tap with [performClick] (the node's
 * center, like a finger), and wait for the result. A failed wait lists what is on screen.
 */
interface ScreenRobot {
    val compose: ComposeTestRule
    val context: Context

    /** Back as the system back button does it, for navigation; [dismiss] closes dialogs. */
    fun pressBack()

    /** Told where on the screen each tap lands, so a failure can show it; ignored by default. */
    fun onTap(at: Offset) = Unit

    fun str(resId: Int, vararg args: Any): String = context.getString(resId, *args)

    fun openTab(item: BottomNavItem) {
        // The bar's items are selectable tabs; a settings row or screen title with the same words isn't.
        val label = str(item.titleRes)
        try {
            clickInView(compose.onAllNodes(hasText(label) and isSelectable()).onFirst())
        } catch (e: AssertionError) {
            val matches = compose.onAllNodes(hasText(label) and isSelectable())
                .fetchSemanticsNodes().map { "${it.boundsInRoot} ${it.config}" }
            throw AssertionError("Couldn't open ${item.route}: $matches\nOn screen: ${screenText()}", e)
        }
        compose.waitForIdle()
    }

    fun exists(text: String, substring: Boolean = false): Boolean =
        compose.onAllNodesWithText(text, substring = substring, useUnmergedTree = true)
            .fetchSemanticsNodes().isNotEmpty()

    fun existsDesc(description: String): Boolean =
        compose.onAllNodes(hasContentDescription(description), useUnmergedTree = true)
            .fetchSemanticsNodes().isNotEmpty()

    /** Waits until [text] shows; fails with [what] otherwise. */
    fun expect(text: String, what: String = "\"$text\" shows", substring: Boolean = false) {
        if (!exists(text, substring)) scrollTo(hasText(text, substring = substring))
        try {
            compose.waitUntil(TIMEOUT_MS) { exists(text, substring) }
        } catch (e: ComposeTimeoutException) {
            throw AssertionError("Expected: $what\nOn screen: ${screenText()}", e)
        }
    }

    fun awaitMatch(matcher: SemanticsMatcher, useUnmergedTree: Boolean = false) {
        try {
            compose.waitUntil(TIMEOUT_MS) {
                compose.onAllNodes(matcher, useUnmergedTree).fetchSemanticsNodes().isNotEmpty()
            }
        } catch (e: ComposeTimeoutException) {
            throw AssertionError("Expected: ${matcher.description}\nOn screen: ${screenText()}", e)
        }
    }

    /** Every text, <field value> and [content description] on screen, for failure messages. */
    fun screenText(): String =
        compose.onAllNodes(SemanticsMatcher("any") { true }, useUnmergedTree = true).fetchSemanticsNodes()
            .flatMap { node ->
                node.config.getOrElseNullable(SemanticsProperties.Text) { null }.orEmpty().map { it.text } +
                    listOfNotNull(node.config.getOrElseNullable(SemanticsProperties.EditableText) { null }?.text?.let { "<$it>" }) +
                    node.config.getOrElseNullable(SemanticsProperties.ContentDescription) { null }.orEmpty().map { "[$it]" }
            }
            .distinct().joinToString(" | ")

    fun expectDesc(description: String, what: String = "\"$description\" shows") {
        try {
            compose.waitUntil(TIMEOUT_MS) { existsDesc(description) }
        } catch (e: ComposeTimeoutException) {
            throw AssertionError("Expected: $what\nOn screen: ${screenText()}", e)
        }
    }

    fun expectGone(text: String) {
        compose.waitUntil(TIMEOUT_MS) { !exists(text) }
    }

    /**
     * Lets the snackbars showing time out, as a user who waits. They live as long as the app, so
     * one can still cover a button on another screen, and the test clock never moves on its own.
     */
    fun waitOutSnackbars() {
        repeat(MAX_QUEUED_SNACKBARS) {
            if (!exists(str(R.string.commonLabelUndo))) return
            compose.mainClock.advanceTimeBy(TIMEOUT_MS)
            compose.waitForIdle()
        }
        throw AssertionError("Expected: the snackbars time out\nOn screen: ${screenText()}")
    }

    fun tap(text: String, substring: Boolean = false) {
        val matcher = hasText(text, substring = substring)
        scrollTo(matcher)
        expect(text, substring = substring)
        val clickable = compose.onAllNodes(matcher and hasClickAction())
        val target = if (clickable.fetchSemanticsNodes().isNotEmpty()) clickable.onFirst()
        else compose.onAllNodes(matcher, useUnmergedTree = true).onFirst()
        clickInView(target)
    }

    /** Taps the last clickable node showing [text]: in a dialog, the button rather than the screen behind. */
    fun tapLast(text: String) {
        val matcher = hasText(text) and hasClickAction()
        awaitMatch(matcher)
        clickInView(compose.onAllNodes(matcher).onLast())
    }

    /** Taps the node labelled [description] for accessibility; with [last], the last of several. */
    fun tapDesc(description: String, substring: Boolean = false, last: Boolean = false) {
        val matcher = hasContentDescription(description, substring = substring)
        scrollTo(matcher)
        awaitMatch(matcher, useUnmergedTree = true)
        val clickable = compose.onAllNodes(matcher and hasClickAction())
        val candidates = if (clickable.fetchSemanticsNodes().isNotEmpty()) clickable
        else compose.onAllNodes(matcher, useUnmergedTree = true)
        val target = if (last) candidates.onLast() else candidates.onFirst()
        clickInView(target)
    }

    // A tap lands where the node is drawn, so a node only partly on screen is brought fully into
    // view first; a node outside any scrolling list is tapped where it is.
    private fun clickInView(target: SemanticsNodeInteraction) {
        val _ = runCatching { target.performScrollTo() }
        compose.waitForIdle()
        val node = target.fetchSemanticsNode()
        onTap(node.positionOnScreen + Offset(node.size.width / 2f, node.size.height / 2f))
        target.performClick()
        compose.waitForIdle()
    }

    /** Types [text] into the field labelled (or showing) [label], replacing what it held. */
    fun typeInto(label: String, text: String) {
        val matcher = hasSetTextAction() and hasText(label, substring = true)
        scrollTo(matcher)
        awaitMatch(matcher)
        compose.onAllNodes(matcher).onFirst().performTextReplacement(text)
        hideKeyboard()
    }

    /** Types [text] into the [index]th text field on screen, for a field whose label sits outside it. */
    fun typeIntoField(index: Int, text: String) {
        awaitMatch(hasSetTextAction())
        compose.onAllNodes(hasSetTextAction())[index].performTextReplacement(text)
        hideKeyboard()
    }

    // As a user does after typing: on a device the keyboard would otherwise cover the bottom of
    // the screen and catch the next tap meant for what's underneath.
    private fun hideKeyboard() {
        compose.waitForIdle()
        Espresso.closeSoftKeyboard()
        compose.waitForIdle()
    }

    /** Taps the element whose tap is announced as [label], such as the Home greeting. */
    fun tapClickLabel(label: String) {
        val matcher = SemanticsMatcher("click label $label") {
            it.config.getOrElseNullable(SemanticsActions.OnClick) { null }?.label == label
        }
        awaitMatch(matcher)
        clickInView(compose.onAllNodes(matcher).onFirst())
    }

    /** Ticks the checkbox of the task tile titled [title]. */
    fun checkOff(title: String) {
        val matcher = hasContentDescription(title) and isToggleable()
        scrollTo(matcher)
        awaitMatch(matcher)
        clickInView(compose.onAllNodes(matcher).onFirst())
    }

    /** Scrolls every list on screen through each of its items, so all of them get composed. */
    fun scrollThrough() {
        val lists = compose.onAllNodes(hasScrollToIndexAction())
        lists.fetchSemanticsNodes().forEachIndexed { index, node ->
            // A list reports its items as rows, a row as columns; a lazy grid reports neither, so it
            // is stepped through until an index is past its end.
            val info = node.config.getOrElseNullable(SemanticsProperties.CollectionInfo) { null }
            val count = info?.let { maxOf(it.rowCount, it.columnCount) }?.takeIf { it > 0 } ?: MAX_UNKNOWN_ITEMS
            for (item in 0 until count) {
                if (runCatching { lists[index].performScrollToIndex(item) }.isFailure) break
                compose.waitForIdle()
            }
        }
    }

    /** Scrolls the first scrollable container that holds a node like [matcher] to it. */
    fun scrollTo(matcher: SemanticsMatcher) {
        // Only what's on top can be scrolled, as for a user: with a sheet or dialog open, the
        // screen behind stays put. Searching it would scroll away the row that opened the sheet,
        // and the sheet with it.
        val roots = compose.onAllNodes(isRoot()).fetchSemanticsNodes()
        val onTop = SemanticsMatcher("in the top window") { node -> topOf(node).id == roots.last().id }
        val scrollable = hasScrollToNodeAction() and onTop
        val scrollables = compose.onAllNodes(scrollable).fetchSemanticsNodes()
        for (index in scrollables.indices) {
            val scrolled = runCatching {
                compose.onAllNodes(scrollable)[index].performScrollToNode(matcher)
            }.isSuccess
            if (scrolled) return
        }
    }

    /** A date or time picker opened: a dialog with its Confirm button, or Material's time dial. */
    fun expectPicker(what: String) {
        try {
            compose.waitUntil(TIMEOUT_MS) { exists(str(R.string.commonLabelConfirm)) || existsDesc(SELECT_HOUR) }
        } catch (e: ComposeTimeoutException) {
            throw AssertionError("Expected: $what opens\nOn screen: ${screenText()}", e)
        }
    }

    /** Closes the picker or dialog on screen with Cancel. */
    fun cancel() = tap(str(R.string.commonLabelCancel))

    /** Closes the dialog or sheet on top with the system back key, as a user would. */
    fun dismiss() {
        Espresso.pressBack()
        compose.waitForIdle()
    }

    companion object {
        // Enough for any list the tests seed; a scroll past the end stops the walk sooner.
        const val MAX_UNKNOWN_ITEMS = 200
        const val TIMEOUT_MS = 5_000L

        // Snackbars queue and time out one after another.
        const val MAX_QUEUED_SNACKBARS = 5

        // Material's own label on the time picker's hour field.
        const val SELECT_HOUR = "Select hour"
    }
}

private tailrec fun topOf(node: SemanticsNode): SemanticsNode {
    val parent = node.parent ?: return node
    return topOf(parent)
}
