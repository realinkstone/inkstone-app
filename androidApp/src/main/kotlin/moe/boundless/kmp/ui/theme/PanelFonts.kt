package moe.boundless.kmp.ui.theme

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import moe.boundless.core.model.design.UiFont
import moe.boundless.kmp.R

/** The interface faces: the bundled Bricolage Grotesque (OFL, weights 400 to 700) and the device face. */
internal object PanelFonts {
    /** Bricolage Grotesque in the four weights the Flutter look uses. A heavier request takes the bold. */
    val bricolage: FontFamily =
        FontFamily(
            Font(R.font.bricolage_grotesque_regular, FontWeight.Normal),
            Font(R.font.bricolage_grotesque_medium, FontWeight.Medium),
            Font(R.font.bricolage_grotesque_semibold, FontWeight.SemiBold),
            Font(R.font.bricolage_grotesque_bold, FontWeight.Bold),
        )

    /** The family [font] names: Bricolage, or the device face for System. */
    fun family(font: UiFont): FontFamily =
        when (font) {
            UiFont.Bricolage -> bricolage
            UiFont.System -> FontFamily.Default
        }
}
