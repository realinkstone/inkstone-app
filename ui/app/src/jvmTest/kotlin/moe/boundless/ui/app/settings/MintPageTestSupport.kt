package moe.boundless.ui.app.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import moe.boundless.ui.mint.MintTheme

/** A Mint page as the iPhone host draws it, with motion off so a test reads the settled frame. */
@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.mint(content: @Composable () -> Unit) = setContent { MintTheme { content() } }

/** Taps the page's own Back, the one the iPhone shows in place of the system bar. */
@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.tapBack() {
    onNodeWithContentDescription("Back").performClick()
}

/** Collects what a page sends. */
internal class Sent<E> {
    val all = mutableListOf<E>()
    val send: (E) -> Unit = { all += it }
}
