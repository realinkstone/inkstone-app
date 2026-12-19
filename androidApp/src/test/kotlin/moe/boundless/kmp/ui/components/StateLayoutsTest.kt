package moe.boundless.kmp.ui.components

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The sizes of the shared empty and error states, ported from the Dart `empty_and_error_state_test`. */
class StateLayoutsTest {
    @Test
    fun `a phone keeps the full width copy and the 64 dp tile`() {
        assertFalse(StateLayouts.isTablet(widthDp = 360, heightDp = 800))
        assertEquals(64, StateLayouts.tileDp(tablet = false))
        assertEquals(28, StateLayouts.glyphDp(tablet = false))
        assertEquals(Dp.Unspecified, StateLayouts.maxWidthDp(tablet = false))
    }

    @Test
    fun `a phone turned sideways is still a phone`() {
        assertFalse(StateLayouts.isTablet(widthDp = 800, heightDp = 360))
        assertFalse(StateLayouts.isTablet(widthDp = 915, heightDp = 412))
    }

    @Test
    fun `a tablet caps the copy at 480 dp and grows the tile to 80`() {
        assertTrue(StateLayouts.isTablet(widthDp = 800, heightDp = 1280))
        assertTrue(StateLayouts.isTablet(widthDp = 1280, heightDp = 800))
        assertEquals(80, StateLayouts.tileDp(tablet = true))
        assertEquals(34, StateLayouts.glyphDp(tablet = true))
        assertEquals(480.dp, StateLayouts.maxWidthDp(tablet = true))
    }

    @Test
    fun `the tablet line is a shorter side of 600 dp`() {
        assertFalse(StateLayouts.isTablet(widthDp = 599, heightDp = 1000))
        assertTrue(StateLayouts.isTablet(widthDp = 600, heightDp = 1000))
    }

    @Test
    fun `the empty state spacing is 32 across and 22 10 and 26 between its parts`() {
        assertEquals(32, StateLayouts.SIDE_PADDING_DP)
        assertEquals(22, StateLayouts.TILE_GAP_DP)
        assertEquals(10, StateLayouts.TITLE_GAP_DP)
        assertEquals(26, StateLayouts.ACTION_GAP_DP)
        assertEquals(24, StateLayouts.verticalPaddingDp(error = false))
    }

    @Test
    fun `the error state is a 32 dp icon a 16 sp title and a 16 dp gap before retry`() {
        assertEquals(32, StateLayouts.ERROR_ICON_DP)
        assertEquals(16f, StateLayouts.ERROR_TITLE_SP)
        assertEquals(12, StateLayouts.ERROR_ICON_GAP_DP)
        assertEquals(6, StateLayouts.ERROR_TITLE_GAP_DP)
        assertEquals(16, StateLayouts.ERROR_ACTION_GAP_DP)
        assertEquals(32, StateLayouts.verticalPaddingDp(error = true))
    }
}
