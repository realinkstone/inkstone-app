package moe.boundless.ui.app.search

import androidx.compose.foundation.lazy.grid.LazyGridState

/**
 * The place in the results of the searches shown lately, kept for as long as this object lives, so a tab that is left and opened
 * again finds the results where the reader left them. One place for each query, the newest [MAX_PLACES] of them. Main thread only.
 */
public class SearchGrids {
    private val grids = LinkedHashMap<String, LazyGridState>()

    /** The grid of the search for [query], made on first use. Asking for it makes it the newest. */
    public fun grid(query: String): LazyGridState {
        val known = grids.remove(query) ?: LazyGridState()
        grids[query] = known
        while (grids.size > MAX_PLACES) grids.remove(grids.keys.first())
        return known
    }

    /** How many places are kept. */
    public val size: Int get() = grids.size

    private companion object {
        const val MAX_PLACES = 8
    }
}
