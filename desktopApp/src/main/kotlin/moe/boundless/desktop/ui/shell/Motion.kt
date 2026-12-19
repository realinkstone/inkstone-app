package moe.boundless.desktop.ui.shell

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.ptr.IntByReference
import kotlinx.coroutines.delay
import moe.boundless.desktop.platform.HostOs

/** True when the reader asked for no motion: the Reduce visual effects setting, or Windows with its animation effects turned off. */
internal val LocalReduceMotion = staticCompositionLocalOf { false }

/** The times and curves of the window's motion, so every part of the shell moves to the same beat. */
internal object Motion {
    /** A page sliding over the tabs or over another page, and back. */
    const val PAGE_MS = 280

    /** The reader opening or closing: it rushes in from slightly too close, as on Android and the Mac. */
    const val WHOOSH_MS = 320

    /** A plain fade, the page change under Reduce Motion. */
    const val FADE_MS = 140

    /** A tab's page arriving after a tab switch. */
    const val TAB_ENTER_MS = 180

    /** The sidebar folding to its rail and unfolding. */
    const val SIDEBAR_MS = 240

    /** The ink and the hover wash following the pointer. */
    const val HOVER_MS = 120

    /** The easing of every slide: a fast start that settles, the kit's own. */
    val Standard = FastOutSlowInEasing

    /** The easing of the reader's rush, a camera pushing through. */
    val Whoosh = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
}

/** What Windows says about motion and about the wheel, read through `SystemParametersInfo`. Every read falls back to the kind answer. */
internal object SystemMotion {
    private interface User32Spi : Library {
        // The name is the one the native library exports, so it cannot follow the naming rule.
        @Suppress("ktlint:standard:function-naming")
        fun SystemParametersInfoW(
            action: Int,
            param: Int,
            value: IntByReference,
            winIni: Int,
        ): Boolean
    }

    private val api: User32Spi? by lazy {
        if (HostOs.current == HostOs.Windows) runCatching { Native.load("user32", User32Spi::class.java) }.getOrNull() else null
    }

    private fun read(
        action: Int,
        fallback: Int,
    ): Int {
        val spi = api ?: return fallback
        val out = IntByReference(fallback)
        return runCatching { if (spi.SystemParametersInfoW(action, 0, out, 0)) out.value else fallback }.getOrDefault(fallback)
    }

    /** Whether Windows shows animation effects (Settings, Accessibility, Visual effects). False means the reader wants no motion. */
    fun animationsEnabled(): Boolean = read(SPI_GETCLIENTAREAANIMATION, 1) != 0

    /** The lines one wheel notch scrolls (Settings, Mouse), 3 unless changed. 0 means the reader chose a page at a time. */
    fun wheelLines(): Int = read(SPI_GETWHEELSCROLLLINES, DEFAULT_WHEEL_LINES).coerceIn(0, MAX_WHEEL_LINES)

    private const val SPI_GETCLIENTAREAANIMATION = 0x1042
    private const val SPI_GETWHEELSCROLLLINES = 0x0068
    private const val DEFAULT_WHEEL_LINES = 3
    private const val MAX_WHEEL_LINES = 100
}

private const val MOTION_POLL_MILLIS = 3_000L

/** Whether the system turned animations off, checked now and every few seconds, so a change in Settings shows without a restart. */
@Composable
internal fun rememberSystemMotionReduced(): Boolean {
    var reduced by remember { mutableStateOf(!SystemMotion.animationsEnabled()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(MOTION_POLL_MILLIS)
            reduced = !SystemMotion.animationsEnabled()
        }
    }
    return reduced
}
