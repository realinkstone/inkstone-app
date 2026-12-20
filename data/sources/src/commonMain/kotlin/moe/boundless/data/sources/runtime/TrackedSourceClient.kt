package moe.boundless.data.sources.runtime

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterDates
import moe.boundless.core.model.SearchTag
import moe.boundless.core.model.SortOption
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.core.model.VideoStream

/**
 * Tells the runtime when a call is running, so it never closes an engine in the middle of a screen's request. [begin]
 * runs before a call and [end] after it, whichever way it ended, even when the caller was cancelled.
 */
internal class TrackedSourceClient(
    private val inner: SourceClient,
    private val begin: suspend () -> Unit,
    private val end: suspend () -> Unit,
) : SourceClient by inner {
    override suspend fun search(query: SourceSearchQuery): Outcome<SourceSearchPage> = tracked { inner.search(query) }

    override suspend fun searchTags(): Outcome<List<SearchTag>> = tracked { inner.searchTags() }

    override suspend fun sortOptions(): Outcome<List<SortOption>> = tracked { inner.sortOptions() }

    override suspend fun similarTo(
        manga: SourceManga,
        feed: String,
        limit: Int,
    ): Outcome<List<SourceManga>> = tracked { inner.similarTo(manga, feed, limit) }

    override suspend fun details(mangaId: String): Outcome<SourceManga> = tracked { inner.details(mangaId) }

    override suspend fun cachedDetails(mangaId: String): SourceManga? = inner.cachedDetails(mangaId)

    override suspend fun cachedChapters(mangaId: String): List<SourceChapter>? = inner.cachedChapters(mangaId)

    override suspend fun chapters(mangaId: String): Outcome<List<SourceChapter>> = tracked { inner.chapters(mangaId) }

    override suspend fun chapterDates(mangaId: String): Outcome<ChapterDates?> = tracked { inner.chapterDates(mangaId) }

    override suspend fun chapterPages(
        mangaId: String,
        chapterId: String,
        bypassCache: Boolean,
    ): Outcome<ChapterContent> = tracked { inner.chapterPages(mangaId, chapterId, bypassCache) }

    private suspend fun <T> tracked(block: suspend () -> T): T {
        begin()
        try {
            return block()
        } finally {
            withContext(NonCancellable) { end() }
        }
    }

    override suspend fun videos(
        mangaId: String,
        chapterId: String,
    ): Outcome<List<VideoStream>> = tracked { inner.videos(mangaId, chapterId) }

    override suspend fun openEmbed(pending: VideoStream): Outcome<List<VideoStream>> = tracked { inner.openEmbed(pending) }
}
