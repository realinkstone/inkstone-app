package moe.boundless.ui.app.library

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.feature.library.ContinueCard
import moe.boundless.feature.library.LibraryCard

/** A card with the fields a test cares about; the rest is a plain saved title. */
internal fun libraryCard(
    key: String = "src:1",
    title: String = "Title",
    newChapters: Int = 0,
    unread: Int = 0,
    known: Int? = null,
    read: Int = 0,
    permille: Int? = null,
    pinned: Boolean = false,
    blurred: Boolean = false,
    status: MangaStatus = MangaStatus.Unknown,
    rating: ContentRating? = null,
): LibraryCard {
    val (source, manga) = key.split(":", limit = 2).let { it[0] to it.getOrElse(1) { "1" } }
    return LibraryCard(
        key = key,
        series = SeriesRef(source, manga),
        title = title,
        sourceLabel = "Source",
        cover = null,
        coverBlurred = blurred,
        status = status,
        rating = rating,
        newChapters = newChapters,
        unreadChapters = unread,
        knownChapters = known,
        readChapters = read,
        progressPermille = permille,
        pinned = pinned,
        medium = null,
    )
}

/** A card of the Continue rail. */
internal fun continueCard(
    key: String = "src:1",
    blurred: Boolean = false,
): ContinueCard =
    ContinueCard(
        key = key,
        series = SeriesRef("src", "1"),
        title = "Title",
        cover = null,
        coverBlurred = blurred,
        progressPermille = null,
    )
