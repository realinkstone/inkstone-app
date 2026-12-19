package moe.boundless.desktop.ui.series

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.feature.series.ChapterDownload
import moe.boundless.feature.series.ChapterListState
import moe.boundless.feature.series.ChapterRow
import moe.boundless.feature.series.ResumeAction
import moe.boundless.feature.series.SeriesHeader
import moe.boundless.feature.series.SeriesLibraryState
import moe.boundless.feature.series.SeriesPhase
import moe.boundless.feature.series.SeriesUiState

/** A title and its chapters as the state holder would hand them over, for the tests that draw the page from a fixture. */
internal object SeriesFixtures {
    const val NOW = 1_700_000_000_000L
    private const val DAY = 86_400_000L

    fun header(
        title: String = "The Demon King's Friend",
        blurred: Boolean = false,
        tags: List<String> = listOf("Action", "Fantasy", "Comedy", "Slice of life", "Isekai", "Drama", "Romance", "Harem"),
        synopsis: String? = "A quiet clerk finds the throne of a fallen kingdom in his attic. ".repeat(12),
    ): SeriesHeader =
        SeriesHeader(
            title = title,
            cover = null,
            coverBlurred = blurred,
            author = "A. Writer",
            synopsis = synopsis,
            tags = tags,
            status = MangaStatus.Ongoing,
            publisher = "Alpha Press",
            rating = ContentRating.Mature,
            communityRating = 8.3,
            sourceName = "Alpha Scans",
            medium = SourceMedium.Comics,
        )

    fun rows(count: Int = 12): List<ChapterRow> =
        List(count) { index ->
            val number = count - index
            ChapterRow(
                id = "c$number",
                title = "Chapter $number",
                numberText = "$number",
                timeEpochMillis = NOW - index * DAY,
                scanlator = if (number % 2 == 0) "Alpha Group" else null,
                volume = if (number <= 6) "1" else null,
                isRead = number <= 4,
                lockedCountdown = if (number == 12) "5h 3m" else null,
                isResume = number == 5,
                progressFraction = if (number == 5) 0.45 else 0.0,
                download =
                    when (number) {
                        3 -> ChapterDownload(DownloadStatus.Completed, 1f)
                        6 -> ChapterDownload(DownloadStatus.Downloading, 0.4f)
                        else -> null
                    },
            )
        }

    fun ready(
        rows: List<ChapterRow> = rows(),
        header: SeriesHeader = header(),
        inLibrary: Boolean = false,
        canDownload: Boolean = true,
    ): SeriesUiState =
        SeriesUiState(
            phase = SeriesPhase.Ready,
            header = header,
            chapters =
                ChapterListState(
                    rows = rows,
                    total = rows.size,
                    scanlators = listOf("Alpha Group", "Beta Group"),
                    hasDuplicates = true,
                ),
            canDownload = canDownload,
            downloadedCount = 1,
            resume = ResumeAction("c5", "Chapter 5", isContinue = true, progressFraction = 0.45),
            library = SeriesLibraryState(inLibrary = inLibrary),
        )
}
