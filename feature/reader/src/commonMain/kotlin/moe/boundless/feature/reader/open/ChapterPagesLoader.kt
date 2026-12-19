package moe.boundless.feature.reader.open

import moe.boundless.core.common.Breadcrumbs
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterRef
import moe.boundless.data.sources.runtime.SourceClient
import moe.boundless.feature.reader.platform.DownloadedPages

/**
 * The one way the reader asks for a chapter's pages or text: a completed download first, then the source's client (which owns
 * the content cache, the rate lane and the challenge). The first open, a step, a reload and the lookahead all come through it, so
 * a downloaded chapter reads offline from every entry.
 */
internal object ChapterPagesLoader {
    suspend fun load(
        client: SourceClient,
        downloads: DownloadedPages,
        chapter: ChapterRef,
        bypassCache: Boolean = false,
    ): Outcome<ChapterContent> {
        Breadcrumbs.note(
            "Reader opens a chapter: source ${chapter.series.sourceId}, title ${chapter.series.mangaId}, chapter ${chapter.chapterId}",
        )
        val saved = downloads.contentOf(chapter)
        if (saved != null) return Outcome.Success(saved)
        return client.chapterPages(chapter.series.mangaId, chapter.chapterId, bypassCache)
    }
}
