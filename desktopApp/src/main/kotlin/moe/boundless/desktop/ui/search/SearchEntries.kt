package moe.boundless.desktop.ui.search

import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.library.NewLibraryEntry
import moe.boundless.core.model.search.SearchContentKind
import moe.boundless.desktop.ui.browse.rawText
import moe.boundless.feature.search.SearchResultCard

/** What a result becomes when the menu of its cover saves it to the library. */
internal object SearchEntries {
    /** The kind of title a saved one is: a source that has both says nothing, so the Type option the reader searched with decides. */
    fun libraryMedium(
        source: SourceMedium,
        kind: SearchContentKind,
    ): SourceMedium =
        when {
            source != SourceMedium.Both -> source
            kind == SearchContentKind.Novels -> SourceMedium.Novel
            else -> SourceMedium.Comics
        }

    /** The record a result saves to the library: what the card knows, with no chapter total so the first real count is a quiet baseline. */
    fun toNewEntry(
        card: SearchResultCard,
        source: InstalledSource,
        kind: SearchContentKind,
    ): NewLibraryEntry {
        val rawStatus = card.status.rawText()
        return NewLibraryEntry(
            series = SeriesRef(source.id, card.mangaId),
            sourceLabel = source.name,
            title = card.title,
            subtitle = rawStatus,
            coverUrl = card.cover?.url?.takeIf { it.isNotBlank() },
            imageHeaders = card.cover?.headers,
            contentRating = card.rating,
            status = rawStatus,
            medium = libraryMedium(source.medium, kind),
            knownChapterCount = null,
        )
    }
}
