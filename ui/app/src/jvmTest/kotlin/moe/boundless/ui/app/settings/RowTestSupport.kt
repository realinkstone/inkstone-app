package moe.boundless.ui.app.settings

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo

/** A row or option found by its words, whatever the case: mono labels draw in capitals. */
@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.word(
    text: String,
    substring: Boolean = false,
): SemanticsNodeInteraction = onNodeWithText(text, substring = substring, ignoreCase = true)

/** The [index]th of several nodes that share their words. */
@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.wordAt(
    text: String,
    index: Int,
): SemanticsNodeInteraction = onAllNodesWithText(text, ignoreCase = true)[index]

/** Scrolls the row into view and taps it. */
@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.tap(text: String) {
    word(text).performScrollTo().performClick()
}

/** Scrolls to a switch row by its words and flips it. */
@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.flip(text: String) {
    onNode(
        androidx.compose.ui.test
            .isToggleable() and
            androidx.compose.ui.test
                .hasText(text, ignoreCase = true),
    ).performScrollTo().performClick()
}

/** Compares what a page sent with what was expected, typed by the event kind. */
internal fun <E> assertSent(
    expected: List<E>,
    actual: List<E>,
) = kotlin.test.assertEquals(expected, actual)
