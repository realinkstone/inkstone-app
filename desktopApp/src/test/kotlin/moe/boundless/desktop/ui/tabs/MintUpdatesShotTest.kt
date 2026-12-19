package moe.boundless.desktop.ui.tabs

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import moe.boundless.core.common.UserMessage
import moe.boundless.desktop.ui.shot
import moe.boundless.feature.library.tabs.UpdatesUiState
import moe.boundless.ui.app.updates.UpdatesTags
import kotlin.test.Test

/** The shared Mint Updates screen drawn from fixtures at phone size and on a wide window, into `build/ui-shots`, to be looked at. */
@OptIn(ExperimentalTestApi::class)
class MintUpdatesShotTest {
    private val phone = Size(402f, 760f)
    private val wide = Size(1000f, 720f)

    private fun ComposeUiTest.show(
        state: UpdatesUiState,
        name: String,
        onBack: (() -> Unit)? = null,
        act: ComposeUiTest.() -> Unit = {},
    ) {
        setContent { UpdatesUnderTest(state, onBack = onBack, copy = {}) }
        waitForIdle()
        act()
        waitForIdle()
        shot(name)
    }

    @Test
    fun `the grouped feed`() = runSkikoComposeUiTest(phone) { show(MintUpdatesFixtures.feed(), "mint-updates-grouped") }

    @Test
    fun `the grouped feed scrolled`() =
        runSkikoComposeUiTest(phone) {
            show(MintUpdatesFixtures.feed(), "mint-updates-scrolled") { onNodeWithTag(UpdatesTags.LIST).performScrollToIndex(6) }
        }

    @Test
    fun `the feed pushed over the shell`() =
        runSkikoComposeUiTest(phone) { show(MintUpdatesFixtures.feed(), "mint-updates-pushed", onBack = {}) }

    @Test
    fun `the feed without day headings`() = runSkikoComposeUiTest(phone) { show(MintUpdatesFixtures.ungrouped(), "mint-updates-ungrouped") }

    @Test
    fun `a check that is running`() =
        runSkikoComposeUiTest(phone) { show(MintUpdatesFixtures.feed().copy(isChecking = true), "mint-updates-checking") }

    @Test
    fun `nothing new`() = runSkikoComposeUiTest(phone) { show(UpdatesUiState(isLoaded = true), "mint-updates-empty") }

    @Test
    fun `not read yet`() = runSkikoComposeUiTest(phone) { show(UpdatesUiState(), "mint-updates-loading") }

    @Test
    fun `a notice at the foot`() =
        runSkikoComposeUiTest(phone) {
            show(MintUpdatesFixtures.feed().copy(message = UserMessage(3, "Updates feed cleared.")), "mint-updates-toast")
        }

    @Test
    fun `the feed options`() =
        runSkikoComposeUiTest(phone) {
            show(MintUpdatesFixtures.feed().copy(limit = 200), "mint-updates-options") {
                onNodeWithTag(UpdatesTags.OPTIONS_BUTTON).performClick()
            }
        }

    @Test
    fun `the question before the feed is cleared`() =
        runSkikoComposeUiTest(phone) {
            show(MintUpdatesFixtures.feed(), "mint-updates-clear") {
                onNodeWithTag(UpdatesTags.OPTIONS_BUTTON).performClick()
                onNodeWithTag(UpdatesTags.CLEAR).performClick()
            }
        }

    @Test
    fun `the feed on a wide window`() = runSkikoComposeUiTest(wide) { show(MintUpdatesFixtures.feed(), "mint-updates-wide") }
}
