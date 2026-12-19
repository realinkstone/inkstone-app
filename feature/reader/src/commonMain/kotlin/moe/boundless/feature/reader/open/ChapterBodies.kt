package moe.boundless.feature.reader.open

import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.parseLockedChapterCountdown
import moe.boundless.core.model.reader.novel.NovelMark
import moe.boundless.core.model.reader.novel.ProseText
import moe.boundless.feature.reader.ComicBook
import moe.boundless.feature.reader.ComicChapter
import moe.boundless.feature.reader.NovelText
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderLanding
import moe.boundless.feature.reader.rules.ReaderKind

/** Turns what a source answered for a chapter into what the reader shows. Pure. */
internal object ChapterBodies {
    /**
     * The body for [content]. A chapter with no pages that carries a lock countdown in its name is [ReaderBody.Locked] with the
     * moment it unlocks, computed once here so a rebuild never starts the countdown over. An empty chapter without one is
     * [ReaderBody.Empty]. A comic with pages is [ReaderBody.Comic]; a novel with text is [ReaderBody.Novel].
     */
    fun of(
        kind: ReaderKind,
        sourceId: String,
        chapter: SourceChapter,
        label: String,
        content: ChapterContent,
        nowEpochMillis: Long,
        landing: ReaderLanding?,
        endsSeries: Boolean,
        nextLabel: String?,
        firstLineIndent: Boolean,
        marks: List<NovelMark> = emptyList(),
        previousLabel: String? = null,
    ): ReaderBody =
        when (kind) {
            ReaderKind.Comic -> comic(sourceId, chapter, label, content, nowEpochMillis, landing, endsSeries, nextLabel)
            ReaderKind.Novel -> novel(chapter, label, content, nowEpochMillis, landing, firstLineIndent, marks, nextLabel, previousLabel)
        }

    private fun comic(
        sourceId: String,
        chapter: SourceChapter,
        label: String,
        content: ChapterContent,
        now: Long,
        landing: ReaderLanding?,
        endsSeries: Boolean,
        nextLabel: String?,
    ): ReaderBody {
        if (content.pages.isEmpty()) return emptyOrLocked(chapter, now)
        // One headers map shared by every page of the chapter: a state holds hundreds of references and each must stay small.
        val headers = content.headers
        val pages =
            content.pages.map { url ->
                content.pageRecipes[url].let { recipe ->
                    ImageRef(
                        url = url,
                        sourceId = sourceId,
                        headers = content.pageHeaders[url]?.let { own -> headers.orEmpty() + own } ?: headers,
                        scrambled =
                            content.scrambled || recipe != null,
                        recipe = recipe,
                    )
                }
            }
        val comic = ComicChapter(chapter.id, label, chapter.number, pages, endsSeries, nextLabel)
        return ReaderBody.Comic(ComicBook(listOf(comic), landing))
    }

    private fun novel(
        chapter: SourceChapter,
        label: String,
        content: ChapterContent,
        now: Long,
        landing: ReaderLanding?,
        firstLineIndent: Boolean,
        marks: List<NovelMark>,
        nextLabel: String?,
        previousLabel: String?,
    ): ReaderBody {
        val shown = novelParagraphs(content.text.orEmpty(), label, firstLineIndent)
        if (shown.isEmpty()) return emptyOrLocked(chapter, now)
        return ReaderBody.Novel(NovelText(chapter.id, label, shown, landing, marks, nextLabel = nextLabel, previousLabel = previousLabel))
    }

    /** The paragraphs a novel chapter lays out for [text], indented the way a printed book is when [firstLineIndent] is on. */
    fun novelParagraphs(
        text: String,
        label: String,
        firstLineIndent: Boolean,
    ): List<String> {
        val paragraphs = ProseText.paragraphs(text)
        return if (firstLineIndent) ProseText.indentParagraphs(paragraphs, label) else paragraphs
    }

    private fun emptyOrLocked(
        chapter: SourceChapter,
        now: Long,
    ): ReaderBody {
        val countdown = parseLockedChapterCountdown(chapter.name) ?: return ReaderBody.Empty
        return ReaderBody.Locked(now + countdown.inWholeMilliseconds)
    }
}
