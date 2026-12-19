package moe.boundless.feature.series

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import moe.boundless.core.model.library.ChapterStars
import moe.boundless.core.preferences.ChapterBookmarks
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The stars the reader keeps, in memory. */
internal class FakeChapterBookmarks(
    initial: ChapterStars = ChapterStars(),
) : ChapterBookmarks {
    val current = MutableStateFlow(initial)
    override val stars: Flow<ChapterStars> = current

    override suspend fun update(change: (ChapterStars) -> ChapterStars) {
        current.value = change(current.value)
    }
}

/** The star column of the chapter list and the event that fills it. */
class SeriesViewModelStarsTest {
    @Test
    fun `a chapter with a star shows it and the others do not`() =
        runSeriesTest(chapters = chaptersOf(4)) {
            bookmarks.update { it.setStarred(SERIES, listOf("c2", "c4"), true, now = 5) }
            settle()

            val rows = state.chapters.rows.associateBy { it.id }

            assertTrue(rows.getValue("c2").isStarred)
            assertTrue(rows.getValue("c4").isStarred)
            assertFalse(rows.getValue("c1").isStarred)
            assertFalse(rows.getValue("c3").isStarred)
        }

    @Test
    fun `starring a chapter writes it and unstarring takes it off`() =
        runSeriesTest(chapters = chaptersOf(3)) {
            send(SeriesEvent.SetChapterStarred("c2", starred = true))

            assertEquals(setOf("c2"), bookmarks.current.value.starredIn(SERIES))
            assertTrue(
                state.chapters.rows
                    .first { it.id == "c2" }
                    .isStarred,
            )

            send(SeriesEvent.SetChapterStarred("c2", starred = false))

            assertEquals(emptySet(), bookmarks.current.value.starredIn(SERIES))
            assertFalse(
                state.chapters.rows
                    .first { it.id == "c2" }
                    .isStarred,
            )
        }

    @Test
    fun `a chapter the list does not hold cannot be starred`() =
        runSeriesTest(chapters = chaptersOf(2)) {
            send(SeriesEvent.SetChapterStarred("nowhere", starred = true))

            assertEquals(emptySet(), bookmarks.current.value.starredIn(SERIES))
        }

    @Test
    fun `the stars of another title are not shown`() =
        runSeriesTest(chapters = chaptersOf(2)) {
            bookmarks.update {
                it.setStarred(
                    moe.boundless.core.model
                        .SeriesRef("other", "x"),
                    listOf("c1"),
                    true,
                    now = 1,
                )
            }
            settle()

            assertTrue(state.chapters.rows.none { it.isStarred })
        }
}
