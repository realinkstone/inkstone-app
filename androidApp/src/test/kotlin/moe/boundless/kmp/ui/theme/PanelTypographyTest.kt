package moe.boundless.kmp.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.design.TextColor
import moe.boundless.core.model.design.TextRole
import moe.boundless.core.model.design.UiFont
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** The type table of design 3.5 as Compose styles, and the M3 slots it fills. */
class PanelTypographyTest {
    private val family = FontFamily.Default

    private fun typography(liquidGlass: Boolean = false) = PanelTypography(family, liquidGlass)

    private fun assertStyle(
        style: TextStyle,
        size: Double,
        weight: Int,
        lineHeightMultiple: Double,
        trackingEm: Double,
        message: String,
    ) {
        assertEquals(size.sp, style.fontSize, "size of $message")
        assertEquals(FontWeight(weight), style.fontWeight, "weight of $message")
        assertEquals((size * lineHeightMultiple).sp, style.lineHeight, "line of $message")
        assertEquals(trackingEm.em, style.letterSpacing, "tracking of $message")
    }

    @Test
    fun `every role carries the numbers of the token table in both looks`() {
        for (liquidGlass in listOf(false, true)) {
            val styles = typography(liquidGlass)
            for (role in TextRole.entries) {
                val spec = role.spec(liquidGlass)
                val style = styles.style(role)
                assertEquals(spec.size.sp, style.fontSize, "size of $role glass $liquidGlass")
                assertEquals(FontWeight(spec.weight), style.fontWeight, "weight of $role glass $liquidGlass")
                assertEquals((spec.size * spec.lineHeight).sp, style.lineHeight, "line of $role glass $liquidGlass")
                assertEquals(spec.trackingEm.em, style.letterSpacing, "tracking of $role glass $liquidGlass")
                assertEquals(family, style.fontFamily, "family of $role glass $liquidGlass")
            }
        }
    }

    @Test
    fun `the normal rows equal the table of the design`() {
        val t = typography()
        assertStyle(t.style(TextRole.Section), 32.0, 500, 1.15, -0.01, "section")
        assertStyle(t.style(TextRole.H1), 25.0, 700, 1.25, -0.016, "h1")
        assertStyle(t.style(TextRole.Lede), 20.0, 700, 1.25, 0.0, "lede")
        assertStyle(t.style(TextRole.Title), 18.0, 700, 1.25, 0.0, "title")
        assertStyle(t.style(TextRole.Body), 16.0, 400, 1.5, 0.0, "body")
        assertStyle(t.style(TextRole.Ui), 15.0, 700, 1.2, 0.0, "ui")
        assertStyle(t.style(TextRole.RowLabel), 15.0, 400, 1.5, 0.0, "row label")
        assertStyle(t.style(TextRole.RowSubtitle), 12.5, 400, 1.5, 0.0, "row subtitle")
        assertStyle(t.style(TextRole.Meta), 13.0, 400, 1.5, 0.0, "meta")
        assertStyle(t.style(TextRole.Caps), 12.0, 700, 1.4, 0.11, "caps")
        assertStyle(t.style(TextRole.CardTitle), 12.5, 600, 1.25, 0.0, "card title")
        assertStyle(t.style(TextRole.CardMeta), 11.0, 400, 1.5, 0.0, "card meta")
        assertStyle(t.style(TextRole.Badge), 10.5, 700, 1.0, 0.0, "badge")
    }

    @Test
    fun `liquid glass changes the three rows the table names`() {
        val t = typography(liquidGlass = true)
        assertStyle(t.style(TextRole.RowLabel), 15.0, 500, 1.3, -0.01, "row label")
        assertStyle(t.style(TextRole.RowSubtitle), 12.5, 400, 1.35, 0.0, "row subtitle")
        assertStyle(t.style(TextRole.CardTitle), 12.5, 700, 1.25, -0.008, "card title")
        // The rest are the same in both looks.
        val normal = typography()
        for (role in listOf(TextRole.Section, TextRole.H1, TextRole.Lede, TextRole.Title, TextRole.Body, TextRole.Ui, TextRole.Meta)) {
            assertEquals(normal.style(role), t.style(role), "$role")
        }
    }

    @Test
    fun `the M3 slots take the roles`() {
        val t = typography()
        val m = t.material
        assertEquals(t.style(TextRole.Section), m.displayLarge)
        assertEquals(t.style(TextRole.Section), m.displayMedium)
        assertEquals(t.style(TextRole.Section), m.displaySmall)
        assertEquals(t.style(TextRole.H1), m.headlineLarge)
        assertEquals(t.style(TextRole.Lede), m.headlineMedium)
        assertEquals(t.style(TextRole.Title), m.headlineSmall)
        assertEquals(t.style(TextRole.Title), m.titleLarge)
        assertEquals(t.style(TextRole.Ui), m.titleMedium)
        assertEquals(t.style(TextRole.CardTitle), m.titleSmall)
        assertEquals(t.style(TextRole.Body), m.bodyLarge)
        assertEquals(t.style(TextRole.RowLabel), m.bodyMedium)
        assertEquals(t.style(TextRole.Meta), m.bodySmall)
        assertEquals(t.style(TextRole.Ui), m.labelLarge)
        assertEquals(t.style(TextRole.RowSubtitle), m.labelMedium)
        assertEquals(t.style(TextRole.CardMeta), m.labelSmall)
    }

    @Test
    fun `the interface font picks the face`() {
        assertEquals(FontFamily.Default, PanelFonts.family(UiFont.System))
        assertEquals(PanelFonts.bricolage, PanelFonts.family(UiFont.Bricolage))
        assertNotEquals(FontFamily.Default, PanelFonts.family(UiFont.Bricolage))
        assertEquals(PanelFonts.bricolage, PanelTypography(PanelFonts.family(UiFont.Bricolage), false).style(TextRole.Body).fontFamily)
    }

    @Test
    fun `the section numeral is the one serif style`() {
        val t = typography()
        assertEquals(FontFamily.Serif, t.sectionNumeral.fontFamily)
        assertEquals(t.style(TextRole.Section).fontSize, t.sectionNumeral.fontSize)
    }

    @Test
    fun `a role's style carries the color the role draws in, so no text is left to the black default`() {
        val text = Color(0xFFEEEEEE)
        val muted = Color(0xFF999999)
        val ink = Color(0xFF8888FF)
        val t =
            PanelTypography(family, false) {
                when (it) {
                    TextColor.Text -> text
                    TextColor.TextMuted -> muted
                    TextColor.AccentInk -> ink
                    else -> Color.Unspecified
                }
            }
        assertEquals(text, t.style(TextRole.Title).color)
        assertEquals(muted, t.style(TextRole.Body).color)
        assertEquals(ink, t.style(TextRole.Caps).color)
        // A label on an accent fill takes its color from the fill, and the M3 slots from the control they sit in.
        assertEquals(Color.Unspecified, t.style(TextRole.Ui).color)
        assertEquals(Color.Unspecified, t.material.bodyLarge.color)
        assertEquals(Color.Unspecified, t.material.titleLarge.color)
    }

    @Test
    fun `without a color source the styles carry none`() {
        assertEquals(Color.Unspecified, typography().style(TextRole.Body).color)
    }
}
