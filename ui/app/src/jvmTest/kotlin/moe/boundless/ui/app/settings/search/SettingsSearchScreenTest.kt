package moe.boundless.ui.app.settings.search

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.common.NavRequest
import moe.boundless.feature.settings.SettingsDestination
import moe.boundless.feature.settings.search.LabelRun
import moe.boundless.feature.settings.search.LabelRuns
import moe.boundless.feature.settings.search.SearchResultRow
import moe.boundless.feature.settings.search.SettingsSearchEvent
import moe.boundless.feature.settings.search.SettingsSearchUiState
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.assertSent
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.tapBack
import moe.boundless.ui.app.settings.word
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class SettingsSearchScreenTest {
    private fun result(
        id: Int,
        label: String,
        section: String,
        subtitle: String? = null,
    ) = SearchResultRow(id, LabelRuns(listOf(LabelRun(label, false))), section, subtitle)

    @Test
    fun `no words shows the prompt and no results`() =
        runComposeUiTest {
            mint { SettingsSearchScreen(SettingsSearchUiState(), {}, {}, {}, animate = false) }
            onNodeWithTag(SettingsSearchTags.SCREEN).assertIsDisplayed()
            word("Search across every setting").assertExists()
            onNodeWithTag(SettingsSearchTags.CLEAR).assertDoesNotExist()
        }

    @Test
    fun `typing sends the query`() =
        runComposeUiTest {
            val sent = Sent<SettingsSearchEvent>()
            mint { SettingsSearchScreen(SettingsSearchUiState(), sent.send, {}, {}, animate = false) }
            onNodeWithTag(SettingsSearchTags.FIELD).performTextInput("gray")
            assertSent(listOf<SettingsSearchEvent>(SettingsSearchEvent.SetQuery("gray")), sent.all)
        }

    @Test
    fun `clear empties the field and sends an empty query`() =
        runComposeUiTest {
            val sent = Sent<SettingsSearchEvent>()
            mint { SettingsSearchScreen(SettingsSearchUiState(query = "gray", hasWords = true), sent.send, {}, {}, animate = false) }
            onNodeWithTag(SettingsSearchTags.CLEAR).performClick()
            assertSent(listOf<SettingsSearchEvent>(SettingsSearchEvent.SetQuery("")), sent.all)
            onNodeWithTag(SettingsSearchTags.CLEAR).assertDoesNotExist()
        }

    @Test
    fun `words with no match say so with the words typed`() =
        runComposeUiTest {
            mint { SettingsSearchScreen(SettingsSearchUiState(query = " zzz ", hasWords = true), {}, {}, {}, animate = false) }
            word("No matching settings").assertExists()
            word("Nothing found for", substring = true).assertExists()
        }

    @Test
    fun `results show their count their section and their subtitle`() =
        runComposeUiTest {
            val results = listOf(result(1, "Grayscale", "Reading", "Black and white pages"), result(2, "Gray mode", "Appearance"))
            mint {
                SettingsSearchScreen(
                    SettingsSearchUiState(query = "gray", hasWords = true, results = results),
                    {},
                    {},
                    {},
                    animate = false,
                )
            }
            word("2 settings").assertExists()
            word("Grayscale").assertExists()
            word("Black and white pages").assertExists()
            onNodeWithTag(SettingsSearchTags.result(2)).assertExists()
        }

    @Test
    fun `a result sends open with its id`() =
        runComposeUiTest {
            val sent = Sent<SettingsSearchEvent>()
            val results = listOf(result(1, "Grayscale", "Reading"), result(2, "Gray mode", "Appearance"))
            mint {
                SettingsSearchScreen(
                    SettingsSearchUiState(query = "gray", hasWords = true, results = results),
                    sent.send,
                    {},
                    {},
                    animate = false,
                )
            }
            onNodeWithTag(SettingsSearchTags.result(2)).performClick()
            assertSent(listOf<SettingsSearchEvent>(SettingsSearchEvent.Open(2)), sent.all)
        }

    @Test
    fun `a navigation request opens its page and is acknowledged`() =
        runComposeUiTest {
            val sent = Sent<SettingsSearchEvent>()
            val opened = mutableListOf<SettingsDestination>()
            val state = SettingsSearchUiState(navRequest = NavRequest(9, SettingsDestination.Network))
            mint { SettingsSearchScreen(state, sent.send, {}, { opened += it }, animate = false) }
            waitForIdle()
            assertSent(listOf<SettingsDestination>(SettingsDestination.Network), opened)
            assertSent(listOf<SettingsSearchEvent>(SettingsSearchEvent.NavHandled(9)), sent.all)
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            mint { SettingsSearchScreen(SettingsSearchUiState(), {}, { backs++ }, {}, animate = false) }
            tapBack()
            assertEquals(1, backs)
        }
}
