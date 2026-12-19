@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.search

import kotlinx.coroutines.ExperimentalCoroutinesApi
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.NewLibraryEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The grid size and the In Library mark of the Library cards settings, as the Search tab publishes them. */
class SearchViewModelMarksTest {
    @Test
    fun `a fresh install has the grid at its usual size and the mark on`() =
        runSearchTab {
            assertEquals(1.0f, state.marks.gridScale)
            assertTrue(state.marks.showInLibrary)
        }

    @Test
    fun `the grid size follows the setting`() =
        runSearchTab {
            libraryPreferences.update { it.copy(browseGridScale = 0.8f) }
            settle()

            assertEquals(0.8f, state.marks.gridScale)
        }

    @Test
    fun `a saved title is marked and an unsaved one is not`() =
        runSearchTab {
            library.add(NewLibraryEntry(series = SeriesRef("a", "1"), sourceLabel = "A", title = "One"))
            settle()

            assertTrue(state.marks.isInLibrary("a", "1", null))
            assertFalse(state.marks.isInLibrary("a", "2", null))
        }
}
