package moe.boundless.feature.library.background

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import moe.boundless.core.common.getOrNull
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.design.ArtworkSource
import moe.boundless.core.model.library.LibraryOrder
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.core.model.library.LibraryVisibility
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.library.LibraryPages
import kotlin.time.Duration.Companion.seconds

private const val CANDIDATES = 24
private val TICK_QUIET = 1.seconds

/**
 * Picks the cover the background artwork shows (the Flutter background artwork): the title the source names, among the titles
 * the content rules allow. A title the rules blur or hide is never used, nor is one rated Mature or Restricted, so the background
 * is something the reader would see without a tap. It follows the library and the rules: a title read or saved, or a rule
 * changed, picks again.
 */
internal class LibraryArtwork(
    private val pages: LibraryPages,
    private val access: ContentAccess,
) {
    /** The cover for [source] now, and again after every change that can move it. Null while no title qualifies. */
    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    fun observe(source: ArtworkSource): Flow<ImageRef?> =
        // The first pick is at once; a burst of writes (a reader saves its place) picks once after it.
        combine(pages.changes.debounce(TICK_QUIET).onStart { emit(Unit) }, access.rules) { _, rules -> rules }
            .mapLatest { rules -> pick(source, rules) }
            .distinctUntilChanged()

    private suspend fun pick(
        source: ArtworkSource,
        rules: ContentRules,
    ): ImageRef? {
        val visibility = LibraryVisibility { allowed(it, rules) }
        val key =
            when (source) {
                ArtworkSource.LastRead -> LibrarySortKey.LastRead
                ArtworkSource.LastAdded -> LibrarySortKey.DateAdded
                ArtworkSource.LastUpdated -> LibrarySortKey.LatestUpdated
            }
        val query = LibraryQuery(order = LibraryOrder.By(key, descending = true))
        val rows =
            pages
                .page(query, after = null, limit = CANDIDATES, visibility = visibility)
                .getOrNull()
                ?.rows
                .orEmpty()
        return rows.firstNotNullOfOrNull { row -> row.takeIf { source != ArtworkSource.LastRead || it.lastReadAtEpochMillis > 0 }?.cover() }
    }

    private fun allowed(
        row: LibraryRow,
        rules: ContentRules,
    ): Boolean =
        row.contentRating != ContentRating.Mature &&
            row.contentRating != ContentRating.Restricted &&
            rules.actionFor(row.series, source = null, declared = row.contentRating, genres = row.genres) == ContentAction.Show

    private fun LibraryRow.cover(): ImageRef? =
        coverUrl
            ?.takeIf {
                it.isNotBlank()
            }?.let { ImageRef(url = it, sourceId = series.sourceId, headers = coverHeaders) }
}
