package moe.boundless.kmp.settings

import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The numbers of the settings segmented control and of the page frame, which the Flutter look fixes. */
class SettingsSegmentedTest {
    @Test
    fun `a disabled control fades to half`() {
        assertEquals(0.5f, SettingsSegmenteds.DISABLED_ALPHA)
    }

    @Test
    fun `a segment has no tag and no spoken name unless it is given one`() {
        val plain = SettingsSegment(value = ContentAction.Show, label = "Show")

        assertNull(plain.tag)
        assertNull(plain.description)
    }

    @Test
    fun `a rating segment keeps the tag and the spoken name the card had`() {
        val segment =
            SettingsSegment(
                value = ContentAction.Blur,
                label = "Blur",
                tag = SettingsTags.ratingChoice(ContentRating.Mature, ContentAction.Blur),
                description = "Mature: Blur",
            )

        assertEquals("settings_rating_mature_blur", segment.tag)
        assertEquals("Mature: Blur", segment.description)
    }

    @Test
    fun `segments of different values are different`() {
        assertTrue(SettingsSegment(1, "One") != SettingsSegment(2, "One"))
    }

    @Test
    fun `a note sits eight below its group and four in from the sides like the eyebrow`() {
        assertEquals(8, SettingsPages.NOTE_TOP_DP)
        assertEquals(4, SettingsPages.NOTE_SIDE_DP)
    }

    @Test
    fun `the rating control sits eight under its label`() {
        assertEquals(8, SettingsCardRecipes.CONTROL_GAP_DP)
        assertEquals(18, SettingsCardRecipes.SPINNER_DP)
    }
}
