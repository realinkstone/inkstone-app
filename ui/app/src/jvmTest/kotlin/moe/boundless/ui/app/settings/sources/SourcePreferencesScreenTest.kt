package moe.boundless.ui.app.settings.sources

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.feature.settings.SettingsEvent
import moe.boundless.feature.settings.SettingsUiState
import moe.boundless.feature.settings.SourcesSection
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.assertSent
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.tapBack
import moe.boundless.ui.app.settings.word
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class SourcePreferencesScreenTest {
    private val loaded = SettingsUiState(isLoaded = true)

    @Test
    fun `a page still loading shows no rows`() =
        runComposeUiTest {
            mint { SourcePreferencesScreen(SettingsUiState(), {}, {}, animate = false) }
            onNodeWithTag(SourcePreferencesTags.SCREEN).assertIsDisplayed()
            onNodeWithTag(SourcePreferencesTags.AUTO_UPDATE).assertDoesNotExist()
            onNodeWithTag(SourcePreferencesTags.CLEAR).assertDoesNotExist()
        }

    @Test
    fun `the update switch reads its value and sends the flip`() =
        runComposeUiTest {
            val sent = Sent<SettingsEvent>()
            mint { SourcePreferencesScreen(loaded, sent.send, {}, animate = false) }
            onNodeWithTag(SourcePreferencesTags.AUTO_UPDATE).performClick()
            assertSent(listOf<SettingsEvent>(SettingsEvent.SetAutoUpdateOnLaunch(false)), sent.all)
        }

    @Test
    fun `clear asks first and then sends the clear`() =
        runComposeUiTest {
            val sent = Sent<SettingsEvent>()
            mint { SourcePreferencesScreen(loaded, sent.send, {}, animate = false) }
            onNodeWithTag(SourcePreferencesTags.CLEAR).performClick()
            word("Clear saved logins?").assertExists()
            assertTrue(sent.all.isEmpty())
            onAllNodesWithText("Clear", ignoreCase = true).onLast().performClick()
            assertSent(listOf<SettingsEvent>(SettingsEvent.ClearSavedLogins), sent.all)
        }

    @Test
    fun `cancelling the clear sends nothing`() =
        runComposeUiTest {
            val sent = Sent<SettingsEvent>()
            mint { SourcePreferencesScreen(loaded, sent.send, {}, animate = false) }
            onNodeWithTag(SourcePreferencesTags.CLEAR).performClick()
            word("Cancel").performClick()
            assertTrue(sent.all.isEmpty())
            word("Clear saved logins?").assertDoesNotExist()
        }

    @Test
    fun `clearing in progress swaps the action for a spinner`() =
        runComposeUiTest {
            val state = loaded.copy(sources = SourcesSection(isClearingLogins = true))
            mint { SourcePreferencesScreen(state, {}, {}, animate = false) }
            onNodeWithTag(SourcePreferencesTags.CLEAR).assertDoesNotExist()
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            mint { SourcePreferencesScreen(loaded, {}, { backs++ }, animate = false) }
            tapBack()
            assertEquals(1, backs)
        }
}
