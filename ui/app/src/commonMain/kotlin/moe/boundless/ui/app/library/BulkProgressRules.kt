package moe.boundless.ui.app.library

import moe.boundless.feature.library.LibraryBulkProgress

/** The thin strip under the top bar while a bulk action runs. */
internal object BulkProgressRules {
    /**
     * How full the strip is, 0 to 1: done of total. Null when the total is not known, which shows the indeterminate strip. A
     * done count past the total, which a late echo could give, still reads full.
     */
    fun fractionOf(bulk: LibraryBulkProgress): Float? {
        if (bulk.total <= 0) return null
        return (bulk.done.toFloat() / bulk.total).coerceIn(0f, 1f)
    }
}
