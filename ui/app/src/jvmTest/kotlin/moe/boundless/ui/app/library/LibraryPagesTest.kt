package moe.boundless.ui.app.library

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.model.library.CategorySortMode
import moe.boundless.core.model.library.LibraryUpdateSettings
import moe.boundless.feature.library.CategoriesEvent
import moe.boundless.feature.library.CategoriesUiState
import moe.boundless.feature.library.CategoryRow
import moe.boundless.feature.library.LibraryUpdatesEvent
import moe.boundless.feature.library.LibraryUpdatesUiState
import moe.boundless.feature.library.duplicates.MergeDuplicatesPhase
import moe.boundless.feature.library.duplicates.MergeDuplicatesUiState
import moe.boundless.feature.library.migration.MigrationPhase
import moe.boundless.feature.library.migration.MigrationUiState
import moe.boundless.feature.library.missing.MissingSourcesPhase
import moe.boundless.feature.library.missing.MissingSourcesUiState
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.word
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Library's own pages, drawn by the shared Mint screens. */
@OptIn(ExperimentalTestApi::class)
class LibraryPagesTest {
    private val shelves =
        CategoriesUiState(
            isLoaded = true,
            categories =
                listOf(
                    CategoryRow("a", "Reading", 12, true, CategorySortMode.LibraryDefault, false, true),
                    CategoryRow("b", "Plan to read", 40, false, CategorySortMode.Title, true, false),
                ),
            uncategorizedCount = 3,
        )

    @Test
    fun `categories lists each shelf and Uncategorized with its count`() =
        runComposeUiTest {
            mint { CategoriesScreen(shelves, {}, {}, animate = false) }
            onNodeWithTag(CategoriesTags.SCREEN).assertIsDisplayed()
            word("Reading").assertExists()
            word("Plan to read").assertExists()
            onNodeWithTag(CategoriesTags.UNCATEGORIZED, useUnmergedTree = true).assertExists()
        }

    @Test
    fun `categories opens a shelf and moves it down`() =
        runComposeUiTest {
            val sent = Sent<CategoriesEvent>()
            mint { CategoriesScreen(shelves, sent.send, {}, animate = false) }
            onNodeWithTag(CategoriesTags.toggle("a")).performScrollTo().performClick()
            onNodeWithTag(CategoriesTags.moveDown("a")).performScrollTo().performClick()
            assertEquals(listOf<CategoriesEvent>(CategoriesEvent.Reorder(listOf("b", "a"))), sent.all)
        }

    @Test
    fun `categories asks before it deletes`() =
        runComposeUiTest {
            val sent = Sent<CategoriesEvent>()
            mint { CategoriesScreen(shelves, sent.send, {}, animate = false) }
            onNodeWithTag(CategoriesTags.toggle("b")).performScrollTo().performClick()
            onNodeWithTag(CategoriesTags.delete("b")).performScrollTo().performClick()
            assertEquals(emptyList(), sent.all)
            onNodeWithTag(CategoriesTags.DELETE_CONFIRM).performClick()
            assertEquals(listOf<CategoriesEvent>(CategoriesEvent.Delete("b")), sent.all)
        }

    @Test
    fun `library updates turns auto check on`() =
        runComposeUiTest {
            val sent = Sent<LibraryUpdatesEvent>()
            val state = LibraryUpdatesUiState(isLoaded = true, settings = LibraryUpdateSettings(autoCheckEnabled = false))
            mint { LibraryUpdatesScreen(state, true, sent.send, {}, {}, { "now" }, animate = false) }
            onNodeWithTag(LibraryUpdatesTags.AUTO).performScrollTo().performClick()
            assertEquals(listOf<LibraryUpdatesEvent>(LibraryUpdatesEvent.SetAutoCheck(true)), sent.all)
            word("No check has run on this device yet.").performScrollTo().assertExists()
        }

    @Test
    fun `library updates says when notifications are off`() =
        runComposeUiTest {
            val state = LibraryUpdatesUiState(isLoaded = true, settings = LibraryUpdateSettings(autoCheckEnabled = true))
            mint { LibraryUpdatesScreen(state, false, {}, {}, {}, { "now" }, animate = false) }
            onNodeWithTag(LibraryUpdatesTags.NOTICE).performScrollTo().assertIsDisplayed()
        }

    @Test
    fun `missing sources says nothing is missing when the list is empty`() =
        runComposeUiTest {
            val state = MissingSourcesUiState(phase = MissingSourcesPhase.Ready)
            mint { MissingSourcesScreen(state, {}, {}, {}, { _, _ -> }, animate = false) }
            onNodeWithTag(MissingSourcesTags.EMPTY).assertIsDisplayed()
        }

    @Test
    fun `merge duplicates says there are none when the list is empty`() =
        runComposeUiTest {
            val state = MergeDuplicatesUiState(phase = MergeDuplicatesPhase.Ready)
            mint { MergeDuplicatesScreen(state, {}, {}, animate = false) }
            onNodeWithTag(MergeDuplicatesTags.EMPTY).assertIsDisplayed()
        }

    @Test
    fun `migration shows its progress and the Found tab`() =
        runComposeUiTest {
            val state = MigrationUiState(targetName = "Source", phase = MigrationPhase.Finished)
            mint { MigrationScreen(state, {}, {}, animate = false) }
            onNodeWithTag(MigrationTags.PROGRESS).assertExists()
            onNodeWithTag(MigrationTags.tab("found")).assertIsDisplayed()
        }
}
