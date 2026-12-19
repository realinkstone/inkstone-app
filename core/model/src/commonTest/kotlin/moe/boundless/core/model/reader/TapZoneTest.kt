package moe.boundless.core.model.reader

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The tap zone regions and the custom tap grid, case for case from `reader_tap_grid_test`. */
class TapZoneTest {
    private val centres = listOf(1.0 / 6.0, 1.0 / 2.0, 5.0 / 6.0)

    private fun gridActionOf(action: TapAction?): TapGridAction =
        when (action) {
            TapAction.Backward -> TapGridAction.PreviousPage
            TapAction.Forward -> TapGridAction.NextPage
            TapAction.ToggleChrome, null -> TapGridAction.ToggleControls
        }

    @Test
    fun `the default layout turns back on the left third and forward on the right third`() {
        assertEquals(TapAction.Backward, TapZoneMap.resolve(TapZones.DefaultZones, 0.1, 0.5, false))
        assertEquals(TapAction.Forward, TapZoneMap.resolve(TapZones.DefaultZones, 0.9, 0.5, false))
        assertNull(TapZoneMap.resolve(TapZones.DefaultZones, 0.5, 0.5, false))
    }

    @Test
    fun `inverting mirrors the regions and not just the labels`() {
        assertEquals(TapAction.Forward, TapZoneMap.resolve(TapZones.DefaultZones, 0.1, 0.5, true))
        assertEquals(TapAction.Backward, TapZoneMap.resolve(TapZones.DefaultZones, 0.9, 0.5, true))
        // Edges has two forward regions and one backward: mirrored, the backward block stays in the middle.
        assertEquals(TapAction.Backward, TapZoneMap.resolve(TapZones.Edges, 0.5, 0.9, true))
        assertEquals(TapAction.Forward, TapZoneMap.resolve(TapZones.Edges, 0.1, 0.1, true))
    }

    @Test
    fun `the disabled layout never turns a page`() {
        for (y in centres) for (x in centres) assertNull(TapZoneMap.resolve(TapZones.Disabled, x, y, false))
    }

    @Test
    fun `the L shaped layout goes back across the top and forward across the bottom`() {
        assertEquals(TapAction.Backward, TapZoneMap.resolve(TapZones.LShaped, 0.5, 0.1, false))
        assertEquals(TapAction.Forward, TapZoneMap.resolve(TapZones.LShaped, 0.5, 0.9, false))
        assertNull(TapZoneMap.resolve(TapZones.LShaped, 0.5, 0.5, false))
    }

    @Test
    fun `every preset grid equals the zone map at the nine cell centres`() {
        for (layout in TapZones.entries) {
            for (invert in listOf(false, true)) {
                val grid = ReaderTapGrid.fromPreset(layout)
                for (y in centres) {
                    for (x in centres) {
                        assertEquals(
                            gridActionOf(TapZoneMap.resolve(layout, x, y, invert)),
                            grid.resolve(x, y, invertTapZones = invert),
                            "$layout at ($x, $y) invert=$invert",
                        )
                    }
                }
            }
        }
    }

    @Test
    fun `a long tap is the menu when the menu is on and nothing otherwise`() {
        val on = ReaderTapGrid.fromPreset(TapZones.DefaultZones, longTapMenu = true)
        val off = ReaderTapGrid.fromPreset(TapZones.DefaultZones)
        for (area in TapGridArea.entries) {
            assertEquals(TapGridAction.ShowMenu, on.cell(area).longTap)
            assertEquals(TapGridAction.None, off.cell(area).longTap)
        }
    }

    @Test
    fun `the disabled preset seeds every cell as toggle controls`() {
        val grid = ReaderTapGrid.fromPreset(TapZones.Disabled)
        for (area in TapGridArea.entries) assertEquals(TapGridAction.ToggleControls, grid.cell(area).tap)
    }

    private val grid =
        ReaderTapGrid.of(
            mapOf(
                TapGridArea.TopLeft to TapGridCell(TapGridAction.PreviousChapter, TapGridAction.ShowMenu),
                TapGridArea.TopRight to TapGridCell(TapGridAction.NextChapter),
                TapGridArea.MiddleLeft to TapGridCell(TapGridAction.PreviousPage),
                TapGridArea.MiddleRight to TapGridCell(TapGridAction.NextPage),
            ),
        )

    @Test
    fun `the grid reads the cell under the tap`() {
        assertEquals(TapGridAction.PreviousChapter, grid.resolve(0.1, 0.1))
        assertEquals(TapGridAction.NextChapter, grid.resolve(0.9, 0.1))
        assertEquals(TapGridAction.PreviousPage, grid.resolve(0.1, 0.5))
        assertEquals(TapGridAction.NextPage, grid.resolve(0.9, 0.5))
        assertEquals(TapGridAction.None, grid.resolve(0.5, 0.5))
        assertEquals(TapGridAction.None, grid.resolve(0.5, 0.95))
    }

    @Test
    fun `a long tap reads the long tap action`() {
        assertEquals(TapGridAction.ShowMenu, grid.resolve(0.1, 0.1, longTap = true))
        assertEquals(TapGridAction.None, grid.resolve(0.9, 0.1, longTap = true))
    }

    @Test
    fun `the column boundaries are thirds`() {
        assertEquals(TapGridAction.PreviousChapter, grid.resolve(0.3329, 0.1))
        assertEquals(TapGridAction.None, grid.resolve(0.34, 0.1))
        assertEquals(TapGridAction.None, grid.resolve(0.66, 0.1))
        assertEquals(TapGridAction.NextChapter, grid.resolve(0.67, 0.1))
    }

    @Test
    fun `invert mirrors the columns and so does a right to left base but not both`() {
        assertEquals(TapGridAction.NextChapter, grid.resolve(0.1, 0.1, invertTapZones = true))
        assertEquals(TapGridAction.NextChapter, grid.resolve(0.1, 0.1, baseRtl = true))
        assertEquals(TapGridAction.PreviousChapter, grid.resolve(0.1, 0.1, baseRtl = true, invertTapZones = true))
        assertEquals(TapGridAction.ShowMenu, grid.resolve(0.9, 0.1, baseRtl = true, longTap = true))
    }

    @Test
    fun `the cleared grid does nothing anywhere`() {
        for (y in centres) {
            for (x in centres) {
                assertEquals(TapGridAction.None, ReaderTapGrid.Cleared.resolve(x, y))
                assertEquals(TapGridAction.None, ReaderTapGrid.Cleared.resolve(x, y, longTap = true))
            }
        }
    }

    @Test
    fun `setting a cell leaves the others and the original alone`() {
        val changed = grid.withCell(TapGridArea.BottomCenter, TapGridCell(TapGridAction.NextChapter, TapGridAction.PreviousChapter))

        assertEquals(TapGridAction.NextChapter, changed.cell(TapGridArea.BottomCenter).tap)
        assertEquals(TapGridAction.None, grid.cell(TapGridArea.BottomCenter).tap)
        assertEquals(grid.cell(TapGridArea.TopLeft), changed.cell(TapGridArea.TopLeft))
    }
}
