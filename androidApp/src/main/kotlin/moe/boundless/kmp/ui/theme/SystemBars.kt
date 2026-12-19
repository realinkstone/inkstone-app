package moe.boundless.kmp.ui.theme

import android.graphics.drawable.ColorDrawable
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import moe.boundless.core.model.design.Argb
import moe.boundless.core.model.design.SurfaceTokens
import android.graphics.Color as AndroidColor

/**
 * What the system bars should look like on a surface (the Flutter `systemBarsFor`): transparent bars drawn under the app, status
 * and navigation icons that read on the page, and a true black navigation bar on AMOLED. [windowBackground] is the page color
 * the window shows before and behind Compose, so an overscroll or a resize never flashes the manifest theme.
 */
@Immutable
internal data class SystemBarsSpec(
    /** Whether the bar icons are dark, which they are on a light page. */
    val darkIcons: Boolean,
    /** The status bar color: transparent. */
    val statusBarColor: Int,
    /** The navigation bar color: transparent, or black on AMOLED. */
    val navigationBarColor: Int,
    /** The window background, the page color. */
    val windowBackground: Int,
) {
    /** The bar styles that [enableEdgeToEdge] takes. */
    fun statusBarStyle(): SystemBarStyle = styleOf(statusBarColor)

    /** The navigation bar style. */
    fun navigationBarStyle(): SystemBarStyle = styleOf(navigationBarColor)

    // Both scrims get the same color, so no path of enableEdgeToEdge swaps in a gray one over a transparent bar.
    private fun styleOf(color: Int): SystemBarStyle = if (darkIcons) SystemBarStyle.light(color, color) else SystemBarStyle.dark(color)

    /** Building a spec. */
    companion object {
        // The Flutter estimateBrightnessForColor threshold: a page is light when (luminance + 0.05) squared is over this.
        private const val LIGHT_PAGE_THRESHOLD = 0.15
        private const val LUMINANCE_OFFSET = 0.05

        /** The spec of [surface]. */
        fun of(surface: SurfaceTokens): SystemBarsSpec {
            val amoled = surface.background == Argb.BLACK
            return SystemBarsSpec(
                darkIcons = isLightPage(surface.background),
                statusBarColor = AndroidColor.TRANSPARENT,
                navigationBarColor = if (amoled) Argb.BLACK else AndroidColor.TRANSPARENT,
                windowBackground = surface.background,
            )
        }

        private fun isLightPage(background: Int): Boolean {
            val shifted = Argb.luminance(background) + LUMINANCE_OFFSET
            return shifted * shifted > LIGHT_PAGE_THRESHOLD
        }
    }
}

/**
 * Applies [spec] to the activity's window: edge to edge, the icon contrast, the bar colors and the window background. It runs
 * when the spec changes and not per frame. Nothing happens without an activity, as in a preview.
 */
@Composable
internal fun SystemBars(spec: SystemBarsSpec) {
    val activity = LocalActivity.current as? ComponentActivity
    DisposableEffect(activity, spec) {
        activity?.let {
            it.enableEdgeToEdge(statusBarStyle = spec.statusBarStyle(), navigationBarStyle = spec.navigationBarStyle())
            it.window.setBackgroundDrawable(ColorDrawable(spec.windowBackground))
        }
        onDispose {}
    }
}
