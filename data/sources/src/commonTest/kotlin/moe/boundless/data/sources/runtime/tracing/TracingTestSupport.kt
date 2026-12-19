package moe.boundless.data.sources.runtime.tracing

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterDates
import moe.boundless.core.model.SearchTag
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceFeed
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.core.tracing.TraceSpan
import moe.boundless.core.tracing.Tracer
import moe.boundless.data.sources.runtime.SourceClient
import moe.boundless.data.sources.runtime.sourceManga

/**
 * A tracer that writes `begin name` and `end name` into [events]. `RecordingTracer` of `data/testing` is not on this
 * module's classpath, because that module depends on this one.
 */
internal class RecordingTracer : Tracer {
    val events = mutableListOf<String>()

    override fun begin(name: String): TraceSpan {
        events += "begin $name"
        return TraceSpan { events += "end $name" }
    }
}

/**
 * A client whose answers a test sets. [onCall] runs first in every method, so a test can note that work happened inside the
 * span, hold the call open on a gate or make it throw. [calls] records each method with its arguments.
 */
internal class ScriptedSourceClient(
    private val events: MutableList<String>,
    override val sourceId: String = "scripted",
    override val feeds: List<SourceFeed> = listOf(SourceFeed("recent", "Recent")),
) : SourceClient {
    val calls = mutableListOf<String>()
    var onCall: suspend (String) -> Unit = { events += "work $it" }

    var searchResult: Outcome<SourceSearchPage> = Outcome.Success(SourceSearchPage(listOf(sourceManga("m1")), "next"))
    var tagsResult: Outcome<List<SearchTag>> = Outcome.Success(listOf(SearchTag("action", "Action")))
    var detailsResult: Outcome<SourceManga> = Outcome.Success(sourceManga("m1"))
    var chaptersResult: Outcome<List<SourceChapter>> = Outcome.Success(listOf(SourceChapter("c1", "One", 1.0, null, null, null)))
    var datesResult: Outcome<ChapterDates?> = Outcome.Success(ChapterDates(mapOf("c1" to 5L), done = true))
    var pagesResult: Outcome<ChapterContent> = Outcome.Success(ChapterContent(listOf("https://cdn.example/1.jpg"), null, null))
    var similarResult: Outcome<List<SourceManga>> = Outcome.Success(listOf(sourceManga("s1")))

    override suspend fun search(query: SourceSearchQuery): Outcome<SourceSearchPage> {
        calls += "search ${query.title}"
        onCall("search")
        return searchResult
    }

    override suspend fun searchTags(): Outcome<List<SearchTag>> {
        calls += "searchTags"
        onCall("searchTags")
        return tagsResult
    }

    override suspend fun similarTo(
        manga: SourceManga,
        feed: String,
        limit: Int,
    ): Outcome<List<SourceManga>> {
        calls += "similarTo ${manga.mangaId} $feed $limit"
        onCall("similarTo")
        return similarResult
    }

    override suspend fun details(mangaId: String): Outcome<SourceManga> {
        calls += "details $mangaId"
        onCall("details")
        return detailsResult
    }

    override suspend fun chapters(mangaId: String): Outcome<List<SourceChapter>> {
        calls += "chapters $mangaId"
        onCall("chapters")
        return chaptersResult
    }

    override suspend fun chapterDates(mangaId: String): Outcome<ChapterDates?> {
        calls += "chapterDates $mangaId"
        onCall("chapterDates")
        return datesResult
    }

    override suspend fun chapterPages(
        mangaId: String,
        chapterId: String,
        bypassCache: Boolean,
    ): Outcome<ChapterContent> {
        calls += "chapterPages $mangaId $chapterId $bypassCache"
        onCall("chapterPages")
        return pagesResult
    }
}
