package moe.boundless.data.sources.runtime

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.model.SourceSearchQuery

/**
 * Titles from one source that share another title's genres. A nicety, so it never fails: whatever goes wrong is logged as
 * a warning and the answer is an empty list, and a screen simply shows no row. The steps are the design document's
 * "Similar titles".
 */
internal class SimilarTitles(
    private val sourceId: String,
    private val tags: DeclaredTags,
    private val errorLog: ErrorLog,
    private val search: suspend (SourceSearchQuery) -> Outcome<SourceSearchPage>,
) {
    suspend fun find(
        manga: SourceManga,
        feed: String,
        limit: Int,
    ): List<SourceManga> {
        if (manga.tags.isEmpty()) return emptyList()
        return try {
            lookup(manga, feed, limit)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            warn(failure.message ?: "unknown error")
            emptyList()
        }
    }

    private suspend fun lookup(
        manga: SourceManga,
        feed: String,
        limit: Int,
    ): List<SourceManga> {
        val ids = resolveTagIds(manga.tags, tags.get())
        val pages = mutableListOf<SourceSearchPage>()
        for (outcome in searchEach(feed, ids)) {
            when (outcome) {
                is Outcome.Failure -> {
                    warn(outcome.error.message)
                    return emptyList()
                }

                is Outcome.Success -> {
                    pages += outcome.value
                }
            }
        }
        return rank(manga, pages, limit)
    }

    /** One plain search with no ids, else one search per id, side by side. Never one search that ANDs the ids. */
    private suspend fun searchEach(
        feed: String,
        ids: List<String>,
    ): List<Outcome<SourceSearchPage>> {
        if (ids.isEmpty()) return listOf(search(SourceSearchQuery(feed = feed)))
        return coroutineScope {
            ids.map { id -> async { search(SourceSearchQuery(feed = feed, includedTagIds = listOf(id))) } }.awaitAll()
        }
    }

    /**
     * Merges the pages in order without [manga] itself, a later duplicate replacing an earlier one in the earlier place,
     * then keeps the titles that share a genre and puts the closest first. The sort is stable, so ties keep merge order.
     */
    private fun rank(
        manga: SourceManga,
        pages: List<SourceSearchPage>,
        limit: Int,
    ): List<SourceManga> {
        val wanted = manga.tags.map { it.lowercase() }.toSet()
        val byId = LinkedHashMap<String, SourceManga>()
        for (page in pages) {
            for (candidate in page.results) {
                if (candidate.mangaId != manga.mangaId) byId[candidate.mangaId] = candidate
            }
        }
        return byId.values
            .map { it to overlap(it, wanted) }
            .filter { (_, shared) -> shared > 0 }
            .sortedByDescending { (_, shared) -> shared }
            .take(limit.coerceAtLeast(0))
            .map { (candidate, _) -> candidate }
    }

    /** How many of a candidate's own tags are in [wanted], ignoring case: more shared genres is a closer match. */
    private fun overlap(
        candidate: SourceManga,
        wanted: Set<String>,
    ): Int = candidate.tags.count { it.lowercase() in wanted }

    private fun warn(message: String) {
        errorLog.record("Extension \"$sourceId\".similarTo failed: $message", LogLevel.Warning, source = sourceId)
    }
}
