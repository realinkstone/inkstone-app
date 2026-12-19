package moe.boundless.kmp.reader.platform

import android.content.pm.ActivityInfo
import android.os.Build
import android.view.WindowManager
import androidx.core.view.WindowInsetsControllerCompat
import moe.boundless.core.model.reader.RotationLock
import moe.boundless.feature.reader.rules.WindowPlan

/** The Android constants a [WindowPlan] stands for. Only this mapping is written here: the plan is decided in `feature/reader`. */
internal data class WindowConstants(
    /** Hide the status and navigation bars. */
    val hideBars: Boolean,
    /** A swipe from the edge brings the bars back for a moment and they hide again (sticky immersive). */
    val barsBehavior: Int,
    /** The cutout mode to draw into, or null to leave the one the app had. */
    val cutoutMode: Int?,
    /** `FLAG_KEEP_SCREEN_ON`. */
    val keepScreenOn: Boolean,
    /** A `requestedOrientation` value. */
    val orientation: Int,
)

/** Maps a plan to [WindowConstants]. */
internal object WindowMapping {
    /** [sdk] picks the cutout mode: `ALWAYS` exists from API 30, `SHORT_EDGES` covers a landscape comic before that. */
    fun of(
        plan: WindowPlan,
        sdk: Int = Build.VERSION.SDK_INT,
    ): WindowConstants =
        WindowConstants(
            hideBars = plan.immersive,
            barsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE,
            cutoutMode = if (plan.contentInCutout) cutoutModeFor(sdk) else null,
            keepScreenOn = plan.keepAwake,
            orientation = orientationOf(plan.orientation),
        )

    /** `SHORT_EDGES` before API 30 and `ALWAYS` from it. */
    fun cutoutModeFor(sdk: Int): Int =
        if (sdk >= API_ALWAYS) {
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else {
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

    /** Automatic follows the system rotation lock; the others hold the way up the person chose and may still flip with the sensor. */
    fun orientationOf(lock: RotationLock): Int =
        when (lock) {
            RotationLock.Automatic -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
            RotationLock.Portrait -> ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
            RotationLock.Landscape -> ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE
            RotationLock.PortraitUp -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }

    private const val API_ALWAYS = 30
}
