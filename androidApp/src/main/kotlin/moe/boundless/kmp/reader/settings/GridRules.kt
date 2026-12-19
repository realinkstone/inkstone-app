package moe.boundless.kmp.reader.settings

import moe.boundless.core.model.reader.ReaderTapGrid
import moe.boundless.core.model.reader.TapGridAction
import moe.boundless.core.model.reader.TapGridArea
import moe.boundless.feature.reader.settings.ReadingSettingsEvent
import moe.boundless.feature.reader.settings.ReadingSettingsKind

/** What one cell of the tap grid does, as the tile draws it. */
internal data class GridCell(
    val area: TapGridArea,
    val tap: TapGridAction,
    val longTap: TapGridAction,
)

/** The lines the editor can print under its grid. */
internal enum class GridCaption {
    /** A comic grid that is saved while its switch is off. */
    OffComics,

    /** A novel grid that is only the Tap Zones preset until an area changes. */
    OffNovels,

    /** A comic grid in use. */
    OnComics,

    /** A novel grid in use. */
    OnNovels,
}

/** The items of the editor's overflow menu. */
internal enum class GridMenuItem {
    ResetToDefaults,
    ClearAll,
    UsePresets,
}

/** The pure rules of the tap grid editor. */
internal object GridRules {
    /** Whether a long tap can be set: a novel's long tap belongs to text selection and to holding auto scroll. */
    fun hasLongTap(kind: ReadingSettingsKind): Boolean = kind == ReadingSettingsKind.Comics

    /** The nine cells of [grid], row by row. A grid that is not there does nothing anywhere. */
    fun cells(grid: ReaderTapGrid?): List<GridCell> =
        TapGridArea.entries.map { area ->
            val cell = grid?.cell(area)
            GridCell(area, cell?.tap ?: TapGridAction.None, cell?.longTap ?: TapGridAction.None)
        }

    /** The cell tiles in three rows of three. */
    fun rows(cells: List<GridCell>): List<List<GridCell>> = cells.chunked(COLUMNS)

    /** The event that sets [cell] to the pick [tap] and [longTap]; a novel keeps long taps at nothing. */
    fun setCell(
        kind: ReadingSettingsKind,
        cell: GridCell,
        tap: TapGridAction = cell.tap,
        longTap: TapGridAction = cell.longTap,
    ): ReadingSettingsEvent.SetTapGridCell =
        ReadingSettingsEvent.SetTapGridCell(cell.area, tap, if (hasLongTap(kind)) longTap else TapGridAction.None)

    /** The line under the grid for the kind and whether the custom grid is in use. */
    fun caption(
        kind: ReadingSettingsKind,
        custom: Boolean,
    ): GridCaption =
        when {
            hasLongTap(kind) && custom -> GridCaption.OnComics
            hasLongTap(kind) -> GridCaption.OffComics
            custom -> GridCaption.OnNovels
            else -> GridCaption.OffNovels
        }

    /** The menu: Use Preset Layouts only for a novel grid in use, since a comic grid has its own switch on the page. */
    fun menu(
        kind: ReadingSettingsKind,
        custom: Boolean,
    ): List<GridMenuItem> =
        buildList {
            add(GridMenuItem.ResetToDefaults)
            add(GridMenuItem.ClearAll)
            if (kind == ReadingSettingsKind.Novels && custom) add(GridMenuItem.UsePresets)
        }

    /** The columns of the grid. */
    const val COLUMNS: Int = 3
}
