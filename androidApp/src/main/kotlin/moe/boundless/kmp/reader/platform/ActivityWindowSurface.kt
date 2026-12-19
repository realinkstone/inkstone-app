package moe.boundless.kmp.reader.platform

import android.app.Activity
import android.graphics.Color
import android.os.Build
import android.view.WindowManager
import androidx.annotation.RequiresApi
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/**
 * [ReaderWindowSurface] over an activity's window. It remembers what the window had when it was made (the app draws edge to edge, so
 * the bars were shown and transparent) and [restore] puts that back. The bar colours are made transparent whenever the plan is
 * applied: the reader draws under both bars, and an OEM skin that repaints a re-shown status bar with nothing themed paints a solid
 * black block, which transparent colours turn into the page underneath.
 */
@Suppress("DEPRECATION")
internal class ActivityWindowSurface(
    private val activity: Activity,
) : ReaderWindowSurface {
    private val window = activity.window
    private val controller = WindowCompat.getInsetsController(window, window.decorView)
    private val originalBehavior = controller.systemBarsBehavior
    private val originalOrientation = activity.requestedOrientation
    private val originalStatusColor = window.statusBarColor
    private val originalNavigationColor = window.navigationBarColor
    private val originalContrast = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced else false
    private val originalCutout =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) window.attributes.layoutInDisplayCutoutMode else null

    override fun applyBars(
        hide: Boolean,
        behavior: Int,
    ) {
        // Every setter below can ask the window for a pass, so a plan change that only toggles the bars sets none of them again.
        if (window.statusBarColor != Color.TRANSPARENT) window.statusBarColor = Color.TRANSPARENT
        if (window.navigationBarColor != Color.TRANSPARENT) window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && window.isNavigationBarContrastEnforced) {
            window.isNavigationBarContrastEnforced = false
        }
        if (controller.systemBarsBehavior != behavior) controller.systemBarsBehavior = behavior
        if (hide) controller.hide(WindowInsetsCompat.Type.systemBars()) else controller.show(WindowInsetsCompat.Type.systemBars())
    }

    override fun applyCutout(mode: Int?) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        setCutout(mode ?: originalCutout ?: return)
    }

    override fun applyKeepScreenOn(on: Boolean) {
        // Window.setFlags always dispatches a change of the window attributes, a relayout that shows as a stutter when the chrome moves.
        val held = window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0
        if (held == on) return
        if (on) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    override fun applyOrientation(orientation: Int) {
        if (activity.requestedOrientation != orientation) activity.requestedOrientation = orientation
    }

    override fun restore() {
        controller.show(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior = originalBehavior
        window.statusBarColor = originalStatusColor
        window.navigationBarColor = originalNavigationColor
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = originalContrast
        applyCutout(null)
        applyOrientation(originalOrientation)
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun setCutout(mode: Int) {
        val attributes = window.attributes
        if (attributes.layoutInDisplayCutoutMode != mode) {
            attributes.layoutInDisplayCutoutMode = mode
            window.attributes = attributes
        }
    }
}
