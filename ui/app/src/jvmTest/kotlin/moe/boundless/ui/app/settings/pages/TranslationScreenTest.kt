package moe.boundless.ui.app.settings.pages

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.translation.NovelDisplay
import moe.boundless.core.model.translation.TranslationLanguage
import moe.boundless.feature.settings.translation.TranslationEvent
import moe.boundless.feature.settings.translation.TranslationUiState
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.tapBack
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class TranslationScreenTest {
    private val en = TranslationLanguage("en", "English")
    private val ja = TranslationLanguage("ja", "Japanese")
    private val ko = TranslationLanguage("ko", "Korean")
    private val loaded =
        TranslationUiState(
            isLoaded = true,
            targets = listOf(en, ja),
            readableSources = listOf(ja, ko),
            novelSources = listOf(ja, ko),
            packs = listOf(en, ja),
            downloadable = listOf(ko),
            cacheBytes = 2048,
        )

    private fun ComposeUiTest.tap(tag: String) {
        onNodeWithTag(tag).performScrollTo().performClick()
    }

    private fun ComposeUiTest.inRow(
        tag: String,
        text: String,
    ): SemanticsNodeInteraction = onNode(hasText(text, ignoreCase = true) and hasAnyAncestor(hasTestTag(tag)))

    private fun ComposeUiTest.show(
        state: TranslationUiState,
        sent: Sent<TranslationEvent>,
    ) = mint { TranslationScreen(state, sent.send, {}, animate = false) }

    @Test
    fun `a page still loading shows no rows`() =
        runComposeUiTest {
            show(TranslationUiState(), Sent())
            onNodeWithTag("translation_list").assertIsDisplayed()
            onNodeWithTag("translation_target").assertDoesNotExist()
            onNodeWithTag("translation_clear").assertDoesNotExist()
        }

    @Test
    fun `an unsupported device says so and shows no settings`() =
        runComposeUiTest {
            show(loaded.copy(supported = false), Sent())
            onNodeWithText("Live translation is not available on this device.", ignoreCase = true).assertIsDisplayed()
            onNodeWithTag("translation_target").assertDoesNotExist()
            onNodeWithTag("translation_clear").assertDoesNotExist()
        }

    @Test
    fun `the target picks a language from the sheet`() =
        runComposeUiTest {
            val sent = Sent<TranslationEvent>()
            show(loaded, sent)
            inRow("translation_target", "Phone language (English)").performScrollTo().performClick()
            onAllNodesWithText("Japanese", ignoreCase = true).onLast().performClick()
            assertEquals(listOf<TranslationEvent>(TranslationEvent.SetTarget("ja")), sent.all)
        }

    @Test
    fun `the phone language option sends an empty target`() =
        runComposeUiTest {
            val sent = Sent<TranslationEvent>()
            show(loaded.copy(target = "ja"), sent)
            inRow("translation_target", "Japanese").performScrollTo().performClick()
            onNodeWithText("Phone language (English)", ignoreCase = true).performClick()
            assertEquals(listOf<TranslationEvent>(TranslationEvent.SetTarget("")), sent.all)
        }

    @Test
    fun `the page language picks a source`() =
        runComposeUiTest {
            val sent = Sent<TranslationEvent>()
            show(loaded, sent)
            inRow("translation_source", "Detect automatically").performScrollTo().performClick()
            onNodeWithText("Korean", ignoreCase = true).performClick()
            assertEquals(listOf<TranslationEvent>(TranslationEvent.SetSource("ko")), sent.all)
        }

    @Test
    fun `the novel language picks a source`() =
        runComposeUiTest {
            val sent = Sent<TranslationEvent>()
            show(loaded.copy(novelSource = "ja"), sent)
            inRow("translation_novel_source", "Japanese").performScrollTo().performClick()
            onNodeWithText("Korean", ignoreCase = true).performClick()
            assertEquals(listOf<TranslationEvent>(TranslationEvent.SetNovelSource("ko")), sent.all)
        }

    @Test
    fun `the novel display sends the pick`() =
        runComposeUiTest {
            val sent = Sent<TranslationEvent>()
            show(loaded, sent)
            inRow("translation_display", "Bilingual").performScrollTo().performClick()
            assertEquals(listOf<TranslationEvent>(TranslationEvent.SetNovelDisplay(NovelDisplay.Bilingual)), sent.all)
        }

    @Test
    fun `titles translated by themselves can be cleared`() =
        runComposeUiTest {
            val sent = Sent<TranslationEvent>()
            show(loaded.copy(autoTranslatedTitles = 4), sent)
            onNodeWithText("4 titles open translated.", ignoreCase = true).performScrollTo().assertIsDisplayed()
            inRow("translation_stop_auto", "Clear").performScrollTo().performClick()
            assertEquals(listOf<TranslationEvent>(TranslationEvent.ClearAutoTranslated), sent.all)
        }

    @Test
    fun `no auto translated title hides the stop row`() =
        runComposeUiTest {
            show(loaded, Sent())
            onNodeWithTag("translation_stop_auto").assertDoesNotExist()
        }

    @Test
    fun `wifi only sends the opposite`() =
        runComposeUiTest {
            val sent = Sent<TranslationEvent>()
            show(loaded, sent)
            tap("translation_wifi_only")
            assertEquals(listOf<TranslationEvent>(TranslationEvent.SetWifiOnly(false)), sent.all)
        }

    @Test
    fun `packs still being read say checking`() =
        runComposeUiTest {
            show(loaded.copy(packs = null), Sent())
            onNodeWithText("Checking this device", ignoreCase = true).performScrollTo().assertIsDisplayed()
        }

    @Test
    fun `english is built in and a pack is removed by its row`() =
        runComposeUiTest {
            val sent = Sent<TranslationEvent>()
            show(loaded, sent)
            onNodeWithText("Built in", ignoreCase = true).performScrollTo().assertIsDisplayed()
            onNodeWithTag("translation_remove_en").assertDoesNotExist()
            tap("translation_remove_ja")
            assertEquals(listOf<TranslationEvent>(TranslationEvent.Delete("ja")), sent.all)
        }

    @Test
    fun `packs the system keeps have no remove`() =
        runComposeUiTest {
            show(loaded.copy(canRemovePacks = false), Sent())
            onNodeWithTag("translation_pack_ja").assertExists()
            onNodeWithTag("translation_remove_ja").assertDoesNotExist()
        }

    @Test
    fun `a pack being worked on has no remove`() =
        runComposeUiTest {
            show(loaded.copy(busy = setOf("ja")), Sent())
            onNodeWithTag("translation_remove_ja").assertDoesNotExist()
        }

    @Test
    fun `download picks a language to fetch`() =
        runComposeUiTest {
            val sent = Sent<TranslationEvent>()
            show(loaded, sent)
            inRow("translation_download", "Choose").performScrollTo().performClick()
            onNodeWithText("Korean", ignoreCase = true).performClick()
            assertEquals(listOf<TranslationEvent>(TranslationEvent.Download("ko")), sent.all)
        }

    @Test
    fun `a download under way reads downloading`() =
        runComposeUiTest {
            show(loaded.copy(busy = setOf("ko")), Sent())
            inRow("translation_download", "Downloading").performScrollTo().assertIsDisplayed()
        }

    @Test
    fun `clear saved translations sends its event and the note shows the size`() =
        runComposeUiTest {
            val sent = Sent<TranslationEvent>()
            show(loaded, sent)
            onNodeWithText("2 KB kept", substring = true, ignoreCase = true).performScrollTo().assertIsDisplayed()
            inRow("translation_clear", "Clear").performScrollTo().performClick()
            assertEquals(listOf<TranslationEvent>(TranslationEvent.ClearSaved), sent.all)
        }

    @Test
    fun `the credit follows the platform`() =
        runComposeUiTest {
            show(loaded.copy(apple = true), Sent())
            onNodeWithText("Translation by Apple", substring = true, ignoreCase = true).performScrollTo().assertIsDisplayed()
        }

    @Test
    fun `a notice shows and a tap reports it shown`() =
        runComposeUiTest {
            val sent = Sent<TranslationEvent>()
            show(loaded.copy(message = UserMessage(4, "Pack removed")), sent)
            onNodeWithText("Pack removed", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("Pack removed", ignoreCase = true).performClick()
            assertTrue(TranslationEvent.MessageShown(4) in sent.all)
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            mint { TranslationScreen(loaded, {}, { backs++ }, animate = false) }
            tapBack()
            assertEquals(1, backs)
        }
}
