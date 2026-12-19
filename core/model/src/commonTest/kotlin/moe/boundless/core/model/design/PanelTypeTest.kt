package moe.boundless.core.model.design

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PanelTypeTest {
    @Test
    fun `sizes equal the Dart PanelType`() {
        assertEquals(12.0, PanelType.CAPS)
        assertEquals(13.0, PanelType.META)
        assertEquals(15.0, PanelType.UI)
        assertEquals(16.0, PanelType.BODY)
        assertEquals(18.0, PanelType.TITLE)
        assertEquals(20.0, PanelType.LEDE)
        assertEquals(25.0, PanelType.H1)
        assertEquals(32.0, PanelType.SECTION)
    }

    @Test
    fun `caps tracking is 0 point 11 em which is 1 point 32`() {
        assertEquals(0.11, PanelType.CAPS_TRACKING_EM)
        assertEquals(1.32, PanelType.CAPS_TRACKING, 1e-12)
        assertEquals(1.32, TextRole.Caps.spec(false).tracking, 1e-12)
    }

    @Test
    fun `the faces are Bricolage and Georgia`() {
        assertEquals("Bricolage Grotesque", PanelType.FONT_FAMILY)
        assertEquals("Georgia", PanelType.SERIF_FAMILY)
    }

    private fun assertSpec(
        role: TextRole,
        glass: Boolean,
        size: Double,
        weight: Int,
        line: Double,
        tracking: Double,
    ) {
        val spec = role.spec(glass)
        assertEquals(size, spec.size, "$role size")
        assertEquals(weight, spec.weight, "$role weight")
        assertEquals(line, spec.lineHeight, "$role line")
        assertEquals(tracking, spec.tracking, 1e-9, "$role tracking")
    }

    @Test
    fun `the Normal rows equal the table`() {
        assertSpec(TextRole.Section, false, 32.0, 500, 1.15, -0.32)
        assertSpec(TextRole.H1, false, 25.0, 700, 1.25, -0.4)
        assertSpec(TextRole.Lede, false, 20.0, 700, 1.25, 0.0)
        assertSpec(TextRole.Title, false, 18.0, 700, 1.25, 0.0)
        assertSpec(TextRole.Body, false, 16.0, 400, 1.5, 0.0)
        assertSpec(TextRole.Ui, false, 15.0, 700, 1.2, 0.0)
        assertSpec(TextRole.RowLabel, false, 15.0, 400, 1.5, 0.0)
        assertSpec(TextRole.RowSubtitle, false, 12.5, 400, 1.5, 0.0)
        assertSpec(TextRole.Meta, false, 13.0, 400, 1.5, 0.0)
        assertSpec(TextRole.Caps, false, 12.0, 700, 1.4, 1.32)
        assertSpec(TextRole.CardTitle, false, 12.5, 600, 1.25, 0.0)
        assertSpec(TextRole.CardMeta, false, 11.0, 400, 1.5, 0.0)
        assertSpec(TextRole.Badge, false, 10.5, 700, 1.0, 0.0)
    }

    @Test
    fun `the Liquid Glass rows change only where the table says`() {
        assertSpec(TextRole.RowLabel, true, 15.0, 500, 1.3, -0.15)
        assertSpec(TextRole.RowSubtitle, true, 12.5, 400, 1.35, 0.0)
        assertSpec(TextRole.CardTitle, true, 12.5, 700, 1.25, -0.1)
        for (role in TextRole.entries - setOf(TextRole.RowLabel, TextRole.RowSubtitle, TextRole.CardTitle)) {
            assertEquals(role.spec(false), role.spec(true), "$role")
        }
    }

    @Test
    fun `each role draws in its color`() {
        val expected =
            mapOf(
                TextRole.Section to TextColor.Text,
                TextRole.H1 to TextColor.Text,
                TextRole.Lede to TextColor.Text,
                TextRole.Title to TextColor.Text,
                TextRole.Body to TextColor.TextMuted,
                TextRole.Ui to TextColor.OnAccent,
                TextRole.RowLabel to TextColor.Text,
                TextRole.RowSubtitle to TextColor.TextMuted,
                TextRole.Meta to TextColor.TextMuted,
                TextRole.Caps to TextColor.AccentInk,
                TextRole.CardTitle to TextColor.Text,
                TextRole.CardMeta to TextColor.TextMuted,
                TextRole.Badge to TextColor.Tone,
            )
        assertEquals(expected, TextRole.entries.associateWith { it.color })
    }

    @Test
    fun `each role scales with its Apple text style`() {
        val expected =
            mapOf(
                TextRole.Section to "largeTitle",
                TextRole.H1 to "title2",
                TextRole.Lede to "title3",
                TextRole.Title to "headline",
                TextRole.Body to "body",
                TextRole.Ui to "subheadline",
                TextRole.RowLabel to "subheadline",
                TextRole.RowSubtitle to "caption",
                TextRole.Meta to "footnote",
                TextRole.Caps to "caption",
                TextRole.CardTitle to "caption",
                TextRole.CardMeta to "caption2",
                TextRole.Badge to "caption2",
            )
        assertEquals(expected, TextRole.entries.associateWith { it.apple.styleName })
    }

    @Test
    fun `the weights are the bundled ones except the heavy badge`() {
        val bundled = setOf(400, 500, 600, 700)
        for (role in TextRole.entries) {
            assertTrue(role.spec(false).weight in bundled, "$role")
            assertTrue(role.spec(true).weight in bundled, "$role")
        }
        assertEquals(800, PanelType.BADGE_WEIGHT_MAX)
    }

    @Test
    fun `a badge runs from 9 to 10 point 5`() {
        assertEquals(9.0, PanelType.BADGE_SIZE_MIN)
        assertEquals(10.5, PanelType.BADGE_SIZE_MAX)
        assertEquals(PanelType.BADGE_SIZE_MAX, TextRole.Badge.spec(false).size)
        assertEquals(0.3, PanelType.BADGE_TRACKING_MAX)
    }
}
