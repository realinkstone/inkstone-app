package moe.boundless.data.library.backup.history

import moe.boundless.core.model.SeriesRef

/**
 * The count of a walk over the titles of a file that each list chapters (read marks, imported numbers): what was new, what was
 * already here, what could not be read, and the saved titles that need their maintained columns refreshed.
 */
internal class GroupTally {
    var added: Int = 0
        private set
    var unchanged: Int = 0
        private set
    var unreadable: Int = 0
        private set
    val changed: MutableSet<SeriesRef> = HashSet()

    /**
     * Visits the [items] of [series]. A title with an empty half is unreadable with all of its items. [store] says whether an
     * item was new (a merge writes it, a preview only plans it); [readable] filters an item that cannot be stored.
     */
    fun <T> visit(
        series: SeriesRef,
        items: List<T>,
        ticker: BackupTicker,
        readable: (T) -> Boolean,
        store: (T) -> Boolean,
    ) {
        if (series.sourceId.isEmpty() || series.mangaId.isEmpty()) {
            unreadable += items.size
            return
        }
        var any = false
        for (item in items) {
            ticker.step()
            when {
                !readable(item) -> {
                    unreadable++
                }

                store(item) -> {
                    added++
                    any = true
                }

                else -> {
                    unchanged++
                }
            }
        }
        if (any) changed += series
    }
}

/**
 * What a preview plans for one kind of chapter list, without writing: an item is new when it is neither stored nor planned
 * already, so a title listed twice behaves as the merge does. The stored items of a title are read once, when its first item
 * arrives, and only one title's stored items are held at a time.
 */
internal class PlannedItems<T>(
    private val stored: (SeriesRef) -> Set<T>,
) {
    private var current: SeriesRef? = null
    private var present: Set<T> = emptySet()
    private val planned = HashMap<SeriesRef, MutableSet<T>>()

    /** True when [item] of [series] is new. */
    fun isNew(
        series: SeriesRef,
        item: T,
    ): Boolean {
        if (series != current) {
            current = series
            present = stored(series)
        }
        if (item in present) return false
        return planned.getOrPut(series) { HashSet() }.add(item)
    }
}
