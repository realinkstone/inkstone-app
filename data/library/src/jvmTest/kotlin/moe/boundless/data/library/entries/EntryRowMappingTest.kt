package moe.boundless.data.library.entries

import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.data.testing.testNewEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * How a stored row reads back as a [moe.boundless.core.model.library.LibraryEntry] (design 7.1): three sentinels become null,
 * a rating and a medium are the lower case names the Flutter backup writes, and a bad cell never hides a title.
 */
class EntryRowMappingTest {
    private val a = SeriesRef("ext", "a")

    @Test
    fun `a title with no total no score and no dates reads those as null`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", known = null))

                val read = library.get(a)

                assertNull(read?.knownChapterCount)
                assertNull(read?.trackerScore)
                assertNull(read?.latestChapterAtEpochMillis)
                assertNull(read?.lastCheckedAtEpochMillis)
                assertEquals(-1L, row(a).knownChapterCount)
                assertEquals(-1.0, row(a).trackerScore)
                assertEquals(0L, row(a).latestChapterAtEpochMillis)
                assertEquals(0L, row(a).lastCheckedAtEpochMillis)
            }
        }

    @Test
    fun `a stored total score and dates read back as themselves`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", known = 0))
                sql("UPDATE libraryEntryEntity SET trackerScore = 8.5, latestChapterAtEpochMillis = 77, lastCheckedAtEpochMillis = 88")

                val read = library.get(a)

                assertEquals(0, read?.knownChapterCount)
                assertEquals(8.5, read?.trackerScore)
                assertEquals(77L, read?.latestChapterAtEpochMillis)
                assertEquals(88L, read?.lastCheckedAtEpochMillis)
            }
        }

    @Test
    fun `a score of zero is a score and not none`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a"))
                sql("UPDATE libraryEntryEntity SET trackerScore = 0")

                assertEquals(0.0, library.get(a)?.trackerScore)
            }
        }

    @Test
    fun `a rating and a medium round trip through their lower case text`() =
        runTest {
            withEnv {
                for ((index, rating) in ContentRating.entries.withIndex()) {
                    val medium = SourceMedium.entries[index % SourceMedium.entries.size]
                    val series = SeriesRef("ext", "m$index")
                    library.add(testNewEntry("m$index", rating = rating, medium = medium))

                    assertEquals(rating.name.lowercase(), row(series).contentRating)
                    assertEquals(medium.name.lowercase(), row(series).medium)
                    assertEquals(rating, library.get(series)?.contentRating)
                    assertEquals(medium, library.get(series)?.medium)
                }
            }
        }

    @Test
    fun `a title with no rating and no medium stores nothing for them`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", rating = null, medium = null))

                assertNull(row(a).contentRating)
                assertNull(row(a).medium)
                assertNull(library.get(a)?.contentRating)
                assertNull(library.get(a)?.medium)
            }
        }

    @Test
    fun `a row holding the text mature reads as Mature because the importer copies the backup text`() =
        runTest {
            withEnv {
                db.save(a, known = 5)
                sql("UPDATE libraryEntryEntity SET contentRating = 'mature', medium = 'novel'")

                assertEquals(ContentRating.Mature, library.get(a)?.contentRating)
                assertEquals(SourceMedium.Novel, library.get(a)?.medium)
            }
        }

    @Test
    fun `a rating written with capitals still reads`() =
        runTest {
            withEnv {
                db.save(a)
                sql("UPDATE libraryEntryEntity SET contentRating = 'Restricted', medium = 'Both'")

                assertEquals(ContentRating.Restricted, library.get(a)?.contentRating)
                assertEquals(SourceMedium.Both, library.get(a)?.medium)
            }
        }

    @Test
    fun `a rating or a medium this build does not know reads as null`() =
        runTest {
            withEnv {
                db.save(a)
                sql("UPDATE libraryEntryEntity SET contentRating = 'adults only', medium = 'audio'")

                assertNull(library.get(a)?.contentRating)
                assertNull(library.get(a)?.medium)
            }
        }

    @Test
    fun `the cover headers and the genres round trip`() =
        runTest {
            withEnv {
                val entry =
                    testNewEntry("a").copy(
                        imageHeaders = mapOf("Referer" to "https://example.com/", "User-Agent" to "x"),
                        genres = listOf("Action", "Drama \"quoted\""),
                        subtitle = "Ongoing",
                        status = "Ongoing",
                    )
                library.add(entry)

                val read = library.get(a)

                assertEquals(entry.imageHeaders, read?.imageHeaders)
                assertEquals(entry.genres, read?.genres)
                assertEquals("Ongoing", read?.subtitle)
                assertEquals("Ongoing", read?.status)
                assertEquals(entry.coverUrl, read?.coverUrl)
                assertEquals("ext", read?.sourceLabel)
            }
        }

    @Test
    fun `a title with no headers and no genres reads them as none and an empty list`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a"))

                assertNull(library.get(a)?.imageHeaders)
                assertEquals(emptyList(), library.get(a)?.genres)
                assertNull(row(a).imageHeadersJson)
            }
        }

    @Test
    fun `a malformed json cell never hides the title`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a"))
                sql("UPDATE libraryEntryEntity SET imageHeadersJson = '{not json', genresJson = '[1, 2'")

                val read = library.get(a)

                assertEquals("Title a", read?.title)
                assertNull(read?.imageHeaders)
                assertEquals(emptyList(), read?.genres)
            }
        }
}
