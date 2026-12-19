package moe.boundless.feature.browse

import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.NewLibraryEntry
import moe.boundless.data.testing.testManga
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The grid size and the In Library mark of the Library cards settings, as the screen publishes them. */
class SourceBrowseMarksTest {
    @Test
    fun `a fresh install has the grid at its usual size and the mark on`() =
        runBrowseTest(pages = listOf(listOf(testManga("a")))) {
            assertEquals(1.0f, state.marks.gridScale)
            assertTrue(state.marks.showInLibrary)
            assertFalse(state.marks.isInLibrary(SOURCE_ID, "a", null))
        }

    @Test
    fun `the grid size follows the setting`() =
        runBrowseTest(pages = listOf(listOf(testManga("a")))) {
            libraryPreferences.update { it.copy(browseGridScale = 1.3f) }
            settle()

            assertEquals(1.3f, state.marks.gridScale)
        }

    @Test
    fun `a title the reader saves is marked at once`() =
        runBrowseTest(pages = listOf(listOf(testManga("a"), testManga("b")))) {
            library.add(NewLibraryEntry(series = SeriesRef(SOURCE_ID, "a"), sourceLabel = "Source", title = "A"))
            settle()

            assertTrue(state.marks.isInLibrary(SOURCE_ID, "a", null))
            assertFalse(state.marks.isInLibrary(SOURCE_ID, "b", null))
        }

    @Test
    fun `turning the badge off removes the mark`() =
        runBrowseTest(pages = listOf(listOf(testManga("a")))) {
            library.add(NewLibraryEntry(series = SeriesRef(SOURCE_ID, "a"), sourceLabel = "Source", title = "A"))
            libraryPreferences.update { it.copy(badges = it.badges.copy(inLibrary = false)) }
            settle()

            assertFalse(state.marks.isInLibrary(SOURCE_ID, "a", null))
        }
}
