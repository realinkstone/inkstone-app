package moe.boundless.kmp

import android.app.Activity
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.ViewGroup
import kotlin.math.abs

/**
 * Asks the display for a refresh rate. The default is the panel's highest at its current resolution, so the chrome and the scroll run
 * at 90 or 120 frames a second where the panel has them; a locked choice asks for the closest rate at or below it. The system still
 * keeps a lower rate when the user capped it in Settings, and it may overrule a request while the battery is low.
 */
internal object HighRefreshRate {
    /** Asks for the highest rate, as the app does from launch. */
    fun request(activity: Activity) = apply(activity, null)

    /** The refresh rates the panel offers at its current resolution, lowest first. Empty when the display cannot be read. */
    fun rates(activity: Activity): List<Float> {
        val display = activity.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY) ?: return emptyList()
        val current = display.mode
        return display.supportedModes
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
            .map { it.refreshRate }
            .distinct()
            .sorted()
    }

    /** Asks for the mode closest to [target] frames a second, or the highest when [target] is null. */
    fun apply(
        activity: Activity,
        target: Float?,
    ) {
        val display = activity.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY) ?: return
        val current = display.mode
        val same =
            display.supportedModes.filter {
                it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight
            }
        val best =
            (if (target == null) same.maxByOrNull { it.refreshRate } else same.minByOrNull { abs(it.refreshRate - target) }) ?: return
        vote(activity, best.refreshRate)
        val attributes = activity.window.attributes
        if (attributes.preferredDisplayModeId == best.modeId) return
        attributes.preferredDisplayModeId = best.modeId
        activity.window.attributes = attributes
    }

    /**
     * Some skins (MagicOS 8 on Honor) ignore the window's mode request for apps they do not list and keep them at 60 Hz. A frame
     * rate set on a surface goes to the compositor itself, so a one pixel surface that asks for [rate] lifts the whole screen.
     */
    private fun vote(
        activity: Activity,
        rate: Float,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        votedRate = rate
        val root = activity.window.decorView as? ViewGroup ?: return
        val existing = root.findViewWithTag<SurfaceView>(VOTE_TAG)
        if (existing != null) {
            setRate(existing.holder, rate)
            return
        }
        val surface = SurfaceView(activity).also { it.tag = VOTE_TAG }
        // The callback reads the latest rate, so a later choice in Appearance applies without a second surface.
        surface.holder.addCallback(
            object : SurfaceHolder.Callback {
                override fun surfaceCreated(holder: SurfaceHolder) = setRate(holder, votedRate)

                override fun surfaceChanged(
                    holder: SurfaceHolder,
                    format: Int,
                    width: Int,
                    height: Int,
                ) = setRate(holder, votedRate)

                override fun surfaceDestroyed(holder: SurfaceHolder) = Unit
            },
        )
        root.addView(surface, ViewGroup.LayoutParams(1, 1))
    }

    @Volatile
    private var votedRate = 0f

    private fun setRate(
        holder: SurfaceHolder,
        rate: Float,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || !holder.surface.isValid) return
        holder.surface.setFrameRate(rate, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT)
    }

    private const val VOTE_TAG = "inkstone-frame-rate"
}
