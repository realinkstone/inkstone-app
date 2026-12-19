package moe.boundless.ui.app.search

import moe.boundless.core.model.search.SearchContentKind
import moe.boundless.feature.search.SearchResultCard

/**
 * Saving a result to the library, or taking it out, from the menu of its cover, without opening its page. The host owns the write and
 * the notice that answers it; the In Library mark on the cover follows the library by itself.
 */
public interface SearchLibraryActions {
    /** Saves [card] of the source [sourceId]. [kind] is the Type option the reader searched with, which decides for a source with both. */
    public fun add(
        sourceId: String,
        card: SearchResultCard,
        kind: SearchContentKind,
    )

    /** Takes [card] of the source [sourceId] out of the library. Its read marks and history stay. */
    public fun remove(
        sourceId: String,
        card: SearchResultCard,
    )
}
