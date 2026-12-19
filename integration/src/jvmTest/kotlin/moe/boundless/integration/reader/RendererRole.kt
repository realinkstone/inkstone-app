package moe.boundless.integration.reader

import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.reader.novel.ProseDocument
import moe.boundless.feature.reader.ComicChapter
import moe.boundless.feature.reader.NovelText
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderPhase
import moe.boundless.feature.reader.ReaderUiState

/*
 * What a renderer says to the holder, as a test plays it: the comic and novel renderers report geometry and decoded pages and
 * never a share of the chapter, so these send the same events with numbers a test chooses.
 */

/** The comic body on screen. */
internal val ReaderUiState.comic: ComicChapter get() = (body as ReaderBody.Comic).book.chapters.first()

/** The novel text on screen. */
internal val ReaderUiState.novel: NovelText get() = (body as ReaderBody.Novel).text

/** The pictures of the comic chapter on screen. */
internal val ReaderUiState.pageRefs: List<ImageRef> get() = comic.pages

/** Waits for a comic chapter to be on screen and returns the state. */
internal suspend fun ReaderScreen.awaitComic(what: String = "a comic chapter"): ReaderUiState =
    await(what) {
        it.phase == ReaderPhase.Ready &&
            it.body is ReaderBody.Comic
    }

/** Waits for the comic chapter [chapterId] to be on screen. */
internal suspend fun ReaderScreen.awaitComicChapter(chapterId: String): ReaderUiState =
    await("the comic chapter $chapterId") {
        it.chapter?.id == chapterId &&
            (it.body as? ReaderBody.Comic)
                ?.book
                ?.chapters
                ?.firstOrNull()
                ?.chapterId == chapterId
    }

/** Waits for a novel chapter to be on screen and returns the state. */
internal suspend fun ReaderScreen.awaitNovel(what: String = "a novel chapter"): ReaderUiState =
    await(what) {
        it.phase == ReaderPhase.Ready &&
            it.body is ReaderBody.Novel
    }

/** The view is in front: the reading clock runs. */
internal fun ReaderScreen.started() = send(ReaderEvent.ScreenStarted)

/** A strip renderer reports its extent and offset, with the last page decoded or not. */
internal fun ReaderScreen.strip(
    offset: Double,
    extent: Double,
    decoded: Boolean = true,
    page: Int = 0,
    chapterId: String = state.chapter?.id.orEmpty(),
) = send(
    ReaderEvent.ComicViewport(
        chapterId,
        page = page,
        cell = 0,
        cellCount = 0,
        extent = extent,
        offset = offset,
        lastPageDecoded = decoded,
    ),
)

/** A paged renderer reports it is on [cell] of [cellCount]. */
internal fun ReaderScreen.paged(
    cell: Int,
    cellCount: Int,
    decoded: Boolean = false,
    chapterId: String = state.chapter?.id.orEmpty(),
) = send(ReaderEvent.ComicViewport(chapterId, page = cell, cell = cell, cellCount = cellCount, lastPageDecoded = decoded))

/** A page of the chapter on screen decoded. */
internal fun ReaderScreen.decoded(
    page: Int,
    chapterId: String = state.chapter?.id.orEmpty(),
) = send(ReaderEvent.PageDecoded(chapterId, page, aspect = 0.7))

/** A scrolling novel renderer reports the place [fraction] of the characters stands for. */
internal fun ReaderScreen.scrolled(
    fraction: Double,
    extent: Double = 10_000.0,
) {
    val anchor = ProseDocument(state.novel.paragraphs).anchorAt(fraction)
    send(ReaderEvent.NovelViewport(anchor.paragraph, anchor.offset, fraction, -1, 0, extent, fraction * extent))
}

/** The view placed the landing the text carries. */
internal fun ReaderScreen.landed() {
    state.novel.landing?.let { send(ReaderEvent.LandingHandled(it.id)) }
}
