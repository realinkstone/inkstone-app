package moe.boundless.data.sources.runtime

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterDates
import moe.boundless.core.model.SearchTag
import moe.boundless.core.model.SortOption
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceFeed
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.core.model.VideoStream

/**
 * Everything a screen asks of one source: browse, search, details, chapters and pages. Installed JavaScript sources and,
 * later, local files both implement it, so a reader never needs to know which one it is talking to.
 *
 * Every call returns an [Outcome]. A source's own failure is [moe.boundless.core.common.AppError.Source], a call that
 * outlasted its budget is [moe.boundless.core.common.AppError.Network], a result the app cannot read is
 * [moe.boundless.core.common.AppError.Parse], and a source that was removed meanwhile is
 * [moe.boundless.core.common.AppError.NotFound]. (A client the runtime handed out survives its engine being closed, by an update,
 * a changed setting or eviction: its next call loads the source again.) A host the source may not reach is
 * [moe.boundless.core.common.AppError.Blocked] and an unsolved security check is
 * [moe.boundless.core.common.AppError.Challenge] **when the source lets the host's rejection reach the call unchanged**;
 * a source that catches it and throws its own error is reported as `Source`, and so is a `challenge` rejection whose
 * origin is not on the source's allowed hosts, so the origin of a `Challenge` is always safe to act on. Cancelling the
 * caller stops waiting; it does not stop the script.
 */
public interface SourceClient {
    /** The id of the installed source this client talks to. */
    public val sourceId: String

    /** The browse sections the source declared. Empty means one implicit feed and no picker. */
    public val feeds: List<SourceFeed>

    /** One page of a feed or a search, with the cursor of the next page. */
    public suspend fun search(query: SourceSearchQuery): Outcome<SourceSearchPage>

    /**
     * The genres and categories the source lists in its own filter, from `getSearchTags()`: pass the chosen [SearchTag.id]s
     * back in [SourceSearchQuery.includedTagIds]. Success with an empty list when the source declares none. The engine
     * remembers a good answer for its life, and a failed call is not remembered, so the next ask tries again. The default
     * declares none, for a source that is not a script.
     */
    public suspend fun searchTags(): Outcome<List<SearchTag>> = Outcome.Success(emptyList())

    /**
     * The orders the source offers, from `getSortOptions()`: pass the chosen [SortOption.id] back in [SourceSearchQuery.sortId].
     * Success with an empty list when the source offers none. Remembered like [searchTags].
     */
    public suspend fun sortOptions(): Outcome<List<SortOption>> = Outcome.Success(emptyList())

    /**
     * Titles from this source that share [manga]'s genres, best match first, without [manga] itself. A nicety: any
     * failure is logged as a warning and comes back as an empty success, so a screen can simply not show the row. The
     * algorithm is in the design document, "Similar titles".
     */
    public suspend fun similarTo(
        manga: SourceManga,
        feed: String = SourceSearchQuery.DEFAULT_FEED,
        limit: Int = DEFAULT_SIMILAR_LIMIT,
    ): Outcome<List<SourceManga>>

    /** The details of one title. */
    public suspend fun details(mangaId: String): Outcome<SourceManga>

    /** A title's chapters in the order the source gave them. */
    public suspend fun chapters(mangaId: String): Outcome<List<SourceChapter>>

    /** The details this device kept from the last answer of the source, or null when there are none. Never asks the source. */
    public suspend fun cachedDetails(mangaId: String): SourceManga? = null

    /** The chapter list this device kept from the last answer of the source, or null when there is none. Never asks the source. */
    public suspend fun cachedChapters(mangaId: String): List<SourceChapter>? = null

    /** Release times a source fills in after [chapters], a batch per call. Success(null) when the source has none. */
    public suspend fun chapterDates(mangaId: String): Outcome<ChapterDates?>

    /**
     * The pages of a chapter. Served from the content cache when it has a copy, refreshing a stale one in the
     * background; [bypassCache] always asks the source.
     */
    public suspend fun chapterPages(
        mangaId: String,
        chapterId: String,
        bypassCache: Boolean = false,
    ): Outcome<ChapterContent>

    public companion object {
        /** How many similar titles [similarTo] returns unless asked otherwise. */
        public const val DEFAULT_SIMILAR_LIMIT: Int = 12
    }

    /**
     * The streams of one episode from `getVideos`, best first as the source orders them. A source that is not a video source
     * answers with a failure.
     *
     * The call is the viewer's (they pressed play), so a security check the source meets may open the browser for them on the
     * first attempt, whatever Open the Browser for Me says. A stream on a host whose check was solved carries that check's
     * `Cookie` and `User-Agent` in its headers (see `docs/design/video-security-checks.md`). [chapters] is the viewer's only
     * when called inside `withContext(ViewerInitiated)`.
     */
    public suspend fun videos(
        mangaId: String,
        chapterId: String,
    ): Outcome<List<VideoStream>> = Outcome.Failure(AppError.InvalidInput("This source has no video."))

    /**
     * Opens a pending stream, one of [videos] with type `embed` (see [VideoStream.isPendingEmbed]): [VideoStream.url] is a player
     * page the app has no resolver for. The known resolvers are tried first, then a hidden web view opens the page and waits for the
     * media file it asks for. The answer is one to three playable streams with the pending stream's label, server, subtitles and skip
     * spans, and the headers the media needs. Never called by [videos]: only a stream the viewer chose, or one the player's fallback
     * reached, is opened.
     *
     * The call is the viewer's, so a security check may open the browser. A failure is [moe.boundless.player.core.common.AppError.Source]
     * with a plain sentence (no stream in time, no stream, blocked, this device cannot open it), `Challenge` when the page showed a
     * check the viewer can finish, or `Blocked` when the page's host is off the source's list. Cancelling the caller stops the web
     * view. A stream that is not pending is `InvalidInput`.
     */
    public suspend fun openEmbed(pending: VideoStream): Outcome<List<VideoStream>> =
        Outcome.Failure(AppError.InvalidInput("This source has no video."))
}
