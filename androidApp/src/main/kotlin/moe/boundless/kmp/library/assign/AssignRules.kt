package moe.boundless.kmp.library.assign

import androidx.annotation.StringRes
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.state.ToggleableState
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.CategoryMembership
import moe.boundless.feature.library.AssignRow
import moe.boundless.feature.library.CategoryAssignUiState
import moe.boundless.kmp.R

/** The rules of the category assignment sheet. */
internal object AssignRules {
    /**
     * The tick a row shows. What the reader tapped (the row's target) wins over what is stored: true is ticked and false is not.
     * A row not tapped shows where the titles are now: all of them, some of them, or none.
     */
    fun checkState(row: AssignRow): ToggleableState =
        when (row.target) {
            true -> {
                ToggleableState.On
            }

            false -> {
                ToggleableState.Off
            }

            null -> {
                when (row.membership) {
                    CategoryMembership.All -> ToggleableState.On
                    CategoryMembership.Some -> ToggleableState.Indeterminate
                    CategoryMembership.None -> ToggleableState.Off
                }
            }
        }

    /** The words a screen reader gets for the tick of [row], alongside its name. */
    @StringRes
    fun descriptionRes(row: AssignRow): Int =
        when (checkState(row)) {
            ToggleableState.On -> R.string.library_assign_state_on
            ToggleableState.Indeterminate -> R.string.library_assign_state_some
            ToggleableState.Off -> R.string.library_assign_state_off
        }

    /** Save needs the shelves and the memberships read, and does nothing twice. */
    fun canSave(state: CategoryAssignUiState): Boolean = state.isLoaded && !state.isSaving && !state.done

    /** The new shelf field empties when a shelf was added, which is what a successful create does to the rows. */
    fun shouldClearField(
        previousRows: Int,
        rows: Int,
    ): Boolean = rows > previousRows

    /**
     * The key the holder is kept under: the titles it files. The sheet gives each opening a store of its own, so a holder never
     * outlives its sheet; the key says which titles it is for in a dump.
     */
    fun viewModelKey(series: List<SeriesRef>): String = "assign:" + series.joinToString(",") { "${it.sourceId}:${it.mangaId}" }
}

/** Saves the titles the sheet is open for across a recreation of the activity, as a flat list of source and manga ids. */
internal object SeriesRefCodec {
    /** [refs] as source id, manga id, source id, manga id and so on. */
    fun encode(refs: List<SeriesRef>): ArrayList<String> {
        val flat = ArrayList<String>(refs.size * 2)
        for (ref in refs) {
            flat.add(ref.sourceId)
            flat.add(ref.mangaId)
        }
        return flat
    }

    /** The titles [flat] holds. A trailing id without a partner is dropped. */
    fun decode(flat: List<String>): List<SeriesRef> = flat.chunked(2).filter { it.size == 2 }.map { SeriesRef(it[0], it[1]) }
}

/** The [Saver] for the titles of an open sheet. An empty list is a closed sheet. */
internal val SeriesRefSaver: Saver<List<SeriesRef>, ArrayList<String>> =
    Saver(save = { refs -> SeriesRefCodec.encode(refs) }, restore = { flat -> SeriesRefCodec.decode(flat) })
