package moe.boundless.kmp.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.design.TextColor
import moe.boundless.core.model.design.TextRole

/**
 * The text roles of design 3.5 as Compose styles, in sp so the system font scale applies, in the face the interface font
 * names. A role's style carries the color the role draws in (text, muted or accent ink), so a `Text` that names a role is never
 * left to the content color, which is black where no surface provides one. The roles that draw on an accent fill or take a status
 * tone stay color free, as do the M3 slots in [material]: the native controls tint their own text. [colorOf] turns a role's color
 * into the theme's; with none given, styles carry no color at all.
 */
@Immutable
internal class PanelTypography(
    /** The interface face, for the few styles no role covers, so no text falls back to the system font. */
    val family: FontFamily,
    liquidGlass: Boolean,
    scale: Float = 1f,
    colorOf: (TextColor) -> Color = { Color.Unspecified },
) {
    // Color free: what the M3 slots are built from, and the base of the styles below.
    private val plain: List<TextStyle> = TextRole.entries.map { styleOf(it, family, liquidGlass, scale) }
    private val styles: List<TextStyle> =
        TextRole.entries.map { role ->
            val color = if (role.color == TextColor.OnAccent || role.color == TextColor.Tone) Color.Unspecified else colorOf(role.color)
            plain[role.ordinal].copy(color = color)
        }

    /** The style of [role] in this look, in the color the role draws in. */
    fun style(role: TextRole): TextStyle = styles[role.ordinal]

    private fun slot(role: TextRole): TextStyle = plain[role.ordinal]

    /** The section numeral: the display number set in a serif, the one place the Flutter look leaves the interface face. */
    val sectionNumeral: TextStyle = style(TextRole.Section).copy(fontFamily = FontFamily.Serif)

    /** The M3 slots. Roles with no slot of their own (caps, card title, card meta, badge) are read through [style]. */
    val material: Typography =
        Typography(
            displayLarge = slot(TextRole.Section),
            displayMedium = slot(TextRole.Section),
            displaySmall = slot(TextRole.Section),
            headlineLarge = slot(TextRole.H1),
            headlineMedium = slot(TextRole.Lede),
            headlineSmall = slot(TextRole.Title),
            titleLarge = slot(TextRole.Title),
            titleMedium = slot(TextRole.Ui),
            titleSmall = slot(TextRole.CardTitle),
            bodyLarge = slot(TextRole.Body),
            bodyMedium = slot(TextRole.RowLabel),
            bodySmall = slot(TextRole.Meta),
            labelLarge = slot(TextRole.Ui),
            labelMedium = slot(TextRole.RowSubtitle),
            labelSmall = slot(TextRole.CardMeta),
        )

    /** Building one style. */
    companion object {
        // Flutter spreads the extra line height evenly above and below, and keeps it on the first and last line.
        private val lineHeightStyle =
            LineHeightStyle(alignment = LineHeightStyle.Alignment.Proportional, trim = LineHeightStyle.Trim.None)

        /** The style of [role] in [family], with the numbers of Liquid Glass when [liquidGlass]. */
        fun styleOf(
            role: TextRole,
            family: FontFamily,
            liquidGlass: Boolean,
            scale: Float = 1f,
        ): TextStyle {
            val spec = role.spec(liquidGlass)
            return TextStyle(
                fontFamily = family,
                fontWeight = FontWeight(spec.weight),
                fontSize = (spec.size * scale).sp,
                lineHeight = (spec.size * spec.lineHeight * scale).sp,
                letterSpacing = spec.trackingEm.em,
                lineHeightStyle = lineHeightStyle,
            )
        }
    }
}
