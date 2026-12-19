package moe.boundless.kmp.ui.components

import androidx.compose.ui.graphics.toArgb
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.Argb
import moe.boundless.core.model.design.ChromeFinish
import moe.boundless.core.model.design.StatusTones
import moe.boundless.kmp.R
import moe.boundless.kmp.ui.theme.PanelTheme
import moe.boundless.kmp.ui.theme.PreviewLooks
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The tone choice and the chip recipes of design 7.1. */
class BadgeRecipesTest {
    private fun alphaOf(color: Int): Double = Argb.alpha(color) / 255.0

    @Test
    fun `the badge colors are the status tones`() {
        assertEquals(StatusTones.SAFE_GREEN, BadgeColors.safe.toArgb())
        assertEquals(StatusTones.CAUTION_ORANGE, BadgeColors.caution.toArgb())
        assertEquals(StatusTones.DANGER_RED, BadgeColors.danger.toArgb())
        assertEquals(StatusTones.COMPLETED_BLUE, BadgeColors.completed.toArgb())
        assertEquals(StatusTones.UNKNOWN_RATING, BadgeColors.unknown.toArgb())
    }

    @Test
    fun `a title rating is orange for mature red for restricted and grey when unknown`() {
        assertEquals(StatusTones.CAUTION_ORANGE, BadgeRecipes.ratingTone(ContentRating.Mature))
        assertEquals(StatusTones.DANGER_RED, BadgeRecipes.ratingTone(ContentRating.Restricted))
        assertEquals(StatusTones.UNKNOWN_RATING, BadgeRecipes.ratingTone(ContentRating.Unknown))
    }

    @Test
    fun `a source rating is green for safe orange for mature and red for restricted`() {
        assertEquals(StatusTones.SAFE_GREEN, BadgeRecipes.sourceRatingTone(SourceContentRating.Safe))
        assertEquals(StatusTones.CAUTION_ORANGE, BadgeRecipes.sourceRatingTone(SourceContentRating.Mature))
        assertEquals(StatusTones.DANGER_RED, BadgeRecipes.sourceRatingTone(SourceContentRating.Restricted))
    }

    @Test
    fun `a status is green blue orange or red and an unknown one has no tone`() {
        assertEquals(StatusTones.SAFE_GREEN, BadgeRecipes.statusTone(MangaStatus.Ongoing))
        assertEquals(StatusTones.COMPLETED_BLUE, BadgeRecipes.statusTone(MangaStatus.Completed))
        assertEquals(StatusTones.CAUTION_ORANGE, BadgeRecipes.statusTone(MangaStatus.Hiatus))
        assertEquals(StatusTones.DANGER_RED, BadgeRecipes.statusTone(MangaStatus.Cancelled))
        assertNull(BadgeRecipes.statusTone(MangaStatus.Unknown))
    }

    @Test
    fun `the badge styles carry the same tones as the status table`() {
        assertEquals(
            BadgeRecipes.ratingTone(ContentRating.Mature),
            ContentRating.Mature
                .badgeStyle()
                ?.color
                ?.toArgb(),
        )
        assertEquals(
            BadgeRecipes.statusTone(MangaStatus.Completed),
            MangaStatus.Completed
                .badgeStyle()
                ?.color
                ?.toArgb(),
        )
    }

    @Test
    fun `a source rating pill says its own word`() {
        assertEquals(R.string.look_rating_safe, SourceContentRating.Safe.pillLabel())
        assertEquals(R.string.common_rating_mature, SourceContentRating.Mature.pillLabel())
        assertEquals(R.string.common_rating_restricted, SourceContentRating.Restricted.pillLabel())
    }

    @Test
    fun `a normal status chip is a dark pill with a tone border and tone text`() {
        val chip = BadgeRecipes.chip(ChipKind.Status, liquidGlass = false)
        assertEquals(0.70f, chip.fillAlpha)
        assertEquals(3f, chip.cornerDp)
        assertEquals(ChipBorder.Tone, chip.border)
        assertEquals(5f, chip.paddingX)
        assertEquals(3f, chip.paddingY)
        assertEquals(9f, chip.textSp)
        assertEquals(800, chip.textWeight)
        assertEquals(0.1f, chip.trackingSp)
        assertTrue(chip.toneText)
        assertFalse(chip.dot)
        assertFalse(chip.capitals)
    }

    @Test
    fun `a glass status chip is a black capsule with a lit rim a tone dot and capitals`() {
        val chip = BadgeRecipes.chip(ChipKind.Status, liquidGlass = true)
        assertEquals(0.58f, chip.fillAlpha)
        assertEquals(99f, chip.cornerDp)
        assertEquals(ChipBorder.GlassRim, chip.border)
        assertEquals(0.14f, BadgeRecipes.GLASS_RIM_ALPHA)
        assertEquals(7f, chip.paddingX)
        assertEquals(4f, chip.paddingY)
        assertEquals(9f, chip.textSp)
        assertEquals(0.6f, chip.trackingSp)
        assertFalse(chip.toneText)
        assertTrue(chip.dot)
        assertTrue(chip.capitals)
    }

    @Test
    fun `a rating chip keeps the tone text in both looks and the glass one is a bolder capsule`() {
        val flat = BadgeRecipes.chip(ChipKind.Rating, liquidGlass = false)
        assertEquals(ChipBorder.Tone, flat.border)
        assertTrue(flat.toneText)
        val glass = BadgeRecipes.chip(ChipKind.Rating, liquidGlass = true)
        assertEquals(99f, glass.cornerDp)
        assertEquals(10f, glass.textSp)
        assertEquals(900, glass.textWeight)
        assertTrue(glass.toneText)
        assertFalse(glass.dot)
    }

    @Test
    fun `a count chip is dark with a hairline in normal and a bare capsule in glass`() {
        val flat = BadgeRecipes.chip(ChipKind.Count, liquidGlass = false)
        assertEquals(0.70f, flat.fillAlpha)
        assertEquals(ChipBorder.Hairline, flat.border)
        assertEquals(6f, flat.paddingX)
        assertEquals(3f, flat.paddingY)
        assertFalse(flat.toneText)
        val glass = BadgeRecipes.chip(ChipKind.Count, liquidGlass = true)
        assertEquals(0.62f, glass.fillAlpha)
        assertEquals(ChipBorder.None, glass.border)
        assertEquals(8f, glass.paddingX)
        assertEquals(4f, glass.paddingY)
        assertEquals(10f, glass.textSp)
        assertEquals(99f, glass.cornerDp)
    }

    @Test
    fun `every chip text stays inside the 9 to 10_5 badge range`() {
        for (kind in ChipKind.entries) {
            for (glass in listOf(false, true)) {
                val chip = BadgeRecipes.chip(kind, glass)
                assertTrue(chip.textSp in 9f..10.5f, "$kind glass $glass")
                assertTrue(chip.textWeight in 700..900, "$kind glass $glass")
            }
        }
    }

    @Test
    fun `the pinned chip is a 22 dp circle with a 12 dp pin`() {
        assertEquals(22, BadgeRecipes.PINNED_DP)
        assertEquals(12, BadgeRecipes.PINNED_GLYPH_DP)
    }

    @Test
    fun `the pinned chip is plain black in normal and the accent over black in glass`() {
        val tint = 0xFF4B3AED.toInt()
        val flat = BadgeRecipes.pinnedFill(liquidGlass = false, tint = tint)
        assertEquals(Argb.BLACK and 0x00FFFFFF, flat and 0x00FFFFFF)
        assertEquals(0.55, alphaOf(flat), 0.005)
        val glass = BadgeRecipes.pinnedFill(liquidGlass = true, tint = tint)
        // Tint at 35 percent over black at 45 percent: the tint shows through the black, so the blue channel is the largest.
        assertTrue(Argb.blue(glass) > Argb.red(glass))
        assertTrue(Argb.blue(glass) > Argb.green(glass))
        assertTrue(alphaOf(glass) > 0.45)
    }

    @Test
    fun `the pinned rim is lighter on a light surface`() {
        assertEquals(0.16, alphaOf(BadgeRecipes.pinnedRim(dark = true)), 0.005)
        assertEquals(0.40, alphaOf(BadgeRecipes.pinnedRim(dark = false)), 0.005)
    }

    @Test
    fun `the rating pill word reads at 4_5 over its own fill in all six looks`() {
        val tones =
            listOf(SourceContentRating.Safe, SourceContentRating.Mature, SourceContentRating.Restricted)
                .map { BadgeRecipes.sourceRatingTone(it) }
        for (cell in PreviewLooks.all) {
            val surface = cell.look.surface
            for (tone in tones) {
                val ground = Argb.blend(Argb.withAlpha(tone, StatusTones.PILL_FILL_ALPHA), surface.surfaceSolid)
                val ink = BadgeRecipes.pillInk(tone, surface)
                assertTrue(Argb.contrast(ink, ground) >= Argb.TEXT_CONTRAST, "${cell.name} tone ${tone.toString(16)}")
            }
        }
    }

    @Test
    fun `the pill word keeps its tone where the tone already reads`() {
        val dark = PreviewLooks.of(ChromeFinish.Flat, AppearanceMode.Dark).surface
        assertEquals(StatusTones.SAFE_GREEN, BadgeRecipes.pillInk(StatusTones.SAFE_GREEN, dark))
    }

    @Test
    fun `a count chip filled with the accent takes the accent ink`() {
        val theme = PanelTheme(PreviewLooks.of(ChromeFinish.Flat, AppearanceMode.Dark))
        assertEquals(theme.look.accent.onAccent, BadgeRecipes.accentInk(theme))
    }
}
