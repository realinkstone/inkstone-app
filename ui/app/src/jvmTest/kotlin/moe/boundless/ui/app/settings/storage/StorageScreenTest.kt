package moe.boundless.ui.app.settings.storage

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.model.ReadingCacheLimit
import moe.boundless.feature.settings.storage.StorageBucket
import moe.boundless.feature.settings.storage.StorageEvent
import moe.boundless.feature.settings.storage.StorageRow
import moe.boundless.feature.settings.storage.StorageUiState
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.tapBack
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class StorageScreenTest {
    private val loaded =
        StorageUiState(
            isLoaded = true,
            rows = listOf(StorageRow(StorageBucket.Downloads, 2_000_000), StorageRow(StorageBucket.Images, 1_000_000)),
            totalBytes = 3_000_000,
            readingCacheBytes = 1_000_000,
            catalogueTitles = 12,
        )

    @Test
    fun `a page still loading shows no rows`() =
        runComposeUiTest {
            mint { StorageScreen(StorageUiState(), {}, {}, animate = false) }
            onNodeWithTag(StorageTags.SCREEN).assertIsDisplayed()
            onNodeWithText("Reading cache").assertDoesNotExist()
        }

    @Test
    fun `picking a limit sends it`() =
        runComposeUiTest {
            val sent = Sent<StorageEvent>()
            mint { StorageScreen(loaded, sent.send, {}, animate = false) }
            onNodeWithTag(StorageTags.limit(ReadingCacheLimit.Gb3.stored)).performScrollTo().performClick()
            assertEquals(listOf<StorageEvent>(StorageEvent.SetLimit(ReadingCacheLimit.Gb3)), sent.all)
        }

    @Test
    fun `clear sends the clear of the cache and of the catalogue`() =
        runComposeUiTest {
            val sent = Sent<StorageEvent>()
            mint { StorageScreen(loaded, sent.send, {}, animate = false) }
            onNodeWithTag(StorageTags.CLEAR).performScrollTo().performClick()
            onNodeWithTag(StorageTags.CLEAR_CATALOGUE).performScrollTo().performClick()
            assertEquals(listOf(StorageEvent.ClearReadingCache, StorageEvent.ClearCatalogue), sent.all)
        }

    @Test
    fun `nothing to clear leaves clear off`() =
        runComposeUiTest {
            mint { StorageScreen(loaded.copy(readingCacheBytes = 0, catalogueTitles = 0), {}, {}, animate = false) }
            onNodeWithTag(StorageTags.CLEAR).assertIsNotEnabled()
            onNodeWithTag(StorageTags.CLEAR_CATALOGUE).assertIsNotEnabled()
            onNodeWithText("Nothing cached").assertExists()
        }

    @Test
    fun `the catalogue switch reads and sends its value`() =
        runComposeUiTest {
            val sent = Sent<StorageEvent>()
            mint { StorageScreen(loaded, sent.send, {}, animate = false) }
            onNodeWithText("Build whole catalogue").performScrollTo()
            onNodeWithText("Build whole catalogue").performClick()
            assertEquals(listOf<StorageEvent>(StorageEvent.SetBuildWholeCatalogue(false)), sent.all)
        }

    @Test
    fun `the breakdown lists each kind and the total`() =
        runComposeUiTest {
            mint { StorageScreen(loaded, {}, {}, animate = false) }
            onNodeWithText("Downloaded chapters").performScrollTo().assertIsDisplayed()
            onNodeWithText("Page and cover images").assertExists()
            onNodeWithText("Total").assertExists()
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            mint { StorageScreen(loaded, {}, { backs++ }, animate = false) }
            tapBack()
            assertEquals(1, backs)
        }
}
