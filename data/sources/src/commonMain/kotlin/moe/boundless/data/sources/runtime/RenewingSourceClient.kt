package moe.boundless.data.sources.runtime

import moe.boundless.core.common.AppError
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
 * The client a screen keeps for as long as it is open. The engine under it can be closed meanwhile, when the source is
 * updated or has a setting changed, or when the runtime needs room for another source, and a screen such as the reader
 * holds its client for a whole reading session. So each call first asks whether the engine is [closed], and when it is the
 * call goes to the client [renewed] hands over (a fresh engine, or the failure of loading it: `NotFound` once the source
 * was removed). A call that met the closing in the instant between that question and the engine is asked once more the same way.
 *
 * What the client reads from the device ([cachedDetails], [cachedChapters]) never touches the engine and passes straight
 * through.
 */
internal class RenewingSourceClient(
    private val inner: SourceClient,
    private val closed: () -> Boolean,
    private val renewed: suspend () -> Outcome<SourceClient>,
) : SourceClient by inner {
    override suspend fun search(query: SourceSearchQuery): Outcome<SourceSearchPage> = call { it.search(query) }

    override suspend fun searchTags(): Outcome<List<SearchTag>> = call { it.searchTags() }

    override suspend fun sortOptions(): Outcome<List<SortOption>> = call { it.sortOptions() }

    override suspend fun similarTo(
        manga: SourceManga,
        feed: String,
        limit: Int,
    ): Outcome<List<SourceManga>> = call { it.similarTo(manga, feed, limit) }

    override suspend fun details(mangaId: String): Outcome<SourceManga> = call { it.details(mangaId) }

    override suspend fun chapters(mangaId: String): Outcome<List<SourceChapter>> = call { it.chapters(mangaId) }

    override suspend fun chapterDates(mangaId: String): Outcome<ChapterDates?> = call { it.chapterDates(mangaId) }

    override suspend fun chapterPages(
        mangaId: String,
        chapterId: String,
        bypassCache: Boolean,
    ): Outcome<ChapterContent> = call { it.chapterPages(mangaId, chapterId, bypassCache) }

    private suspend fun <T> call(block: suspend (SourceClient) -> Outcome<T>): Outcome<T> {
        if (closed()) return onRenewed(block)
        val answer = block(inner)
        if (answer is Outcome.Failure && answer.error is AppError.NotFound && closed()) return onRenewed(block)
        return answer
    }

    private suspend fun <T> onRenewed(block: suspend (SourceClient) -> Outcome<T>): Outcome<T> =
        when (val next = renewed()) {
            is Outcome.Success -> block(next.value)
            is Outcome.Failure -> next
        }

    override suspend fun videos(
        mangaId: String,
        chapterId: String,
    ): Outcome<List<VideoStream>> = call { it.videos(mangaId, chapterId) }

    override suspend fun openEmbed(pending: VideoStream): Outcome<List<VideoStream>> = call { it.openEmbed(pending) }
}
