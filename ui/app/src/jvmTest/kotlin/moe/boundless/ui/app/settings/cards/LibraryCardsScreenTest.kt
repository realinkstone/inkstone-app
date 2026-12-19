package moe.boundless.ui.app.settings.cards

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.model.library.CardProgressStyle
import moe.boundless.core.model.library.ContinueRailStyle
import moe.boundless.core.model.library.LibraryDisplayMode
import moe.boundless.core.model.library.LibraryGridDensity
import moe.boundless.core.model.library.LibraryProgressReadout
import moe.boundless.feature.settings.cards.LibraryCardsEvent
import moe.boundless.feature.settings.cards.LibraryCardsUiState
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.assertSent
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.tap
import moe.boundless.ui.app.settings.tapBack
import moe.boundless.ui.app.settings.word
import moe.boundless.ui.app.settings.wordAt
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class LibraryCardsScreenTest {
    private val loaded = LibraryCardsUiState(isLoaded = true)

    @Test
    fun `a page still loading shows no rows`() =
        runComposeUiTest {
            mint { LibraryCardsScreen(LibraryCardsUiState(), {}, {}, animate = false) }
            onNodeWithTag(LibraryCardsTags.SCREEN).assertIsDisplayed()
            word("Layout").assertDoesNotExist()
        }

    @Test
    fun `each display mode sends its choice`() =
        runComposeUiTest {
            val sent = Sent<LibraryCardsEvent>()
            mint { LibraryCardsScreen(loaded, sent.send, {}, animate = false) }
            for (name in listOf("Grid", "Compact grid", "List", "Detailed list")) tap(name)
            assertSent(
                listOf(LibraryDisplayMode.Grid, LibraryDisplayMode.CompactGrid, LibraryDisplayMode.List, LibraryDisplayMode.DetailedList)
                    .map { LibraryCardsEvent.SetDisplayMode(it) },
                sent.all,
            )
        }

    @Test
    fun `the mode in force is marked`() =
        runComposeUiTest {
            mint { LibraryCardsScreen(loaded.copy(displayMode = LibraryDisplayMode.List), {}, {}, animate = false) }
            word("List").assertIsSelected()
        }

    @Test
    fun `a grid offers its density and a list does not`() =
        runComposeUiTest {
            mint { LibraryCardsScreen(loaded, {}, {}, animate = false) }
            word("Grid density").assertExists()
        }

    @Test
    fun `a list hides the density`() =
        runComposeUiTest {
            mint { LibraryCardsScreen(loaded.copy(displayMode = LibraryDisplayMode.DetailedList), {}, {}, animate = false) }
            word("Grid density").assertDoesNotExist()
            word("Small").assertDoesNotExist()
        }

    @Test
    fun `each density sends its choice`() =
        runComposeUiTest {
            val sent = Sent<LibraryCardsEvent>()
            mint { LibraryCardsScreen(loaded, sent.send, {}, animate = false) }
            for (name in listOf("Small", "Medium", "Large")) tap(name)
            assertSent(LibraryGridDensity.entries.map { LibraryCardsEvent.SetDensity(it) }, sent.all)
        }

    @Test
    fun `each readout sends its choice`() =
        runComposeUiTest {
            val sent = Sent<LibraryCardsEvent>()
            mint { LibraryCardsScreen(loaded, sent.send, {}, animate = false) }
            // The first Off is the readout, the second the rail.
            wordAt("Off", 0).performScrollToAndClick()
            for (name in listOf("Percent read", "Percent left", "Chapters read", "Chapters left")) tap(name)
            assertSent(LibraryProgressReadout.entries.map { LibraryCardsEvent.SetReadout(it) }, sent.all)
        }

    @Test
    fun `the progress style appears only with a readout`() =
        runComposeUiTest {
            mint { LibraryCardsScreen(loaded, {}, {}, animate = false) }
            word("Progress style").assertDoesNotExist()
        }

    @Test
    fun `a readout shows the style and each style sends its choice`() =
        runComposeUiTest {
            val sent = Sent<LibraryCardsEvent>()
            mint { LibraryCardsScreen(loaded.copy(progressReadout = LibraryProgressReadout.PercentRead), sent.send, {}, animate = false) }
            tap("Bottom bar")
            tap("Circular badge")
            assertSent(CardProgressStyle.entries.map { LibraryCardsEvent.SetProgressStyle(it) }, sent.all)
        }

    @Test
    fun `each rail style and off send their choice`() =
        runComposeUiTest {
            val sent = Sent<LibraryCardsEvent>()
            mint { LibraryCardsScreen(loaded, sent.send, {}, animate = false) }
            tap("Cards")
            tap("Covers")
            tap("Compact")
            wordAt("Off", 1).performScrollToAndClick()
            assertSent(ContinueRailStyle.entries.map { LibraryCardsEvent.SetRail(it) } + LibraryCardsEvent.SetRail(null), sent.all)
        }

    @Test
    fun `the rail note follows the style`() =
        runComposeUiTest {
            mint { LibraryCardsScreen(loaded.copy(continueRail = ContinueRailStyle.Covers), {}, {}, animate = false) }
            word("Large covers with progress along the foot.").assertExists()
        }

    @Test
    fun `an off rail says no row`() =
        runComposeUiTest {
            mint { LibraryCardsScreen(loaded.copy(continueRail = null), {}, {}, animate = false) }
            word("No row of unfinished titles above your Library.").assertExists()
        }

    @Test
    fun `the saving switches send their flips`() =
        runComposeUiTest {
            val sent = Sent<LibraryCardsEvent>()
            mint { LibraryCardsScreen(loaded, sent.send, {}, animate = false) }
            tap("Open downloaded when offline")
            tap("Warn about duplicates when adding")
            assertSent(
                listOf(LibraryCardsEvent.SetOpenDownloadedWhenOffline(false), LibraryCardsEvent.SetWarnOnDuplicateAdd(false)),
                sent.all,
            )
        }

    @Test
    fun `upscaling shows only where offered`() =
        runComposeUiTest {
            mint { LibraryCardsScreen(loaded, {}, {}, animate = false) }
            word("AI upscaling").assertDoesNotExist()
        }

    @Test
    fun `the upscale switch sends its flip`() =
        runComposeUiTest {
            val sent = Sent<LibraryCardsEvent>()
            mint { LibraryCardsScreen(loaded.copy(offersUpscale = true), sent.send, {}, animate = false) }
            tap("Upscale covers")
            assertSent(listOf<LibraryCardsEvent>(LibraryCardsEvent.SetUpscaleCovers(true)), sent.all)
        }

    @Test
    fun `there is no browse grid size`() =
        runComposeUiTest {
            mint { LibraryCardsScreen(loaded, {}, {}, animate = false) }
            word("Grid size").assertDoesNotExist()
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            mint { LibraryCardsScreen(loaded, {}, { backs++ }, animate = false) }
            tapBack()
            assertEquals(1, backs)
        }
}

@OptIn(ExperimentalTestApi::class)
private fun androidx.compose.ui.test.SemanticsNodeInteraction.performScrollToAndClick() {
    performScrollTo().performClick()
}
