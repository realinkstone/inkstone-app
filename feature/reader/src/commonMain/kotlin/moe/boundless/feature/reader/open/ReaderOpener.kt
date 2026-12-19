package moe.boundless.feature.reader.open

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.reader.ReaderChapterList
import moe.boundless.core.model.reader.ReaderChapterOptions
import moe.boundless.core.model.security.TitleSafety
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.content.current
import moe.boundless.data.library.LibraryRepository
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.library.ReadingHistory
import moe.boundless.data.sources.runtime.SourceClient
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.feature.reader.platform.DownloadedPages
import moe.boundless.feature.reader.platform.NoDownloadedPages
import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.feature.reader.rules.ReaderOpening
import moe.boundless.feature.reader.rules.StartPosition
import kotlin.time.Duration.Companion.seconds

/** What opening a chapter found. */
internal sealed interface OpenResult {
    /** The title, its chapter list and where to start are known. [index] is the chapter's place in `list.chapters`. */
    data class Ready(
        val source: InstalledSource,
        val client: SourceClient,
        val details: SourceManga,
        val kind: ReaderKind,
        val list: ReaderChapterList,
        val index: Int,
        val start: StartPosition,
        /** How the title ranks for Source Safety, which the incognito rule is decided from. */
        val safety: TitleSafety = TitleSafety.Safe,
    ) : OpenResult

    /** The source is not installed, is switched off, or is closed by the restricted content lock. */
    data object SourceUnavailable : OpenResult

    /** The content rules hide the title. */
    data object Blocked : OpenResult

    /** The chapter is not in the source's list and cannot be matched by number. */
    data object ChapterMissing : OpenResult

    /** The source, the title or the chapter list could not be fetched. */
    data class Failed(
        val error: AppError,
    ) : OpenResult
}

/**
 * The one route into the reader (design section 7): every entry hands a [ChapterRef] and this checks the source, asks the
 * content rules, fetches the title and its chapter list, builds the reader's list and finds where the chapter starts. It is
 * the defense in depth behind the gate each entry already runs: a deep link, a stale History row or a second device can open a
 * chapter whose title the rules now hide.
 */
internal class ReaderOpener(
    private val installed: InstalledSourceRepository,
    private val content: ContentAccess,
    private val runtime: SourceRuntime,
    private val readMarks: ReadMarks,
    private val history: ReadingHistory,
    private val downloads: DownloadedPages = NoDownloadedPages,
    private val library: LibraryRepository? = null,
) {
    suspend fun open(
        chapter: ChapterRef,
        options: ReaderChapterOptions,
        hidesScanlator: (String) -> Boolean = { false },
    ): OpenResult {
        val source = installed.get(chapter.series.sourceId)
        val rules = content.current()
        if (source == null || !source.enabled || rules.isSourceLocked(source)) return OpenResult.SourceUnavailable
        val client =
            when (val loaded = runtime.clientFor(source.id)) {
                is Outcome.Success -> loaded.value
                is Outcome.Failure -> return OpenResult.Failed(loaded.error)
            }
        // A chapter saved on this device does not wait for a source that is slow or not answering: past SAVED_WAIT it opens from what is saved.
        val savedHere = downloads.contentOf(chapter) != null
        val (details, chapters) =
            if (savedHere) {
                withTimeoutOrNull(SAVED_WAIT) { live(client, chapter) } ?: (TOO_SLOW to TOO_SLOW)
            } else {
                live(client, chapter)
            }
        val title: SourceManga
        val live: List<SourceChapter>
        if (details is Outcome.Success && chapters is Outcome.Success) {
            title = details.value
            live = chapters.value
        } else {
            // The source cannot be reached: a chapter saved on the device still opens, with the chapters saved of its title.
            val saved =
                savedOnly(chapter, source, client)
                    ?: return OpenResult.Failed(((details as? Outcome.Failure) ?: chapters as Outcome.Failure).error)
            title = saved.first
            live = saved.second
            // Neither the library nor the cache knows this title's rating or genres: a rule that needs them cannot be judged, so it fails closed.
            if (title.contentRating == null && title.tags.isEmpty() && rules.needsTitleFacts()) return OpenResult.Blocked
        }
        // Every chapter open of the app comes through here, so this is where the reading window and the keywords hold.
        if (!rules.readingHoursOpen ||
            rules.actionFor(chapter.series, source, title.contentRating, title.tags) == ContentAction.Hide
        ) {
            return OpenResult.Blocked
        }
        val raw = ReaderOpening.indexOf(live, chapter.chapterId) ?: return OpenResult.ChapterMissing
        val requestedId = live[raw].id
        val read = readMarks.observe(chapter.series).first().readChapterIds
        val list = ReaderChapterList.of(live, requestedId, options, isRead = { it in read }, hidesScanlator = hidesScanlator)
        val position = history.positionOf(ChapterRef(chapter.series, requestedId))
        return OpenResult.Ready(
            source = source,
            client = client,
            details = title,
            kind = ReaderOpening.kindOf(title.medium, source.medium),
            list = list,
            index = list.startIndex,
            start = ReaderOpening.landing(position, markedRead = requestedId in read),
            safety = rules.safetyOf(chapter.series, title.contentRating, source, title.tags),
        )
    }

    // The source's answer for the title and its chapters, asked together.
    private suspend fun live(
        client: SourceClient,
        chapter: ChapterRef,
    ): Pair<Outcome<SourceManga>, Outcome<List<SourceChapter>>> =
        coroutineScope {
            val d = async { client.details(chapter.series.mangaId) }
            val c = async { client.chapters(chapter.series.mangaId) }
            d.await() to c.await()
        }

    // The title and chapters rebuilt from the downloads, or null when this chapter is not saved.
    private suspend fun savedOnly(
        chapter: ChapterRef,
        source: InstalledSource,
        client: SourceClient,
    ): Pair<SourceManga, List<SourceChapter>>? {
        val content = downloads.contentOf(chapter) ?: return null
        val saved = downloads.savedTitle(chapter.series) ?: return null
        // The library's copy of the title first, then what the source kept: both carry the rating and genres the content rules read.
        val held = library?.get(chapter.series)
        val kept = if (held == null) client.cachedDetails(chapter.series.mangaId) else null
        val manga =
            SourceManga(
                mangaId = chapter.series.mangaId,
                title = held?.title ?: saved.title,
                image = null,
                headers = null,
                summary = null,
                tags = held?.genres ?: kept?.tags.orEmpty(),
                chapterCount = saved.chapters.size,
                completed = false,
                publisher = null,
                status = null,
                contentRating = held?.contentRating ?: kept?.contentRating,
                medium =
                    if (content.text != null) {
                        SourceMedium.Novel
                    } else {
                        (held?.medium ?: kept?.medium ?: source.medium).takeIf { it != SourceMedium.Both }
                    },
                author = null,
                communityRating = null,
                volumesId = null,
            )
        return manga to saved.chapters
    }

    // Whether the rules restrict by a title's rating or genres, which a title the device knows nothing of cannot be judged by.
    private fun ContentRules.needsTitleFacts() =
        parental.blockedKeywords.isNotEmpty() ||
            settings.unknownAction == ContentAction.Hide ||
            settings.matureAction == ContentAction.Hide

    private companion object {
        /** How long a chapter saved on this device waits for its source before it opens from what is saved. */
        val SAVED_WAIT = 6.seconds

        val TOO_SLOW = Outcome.Failure(AppError.Network("The source did not answer in time."))
    }
}
