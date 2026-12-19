package moe.boundless.data.library.pages

import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.STALL_GRACE_MILLIS
import moe.boundless.core.model.library.LibraryFilters
import moe.boundless.core.model.library.LibraryOrder
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.data.library.pages.PagesFixture.Companion.title
import kotlin.test.Test
import kotlin.test.assertEquals

/** A tracker's word on a saved title reaches its card and the status filter alike, as its series page shows it. */
class TrackerStatusPagesTest {
    private val day = 24L * 60 * 60 * 1000
    private val latest = 1_000_000L

    private suspend fun PagesEnv.shown(vararg picked: MangaStatus): Map<String, MangaStatus> {
        val query =
            LibraryQuery(
                order = LibraryOrder.By(LibrarySortKey.Title, descending = false),
                filters = LibraryFilters(statuses = picked.toSet()),
            )
        return allPages(query, size = 10).flatMap { it.rows }.associate { it.series.mangaId to it.mangaStatus }
    }

    private fun PagesEnv.saveTitles() {
        PagesFixture
            .of(
                // The source says ongoing, a tracker says hiatus long after the newest chapter: the card says hiatus.
                title(1, status = "Ongoing", latest = latest, trackerStatus = MangaStatus.Hiatus, trackerAt = latest + 90 * day),
                // A chapter came out after the tracker's answer: the title resumed, so the source's word stands.
                title(2, status = "Ongoing", latest = latest, trackerStatus = MangaStatus.Hiatus, trackerAt = latest - 90 * day),
                // A chapter within the grace before the answer: the tracker is behind.
                title(
                    3,
                    status = "Ongoing",
                    latest = latest,
                    trackerStatus = MangaStatus.Hiatus,
                    trackerAt = latest + STALL_GRACE_MILLIS - 1,
                ),
                // No tracker answer: the source's word, as before.
                title(4, status = "Ongoing", latest = latest),
                // A source that says completed keeps its word whatever a tracker says.
                title(5, status = "Completed", latest = latest, trackerStatus = MangaStatus.Hiatus, trackerAt = latest + 90 * day),
                // A source that says nothing takes the tracker's word.
                title(6, status = null, latest = latest, trackerStatus = MangaStatus.Completed, trackerAt = latest + 90 * day),
            ).save(database)
    }

    @Test
    fun `the card shows the tracker word where the series page would`() =
        runTest {
            withPages {
                saveTitles()

                assertEquals(
                    mapOf(
                        "m1" to MangaStatus.Hiatus,
                        "m2" to MangaStatus.Ongoing,
                        "m3" to MangaStatus.Ongoing,
                        "m4" to MangaStatus.Ongoing,
                        "m5" to MangaStatus.Completed,
                        "m6" to MangaStatus.Completed,
                    ),
                    shown(),
                )
            }
        }

    @Test
    fun `the status filter finds a title under the word its card shows`() =
        runTest {
            withPages {
                saveTitles()

                assertEquals(setOf("m1"), shown(MangaStatus.Hiatus).keys)
                assertEquals(setOf("m2", "m3", "m4"), shown(MangaStatus.Ongoing).keys)
                assertEquals(setOf("m5", "m6"), shown(MangaStatus.Completed).keys)
                assertEquals(emptySet(), shown(MangaStatus.Unknown).keys)
            }
        }
}
