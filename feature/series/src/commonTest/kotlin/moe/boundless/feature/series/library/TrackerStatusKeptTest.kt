package moe.boundless.feature.series.library

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.library.TrackerStatuses
import moe.boundless.data.metadata.MetadataRepository
import moe.boundless.data.metadata.SeriesMetadata
import moe.boundless.data.testing.testManga
import moe.boundless.feature.series.MANGA_ID
import moe.boundless.feature.series.SERIES
import moe.boundless.feature.series.SeriesEvent
import moe.boundless.feature.series.runSeriesTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private fun record(status: String?) =
    SeriesMetadata(
        id = 1,
        title = "A Series",
        nativeTitle = null,
        alternateTitles = emptyList(),
        type = "Manhwa",
        status = status,
        originalLanguage = null,
        contentRating = null,
        synopsis = null,
        startDate = null,
        endDate = null,
        totalChapters = null,
        totalVolumes = null,
        licensedInEnglish = null,
        publishers = emptyList(),
        tags = emptyList(),
        scores = emptyList(),
        popularityRank = null,
        authors = emptyList(),
        artists = emptyList(),
        links = emptyList(),
        url = null,
    )

private class AnsweringMetadata(
    private val status: String?,
    private val known: Boolean = true,
) : MetadataRepository {
    override suspend fun forSeries(
        titles: List<String>,
        novel: Boolean,
    ): Outcome<SeriesMetadata?> = Outcome.Success(if (known) record(status) else null)
}

private class RecordingStatuses : TrackerStatuses {
    val notes = mutableListOf<Pair<SeriesRef, MangaStatus>>()
    val times = mutableListOf<Long>()

    override suspend fun note(
        series: SeriesRef,
        status: MangaStatus,
        answeredAtEpochMillis: Long,
    ): Outcome<Boolean> {
        notes += series to status
        times += answeredAtEpochMillis
        return Outcome.Success(true)
    }
}

/** What a tracker says on the series page reaches the saved title's row, so its Library card says the same. */
class TrackerStatusKeptTest {
    private val series: SeriesRef = SERIES
    private val ongoing = testManga(mangaId = MANGA_ID, title = "A Series", status = "Ongoing")

    private val statuses = RecordingStatuses()

    @Test
    fun `a tracker answer is handed to the library with the time it came`() =
        runSeriesTest(details = ongoing, metadata = AnsweringMetadata("On Hiatus"), trackerStatuses = statuses) {
            assertEquals(MangaStatus.Hiatus, state.header?.status)
            assertEquals(listOf(series to MangaStatus.Hiatus), statuses.notes)
            assertTrue(statuses.times.single() > 0L)
        }

    @Test
    fun `saving the title after the answer keeps the word with it`() =
        runSeriesTest(details = ongoing, metadata = AnsweringMetadata("On Hiatus"), trackerStatuses = statuses) {
            send(SeriesEvent.ToggleLibrary)
            settle()

            assertEquals(true, state.library.inLibrary)
            assertEquals(listOf(series to MangaStatus.Hiatus, series to MangaStatus.Hiatus), statuses.notes)
            assertEquals(statuses.times.first(), statuses.times.last())
        }

    @Test
    fun `a database that knows the title but gives no status clears the last word`() =
        runSeriesTest(details = ongoing, metadata = AnsweringMetadata("Releasing"), trackerStatuses = statuses) {
            send(SeriesEvent.ToggleLibrary)
            settle()

            assertEquals(MangaStatus.Ongoing, state.header?.status)
            assertEquals(true, state.library.inLibrary)
            assertEquals(listOf(series to MangaStatus.Unknown), statuses.notes)
        }

    @Test
    fun `a database that does not know the title leaves the last word`() =
        runSeriesTest(details = ongoing, metadata = AnsweringMetadata("Hiatus", known = false), trackerStatuses = statuses) {
            send(SeriesEvent.ToggleLibrary)
            settle()

            assertEquals(MangaStatus.Ongoing, state.header?.status)
            assertEquals(emptyList(), statuses.notes)
        }
}
