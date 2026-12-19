package moe.boundless.feature.library.screen

import moe.boundless.core.model.SeriesRef
import moe.boundless.feature.library.LibrarySelection

/**
 * The picking half of selection mode (design section 5.1). A selection is a set of the keys of cards that are loaded, so it never
 * names a title the list does not hold. While a bulk action runs the selection bar is disabled: nothing is picked or flipped, and
 * only leaving selection mode is still allowed. Runs on the holder's lane.
 */
internal class LibrarySelector(
    private val model: LibraryModel,
    private val onChanged: () -> Unit,
) {
    /**
     * A long press, a Command click, or a tap in selection mode: picks the title, or unpicks it if it is picked. [enter] is true
     * for the long press, which may start selection mode; a tap ([enter] false) outside selection mode is not a pick.
     */
    fun pick(
        key: String,
        enter: Boolean,
    ) {
        val current = model.selection
        if (model.bulk != null || model.cards.none { it.key == key } || (!enter && !current.active)) return
        val keys = if (key in current.keys) current.keys - key else current.keys + key
        model.selection = LibrarySelection(active = true, keys = keys)
        onChanged()
    }

    /** Picks the cards loaded so far, not the whole filtered list: the list pages (design section 18). */
    fun selectAll() {
        if (model.bulk != null) return
        model.selection = LibrarySelection(active = true, keys = model.cards.mapTo(HashSet()) { it.key })
        onChanged()
    }

    /** Picks the loaded cards that are not picked and unpicks the others. */
    fun invert() {
        if (model.bulk != null) return
        val picked = model.selection.keys
        model.selection = LibrarySelection(active = true, keys = model.cards.map { it.key }.filterTo(HashSet()) { it !in picked })
        onChanged()
    }

    /** Leaves selection mode. */
    fun clear() {
        model.selection = LibrarySelection()
        onChanged()
    }

    /** The picked titles in list order, and selection mode is left; empty, and nothing changes, while a bulk action runs. */
    fun take(): List<SeriesRef> {
        val series = model.cards.filter { it.key in model.selection.keys }.map { it.series }
        if (model.bulk != null || series.isEmpty()) return emptyList()
        model.selection = LibrarySelection()
        return series
    }
}
