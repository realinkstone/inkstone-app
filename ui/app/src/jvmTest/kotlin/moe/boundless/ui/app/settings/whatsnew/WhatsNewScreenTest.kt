package moe.boundless.ui.app.settings.whatsnew

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.tapBack
import moe.boundless.ui.app.settings.word
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class WhatsNewScreenTest {
    private val entries =
        listOf(
            WhatsNewEntry(
                "Version 4.0.0",
                listOf(
                    WhatsNewItem(WhatsNewKind.New, "A new thing"),
                    WhatsNewItem(WhatsNewKind.Improved, "A better thing"),
                    WhatsNewItem(WhatsNewKind.Removed, "A gone thing"),
                ),
            ),
            WhatsNewEntry("Version 3.9.0", listOf(WhatsNewItem(WhatsNewKind.New, "An older thing"))),
        )

    @Test
    fun `entries show their titles and lines in order`() =
        runComposeUiTest {
            mint { WhatsNewScreen(entries, false, {}, {}, animate = false) }
            onNodeWithTag(WhatsNewTags.SCREEN).assertIsDisplayed()
            word("Version 4.0.0").assertExists()
            word("A new thing").assertExists()
            word("A better thing").assertExists()
            word("A gone thing").assertExists()
            word("Version 3.9.0").assertExists()
            val first = word("Version 4.0.0").fetchSemanticsNode().boundsInRoot.top
            val second = word("Version 3.9.0").fetchSemanticsNode().boundsInRoot.top
            assertEquals(true, first < second)
        }

    @Test
    fun `each line carries the mark of its kind`() =
        runComposeUiTest {
            mint { WhatsNewScreen(entries, false, {}, {}, animate = false) }
            onAllNodesWithText("+").assertCountEquals(2)
            word("/").assertExists()
            word("x").assertExists()
        }

    @Test
    fun `loading shows no failure and no retry`() =
        runComposeUiTest {
            mint { WhatsNewScreen(emptyList(), false, {}, {}, animate = false) }
            word("The release notes could not be loaded.").assertDoesNotExist()
            onNodeWithTag(WhatsNewTags.RETRY).assertDoesNotExist()
        }

    @Test
    fun `a failure says so and retry calls its callback`() =
        runComposeUiTest {
            var retries = 0
            mint { WhatsNewScreen(emptyList(), true, { retries++ }, {}, animate = false) }
            word("The release notes could not be loaded.").assertExists()
            onNodeWithTag(WhatsNewTags.RETRY).performClick()
            assertEquals(1, retries)
        }

    @Test
    fun `entries hide the failure even when failed is set`() =
        runComposeUiTest {
            mint { WhatsNewScreen(entries, true, {}, {}, animate = false) }
            onNodeWithTag(WhatsNewTags.RETRY).assertDoesNotExist()
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            mint { WhatsNewScreen(entries, false, {}, { backs++ }, animate = false) }
            tapBack()
            assertEquals(1, backs)
        }
}
