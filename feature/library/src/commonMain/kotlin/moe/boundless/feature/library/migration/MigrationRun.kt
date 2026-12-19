package moe.boundless.feature.library.migration

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.migration.MigrationMatching
import moe.boundless.core.model.migration.MigrationOptions
import moe.boundless.core.model.migration.MigrationStatus
import moe.boundless.core.model.migration.MigrationSummary
import moe.boundless.core.model.migration.OldTitleData
import moe.boundless.core.model.migration.TitleCarryResult
import moe.boundless.core.model.migration.TitleMove
import moe.boundless.core.preferences.CustomCovers
import moe.boundless.data.library.LibraryMigration
import moe.boundless.data.sources.runtime.SourceClient
import moe.boundless.data.sources.runtime.SourceRuntime
import kotlin.time.Duration.Companion.seconds

/** The best match for one title and how sure it is. */
internal class Match(
    val manga: SourceManga?,
    val score: Double,
    val deepQuery: String?,
    val failed: Boolean,
)

/**
 * The work of one migration (the Flutter `SourceMigrationController`): searches the target source for each title, classifies the
 * best result, and moves the titles the reader kept. Pure of state: the view model owns what is shown. Three searches run at once
 * and no more, because several sources rate limit or challenge a burst from one session, and this is background work.
 */
internal class MigrationRun(
    private val runtime: SourceRuntime,
    private val migration: LibraryMigration,
    private val targetId: String,
    private val targetName: String,
    private val targetMedium: SourceMedium?,
    private val options: MigrationOptions,
    private val covers: CustomCovers? = null,
) {
    private var client: SourceClient? = null

    /** The client of the target source, or the reason it could not be opened. */
    suspend fun open(): String? =
        when (val opened = runtime.clientFor(targetId)) {
            is Outcome.Success -> {
                client = opened.value
                null
            }

            is Outcome.Failure -> {
                opened.error.message
            }
        }

    /**
     * Searches for every row of [rows] a batch at a time, calling [onMatch] as each is classified, until [isStopped]. A row not
     * reached is left untouched, not classified as not found.
     */
    suspend fun search(
        rows: List<LibraryRow>,
        isStopped: () -> Boolean,
        onMatch: (LibraryRow, Match) -> Unit,
    ) {
        val target = checkNotNull(client)
        var index = 0
        while (index < rows.size && !isStopped()) {
            val batch = rows.subList(index, minOf(index + CONCURRENCY, rows.size))
            coroutineScope { batch.map { row -> async { onMatch(row, resolve(row, target, isStopped)) } }.awaitAll() }
            index += batch.size
        }
    }

    private suspend fun resolve(
        row: LibraryRow,
        target: SourceClient,
        isStopped: () -> Boolean,
    ): Match {
        var best: SourceManga? = null
        var bestScore = 0.0
        var bestQuery: String? = null

        fun consider(
            results: List<SourceManga>,
            query: String?,
        ) {
            for (result in results) {
                val score = MigrationMatching.titleSimilarity(row.title, result.title)
                if (score > bestScore) {
                    bestScore = score
                    best = result
                    bestQuery = query
                }
            }
        }
        return try {
            when (val first = target.search(SourceSearchQuery(title = row.title, medium = row.medium))) {
                is Outcome.Success -> consider(first.value.results, null)
                is Outcome.Failure -> return Match(null, 0.0, null, failed = true)
            }
            if (options.deepSearch && bestScore < MigrationMatching.REVIEW_THRESHOLD) {
                for (query in MigrationMatching.deepSearchQueries(row.title, MAX_DEEP_QUERIES + 1).drop(1)) {
                    if (isStopped()) break
                    val retry = target.search(SourceSearchQuery(title = query, medium = row.medium))
                    if (retry is Outcome.Success) consider(retry.value.results, query)
                    if (bestScore >= MigrationMatching.REVIEW_THRESHOLD) break
                }
            }
            Match(best, bestScore, if (best == null) null else bestQuery, failed = false)
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") _: Exception,
        ) {
            Match(null, 0.0, null, failed = true)
        }
    }

    /** What moving [row] to [match] needs read first, in batches of [CONCURRENCY]: the old data and the new chapter list. */
    suspend fun prepare(
        row: LibraryRow,
        match: SourceManga,
    ): Prepared {
        if (!options.carryReadProgress && !options.carryHistory && !options.carryTrackerLinks) return Prepared(null, null)
        val oldChapters = oldChapters(row.series)
        val data = (migration.gather(row.series, oldChapters) as? Outcome.Success)?.value ?: return Prepared(null, null)
        val chapters =
            if (data.needsNewChapters(options)) {
                withTimeoutOrNull(NEW_CHAPTERS_TIMEOUT) { (checkNotNull(client).chapters(match.mangaId) as? Outcome.Success)?.value }
            } else {
                null
            }
        return Prepared(data, chapters)
    }

    /** Moves [row] to [match] and carries its data over. A title that is no longer saved counts for nothing. */
    suspend fun move(
        row: LibraryRow,
        match: SourceManga,
        prepared: Prepared,
        summary: MigrationSummary,
    ): MigrationSummary {
        val move =
            TitleMove(
                old = row.series,
                target = SeriesRef(targetId, match.mangaId),
                targetLabel = targetName,
                title = match.title,
                coverUrl = match.image,
                imageHeaders = match.headers,
                genres = match.tags,
                contentRating = match.contentRating,
                status = match.status,
                medium = match.medium ?: targetMedium,
                knownChapterCount = match.chapterCount ?: prepared.chapters?.size,
            )
        val moved = (migration.move(move) as? Outcome.Success)?.value ?: return summary
        if (!moved) return summary
        // The cover the reader picked needs nothing from the new source, so it goes with the title whatever else is carried.
        if (options.carryCustomCover) covers?.carry(row.series, move.target)
        val data = prepared.data ?: return summary.plus(TitleCarryResult())
        val result = migration.carry(move, data, prepared.chapters, options)
        return summary.plus(
            (result as? Outcome.Success)?.value ?: TitleCarryResult(progressSkipped = true),
        )
    }

    // The old source may be gone, in which case its list cannot be fetched and the history rows and imported numbers have to do.
    private suspend fun oldChapters(series: SeriesRef): List<SourceChapter> {
        val old = (runtime.clientFor(series.sourceId) as? Outcome.Success)?.value ?: return emptyList()
        return withTimeoutOrNull(OLD_CHAPTERS_TIMEOUT) { (old.chapters(series.mangaId) as? Outcome.Success)?.value }.orEmpty()
    }

    /** The old title's data and the new chapter list, read before the row moves. */
    class Prepared(
        val data: OldTitleData?,
        val chapters: List<SourceChapter>?,
    )

    companion object {
        const val CONCURRENCY = 3
        private const val MAX_DEEP_QUERIES = 6
        private val NEW_CHAPTERS_TIMEOUT = 30.seconds
        private val OLD_CHAPTERS_TIMEOUT = 20.seconds

        /** The status of a classified result. */
        fun statusOf(match: Match): MigrationStatus =
            if (match.manga == null ||
                match.failed
            ) {
                MigrationStatus.NotFound
            } else {
                MigrationMatching.statusOf(match.score)
            }
    }
}
