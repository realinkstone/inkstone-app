package moe.boundless.core.model.reader

/** What a tap and a long tap on one cell of the grid do. A reader maps each action onto its own mechanics. */
public data class TapGridCell(
    val tap: TapGridAction = TapGridAction.None,
    val longTap: TapGridAction = TapGridAction.None,
)

/**
 * A 3 by 3 tap layout drawn for left to right reading (the Flutter `ReaderTapGrid`). Columns mirror when the reading
 * direction is right to left or the reader inverts the zones, never both. Immutable.
 */
public class ReaderTapGrid private constructor(
    private val cells: Map<TapGridArea, TapGridCell>,
) {
    /** The cell at [area]; a missing one does nothing. */
    public fun cell(area: TapGridArea): TapGridCell = cells[area] ?: TapGridCell()

    /** A copy with [area] set to [cell]. */
    public fun withCell(
        area: TapGridArea,
        cell: TapGridCell,
    ): ReaderTapGrid = ReaderTapGrid(cells + (area to cell))

    /**
     * The action at a point. The bands are thirds (below one third, below two thirds, the rest). The columns mirror when
     * [baseRtl] differs from [invertTapZones]. [longTap] reads the long tap action instead.
     */
    public fun resolve(
        xFraction: Double,
        yFraction: Double,
        baseRtl: Boolean = false,
        invertTapZones: Boolean = false,
        longTap: Boolean = false,
    ): TapGridAction {
        var column = band(xFraction)
        if (baseRtl != invertTapZones) column = 2 - column
        val area = TapGridArea.entries[band(yFraction) * 3 + column]
        val hit = cell(area)
        return if (longTap) hit.longTap else hit.tap
    }

    override fun equals(other: Any?): Boolean = other is ReaderTapGrid && TapGridArea.entries.all { cell(it) == other.cell(it) }

    override fun hashCode(): Int = TapGridArea.entries.fold(1) { acc, area -> 31 * acc + cell(area).hashCode() }

    /** Builders. */
    public companion object {
        /** Every cell set to nothing. */
        public val Cleared: ReaderTapGrid = ReaderTapGrid(emptyMap())

        /** A grid with these [cells]; the others do nothing. */
        public fun of(cells: Map<TapGridArea, TapGridCell>): ReaderTapGrid = ReaderTapGrid(cells.toMap())

        private val centres = doubleArrayOf(1.0 / 6.0, 1.0 / 2.0, 5.0 / 6.0)

        /**
         * A preset sampled at the nine cell centres, so it matches the preset only there. Every long tap is the page menu when
         * [longTapMenu] is on and nothing otherwise.
         */
        public fun fromPreset(
            layout: TapZones,
            longTapMenu: Boolean = false,
        ): ReaderTapGrid =
            ReaderTapGrid(
                TapGridArea.entries.associateWith { area ->
                    val tap =
                        when (TapZoneMap.resolve(layout, centres[area.ordinal % 3], centres[area.ordinal / 3], false)) {
                            TapAction.Backward -> TapGridAction.PreviousPage
                            TapAction.Forward -> TapGridAction.NextPage
                            TapAction.ToggleChrome, null -> TapGridAction.ToggleControls
                        }
                    TapGridCell(tap = tap, longTap = if (longTapMenu) TapGridAction.ShowMenu else TapGridAction.None)
                },
            )

        private fun band(fraction: Double): Int =
            when {
                fraction < 1.0 / 3.0 -> 0
                fraction < 2.0 / 3.0 -> 1
                else -> 2
            }
    }
}
