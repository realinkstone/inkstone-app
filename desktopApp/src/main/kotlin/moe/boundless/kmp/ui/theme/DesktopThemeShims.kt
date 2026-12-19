package moe.boundless.kmp.ui.theme

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import moe.boundless.core.model.design.SurfaceTokens
import moe.boundless.core.model.design.UiFont

// The theme files of the Android app that hold no Android API are compiled into this module from their source (see `syncSharedTheme`
// in the build file), so the Windows look cannot drift from the Android one. Two pieces they name are the platform's own and live here.

/** The interface faces: the Bricolage Grotesque files in the resources, in the four weights the look uses, and the device face. */
internal object PanelFonts {
    val bricolage: FontFamily =
        FontFamily(
            Font("fonts/bricolage_grotesque_regular.ttf", FontWeight.Normal),
            Font("fonts/bricolage_grotesque_medium.ttf", FontWeight.Medium),
            Font("fonts/bricolage_grotesque_semibold.ttf", FontWeight.SemiBold),
            Font("fonts/bricolage_grotesque_bold.ttf", FontWeight.Bold),
        )

    /** The family [font] names: Bricolage, or the device face for System. */
    fun family(font: UiFont): FontFamily =
        when (font) {
            UiFont.Bricolage -> bricolage
            UiFont.System -> FontFamily.Default
        }
}

/** What a window needs of a surface: whether its bar icons are dark and the page color behind the content. */
internal data class SystemBarsSpec(
    val darkIcons: Boolean,
    val windowBackground: Int,
) {
    companion object {
        /** The spec of [surface]: dark icons on a page whose background is light. */
        fun of(surface: SurfaceTokens): SystemBarsSpec {
            val shifted =
                moe.boundless.core.model.design.Argb
                    .luminance(surface.background) + LUMINANCE_OFFSET
            return SystemBarsSpec(darkIcons = shifted * shifted > LIGHT_PAGE_THRESHOLD, windowBackground = surface.background)
        }

        private const val LIGHT_PAGE_THRESHOLD = 0.15
        private const val LUMINANCE_OFFSET = 0.05
    }
}
