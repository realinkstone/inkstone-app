package moe.boundless.kmp.ui.theme

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/** The names that existed keep their values (the first two tests), and the metrics of design 3.6 are there. */
class DimensTest {
    @Test
    fun `spacing steps are 4 8 12 16 and 24`() {
        assertEquals(
            listOf(4f, 8f, 12f, 16f, 24f),
            listOf(Dimens.spaceXs, Dimens.spaceS, Dimens.spaceM, Dimens.spaceL, Dimens.spaceXl).map { it.value },
        )
    }

    @Test
    fun `the grid gap is 12 and text stops growing at 720`() {
        assertEquals(12f, Dimens.gridSpacing.value)
        assertEquals(720f, Dimens.readableMaxWidth.value)
    }

    @Test
    fun `the flutter metrics are the numbers of the design`() {
        assertEquals(20.dp, Dimens.screenGutter)
        assertEquals(22.dp, Dimens.sectionGap)
        assertEquals(12.dp, Dimens.sectionGapMin)
        assertEquals(32.dp, Dimens.sectionGapMax)
        assertEquals(10.dp, Dimens.eyebrowGap)
        assertEquals(20.dp, Dimens.panelCardPadding)
        assertEquals(16.dp, Dimens.iconGlyph)
        assertEquals(1.dp, Dimens.dividerFlat)
        assertEquals(0.5.dp, Dimens.dividerGlass)
        assertEquals(12.dp, Dimens.gridGapAcross)
        assertEquals(16.dp, Dimens.gridGapDown)
        assertEquals(12.dp, Dimens.gridGapDownCompact)
        assertEquals(8.dp, Dimens.chipGap)
        assertEquals(2f / 3f, Dimens.coverAspect)
    }

    @Test
    fun `the paddings carry their four sides`() {
        val ltr = LayoutDirection.Ltr

        fun sides(padding: PaddingValues) =
            listOf(
                padding.calculateLeftPadding(ltr),
                padding.calculateTopPadding(),
                padding.calculateRightPadding(ltr),
                padding.calculateBottomPadding(),
            )
        assertEquals(listOf(20.dp, 12.dp, 20.dp, 4.dp), sides(Dimens.tabHeaderPadding))
        assertEquals(listOf(20.dp, 0.dp, 20.dp, 10.dp), sides(Dimens.chipRowPadding))
        assertEquals(listOf(14.dp, 8.dp, 14.dp, 8.dp), sides(Dimens.chipPadding))
        assertEquals(listOf(20.dp, 14.dp, 20.dp, 14.dp), sides(Dimens.buttonPadding))
        assertEquals(listOf(14.dp, 12.dp, 14.dp, 12.dp), sides(Dimens.settingsRowPadding(liquidGlass = false)))
        assertEquals(listOf(16.dp, 13.dp, 16.dp, 13.dp), sides(Dimens.settingsRowPadding(liquidGlass = true)))
    }

    @Test
    fun `the row icon mark depends on the look`() {
        assertEquals(28.dp, Dimens.iconMark(liquidGlass = false))
        assertEquals(30.dp, Dimens.iconMark(liquidGlass = true))
        assertEquals(4.dp, Dimens.iconMarkRadius(liquidGlass = false))
        assertEquals(10.dp, Dimens.iconMarkRadius(liquidGlass = true))
        assertEquals(12.dp, Dimens.iconLabelGap(liquidGlass = false))
        assertEquals(13.dp, Dimens.iconLabelGap(liquidGlass = true))
    }
}
