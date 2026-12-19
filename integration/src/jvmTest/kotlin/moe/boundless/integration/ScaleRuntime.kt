package moe.boundless.integration

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterDates
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceFeed
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.data.sources.runtime.SourceClient
import moe.boundless.data.sources.runtime.SourceRuntime
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * A source runtime for the scale tests: no script and no engine, so ten thousand titles cost the update check and not
 * JavaScript. Every source answers every title with a chapter list whose length is the total [LibrarySeed] gave the title
 * (500 for a title read to the end, else 20 to 199) plus [extraChapters], with release times a day apart so the cadence
 * estimate has real work. Safe to call from any thread, which the check does four at a time.
 */
internal class ScaleRuntime : SourceRuntime {
    /** Chapters every title lists beyond the total it was seeded with. Zero is a library with nothing new. */
    @Volatile
    var extraChapters: Int = 0

    private val lists = ConcurrentHashMap<Int, List<SourceChapter>>()
    private val asks = AtomicInteger()

    /** How many chapter lists were asked for. */
    val asked: Int get() = asks.get()

    override suspend fun clientFor(sourceId: String): Outcome<SourceClient> = Outcome.Success(ScaleClient(sourceId))

    override fun isLoaded(sourceId: String): Boolean = true

    override suspend fun invalidate(sourceId: String) = Unit

    private fun totalOf(mangaId: String): Int {
        val index = mangaId.removePrefix("m").toInt()
        return if (index % 100 < 10) 500 else 20 + index % 180
    }

    private fun listOfSize(size: Int): List<SourceChapter> =
        lists.getOrPut(size) {
            List(size) { number ->
                SourceChapter(
                    id = "c%03d".format(number + 1),
                    name = "Chapter ${number + 1}",
                    number = (number + 1).toDouble(),
                    timeEpochMillis = BASE_TIME + number * DAY,
                    scanlator = null,
                    volume = null,
                )
            }
        }

    private inner class ScaleClient(
        override val sourceId: String,
    ) : SourceClient {
        override val feeds: List<SourceFeed> = emptyList()

        override suspend fun search(query: SourceSearchQuery): Outcome<SourceSearchPage> =
            Outcome.Success(SourceSearchPage(emptyList(), null))

        override suspend fun similarTo(
            manga: SourceManga,
            feed: String,
            limit: Int,
        ): Outcome<List<SourceManga>> = Outcome.Success(emptyList())

        override suspend fun details(mangaId: String): Outcome<SourceManga> =
            Outcome.Failure(AppError.NotFound("The scale source has no details."))

        override suspend fun chapters(mangaId: String): Outcome<List<SourceChapter>> {
            asks.incrementAndGet()
            return Outcome.Success(listOfSize(totalOf(mangaId) + extraChapters))
        }

        override suspend fun chapterDates(mangaId: String): Outcome<ChapterDates?> = Outcome.Success(null)

        override suspend fun chapterPages(
            mangaId: String,
            chapterId: String,
            bypassCache: Boolean,
        ): Outcome<ChapterContent> = Outcome.Failure(AppError.NotFound("The scale source has no pages."))
    }

    private companion object {
        const val BASE_TIME = 1_690_000_000_000L
        const val DAY = 86_400_000L
    }
}
