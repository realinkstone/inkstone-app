package moe.boundless.ui.app.settings.series

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.model.series.SeriesDefaultPane
import moe.boundless.core.preferences.ChapterListSettings
import moe.boundless.feature.settings.series.SeriesPageEvent
import moe.boundless.feature.settings.series.SeriesPageUiState
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.assertSent
import moe.boundless.ui.app.settings.flip
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.tap
import moe.boundless.ui.app.settings.tapBack
import moe.boundless.ui.app.settings.word
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class SeriesPageScreenTest {
    private val loaded = SeriesPageUiState(isLoaded = true)

    @Test
    fun `a page still loading shows no rows`() =
        runComposeUiTest {
            mint { SeriesPageScreen(SeriesPageUiState(), {}, {}, animate = false) }
            onNodeWithTag(SeriesPageTags.SCREEN).assertIsDisplayed()
            word("Synopsis").assertDoesNotExist()
        }

    @Test
    fun `the page has no banner or info card rows`() =
        runComposeUiTest {
            mint { SeriesPageScreen(loaded, {}, {}, animate = false) }
            word("Cover banner").assertDoesNotExist()
            word("Tap a card to show more").assertDoesNotExist()
        }

    @Test
    fun `the synopsis switch sends its flip`() =
        runComposeUiTest {
            val sent = Sent<SeriesPageEvent>()
            mint { SeriesPageScreen(loaded, sent.send, {}, animate = false) }
            flip("Expand synopsis by default")
            assertSent(listOf<SeriesPageEvent>(SeriesPageEvent.SetSynopsisExpanded(true)), sent.all)
        }

    @Test
    fun `each opening page sends its choice and the one in force is marked`() =
        runComposeUiTest {
            val sent = Sent<SeriesPageEvent>()
            mint { SeriesPageScreen(loaded, sent.send, {}, animate = false) }
            word("Info").performScrollTo().assertIsSelected()
            tap("Read")
            tap("Last used")
            assertSent(
                listOf(SeriesPageEvent.SetDefaultPane(SeriesDefaultPane.Read), SeriesPageEvent.SetDefaultPane(SeriesDefaultPane.Last)),
                sent.all,
            )
        }

    @Test
    fun `the chapter list switches send their flips`() =
        runComposeUiTest {
            val sent = Sent<SeriesPageEvent>()
            val state = loaded.copy(chapters = ChapterListSettings(newestFirst = true, hideRead = false, mergeDuplicates = false))
            mint { SeriesPageScreen(state, sent.send, {}, animate = false) }
            flip("Newest first")
            flip("Hide read chapters")
            flip("Merge duplicate chapters")
            assertSent(
                listOf(
                    SeriesPageEvent.SetChaptersNewestFirst(false),
                    SeriesPageEvent.SetChaptersHideRead(true),
                    SeriesPageEvent.SetChaptersMergeDuplicates(true),
                ),
                sent.all,
            )
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            mint { SeriesPageScreen(loaded, {}, { backs++ }, animate = false) }
            tapBack()
            assertEquals(1, backs)
        }
}
