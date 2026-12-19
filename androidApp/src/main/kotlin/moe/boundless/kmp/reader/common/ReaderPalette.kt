package moe.boundless.kmp.reader.common

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import moe.boundless.core.model.reader.luminanceOf

/** Which way the reader chrome is drawn over a page: [Light] has dark ink on a light surface, [Dark] light ink on a dark one. */
internal enum class ChromeTone {
    Light,
    Dark,
}

/** The colours of the chrome in one tone. [onSurfaceMuted] is the main ink faded, not a gray. */
@Immutable
internal data class ReaderChromeColors(
    val surface: Color,
    val onSurface: Color,
    val onSurfaceMuted: Color,
    val outline: Color,
    val outlineStrong: Color,
)

/**
 * The chrome tone rule and its colours. The novel chrome follows the page behind it: light when the page luminance is above
 * [LIGHT_ABOVE]. The comic chrome is always the dark tone, as in the Flutter reader. The surfaces are plain Material 3 ones: on
 * Android the chrome is not glass, so it may fade as a whole.
 */
internal object ReaderPalette {
    /** A page brighter than this gets the light tone. */
    const val LIGHT_ABOVE: Double = 0.35

    private const val MUTED_ALPHA = 0.72f

    /** The tone of the comic chrome, whatever the page. */
    val comicTone: ChromeTone = ChromeTone.Dark

    /** The tone over a page painted [pageArgb]. */
    fun toneOver(pageArgb: Int): ChromeTone = if (luminanceOf(pageArgb) > LIGHT_ABOVE) ChromeTone.Light else ChromeTone.Dark

    /** The colours of [tone]. */
    fun colors(tone: ChromeTone): ReaderChromeColors = if (tone == ChromeTone.Light) Light else Dark

    private val Light: ReaderChromeColors =
        lightColorScheme().let { scheme ->
            ReaderChromeColors(
                surface = scheme.surfaceContainerHigh,
                onSurface = scheme.onSurface,
                onSurfaceMuted = scheme.onSurface.copy(alpha = MUTED_ALPHA),
                outline = scheme.outlineVariant,
                outlineStrong = scheme.outline,
            )
        }

    private val Dark: ReaderChromeColors =
        darkColorScheme().let { scheme ->
            ReaderChromeColors(
                surface = scheme.surfaceContainerHigh,
                onSurface = scheme.onSurface,
                onSurfaceMuted = scheme.onSurface.copy(alpha = MUTED_ALPHA),
                outline = scheme.outlineVariant,
                outlineStrong = scheme.outline,
            )
        }
}
