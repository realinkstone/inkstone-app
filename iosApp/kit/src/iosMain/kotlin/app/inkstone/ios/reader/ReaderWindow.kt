package app.inkstone.ios.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import moe.boundless.core.model.reader.RotationLock
import moe.boundless.feature.reader.rules.WindowPlan
import platform.UIKit.UIApplication
import platform.UIKit.UIDevice
import platform.UIKit.UIInterfaceOrientationMask
import platform.UIKit.UIInterfaceOrientationMaskAll
import platform.UIKit.UIInterfaceOrientationMaskAllButUpsideDown
import platform.UIKit.UIInterfaceOrientationMaskLandscape
import platform.UIKit.UIInterfaceOrientationMaskPortrait
import platform.UIKit.UIUserInterfaceIdiomPhone
import platform.UIKit.UIViewController
import platform.UIKit.UIWindowScene
import platform.UIKit.UIWindowSceneGeometryPreferencesIOS
import platform.UIKit.setNeedsUpdateOfSupportedInterfaceOrientations

/**
 * What the open reader wants of the window: the status bar and home indicator out of the way, and the turns it allows. SwiftUI decides
 * both for the whole window, so the app shell reads them from here. Main thread only.
 */
internal object ReaderWindowState {
    var immersive: Boolean = false
        private set

    private val phone: Boolean get() = UIDevice.currentDevice.userInterfaceIdiom == UIUserInterfaceIdiomPhone

    // What the app allows with no reader open: an iPad turns every way, a phone every way but upside down.
    private val free: UIInterfaceOrientationMask
        get() = if (phone) UIInterfaceOrientationMaskAllButUpsideDown else UIInterfaceOrientationMaskAll

    var orientations: UIInterfaceOrientationMask = UIInterfaceOrientationMaskAll
        get() = if (locked) field else free
        private set

    private var locked = false

    private val listeners = mutableListOf<(Boolean) -> Unit>()

    fun listen(listener: (Boolean) -> Unit) {
        listeners += listener
        listener(immersive)
    }

    fun immersive(on: Boolean) {
        if (immersive == on) return
        immersive = on
        listeners.toList().forEach { it(on) }
    }

    fun lock(lock: RotationLock) {
        // An iPad ignores the lock, as the shared rules say.
        val mask =
            when {
                !phone -> null
                lock == RotationLock.Portrait || lock == RotationLock.PortraitUp -> UIInterfaceOrientationMaskPortrait
                lock == RotationLock.Landscape -> UIInterfaceOrientationMaskLandscape
                else -> null
            }
        if (mask == null && !locked) return
        if (mask != null && locked && mask == orientations) return
        locked = mask != null
        if (mask != null) orientations = mask
        val scene = scene() ?: return
        scene.keyWindow?.rootViewController?.setNeedsUpdateOfSupportedInterfaceOrientations()
        // Automatic leaves the phone where it is; a lock turns it now.
        if (mask != null) {
            scene.requestGeometryUpdateWithPreferences(
                UIWindowSceneGeometryPreferencesIOS(interfaceOrientations = mask),
                errorHandler = null,
            )
        }
    }

    private fun scene(): UIWindowScene? =
        UIApplication.sharedApplication.connectedScenes.firstOrNull { it is UIWindowScene } as? UIWindowScene

    /** The controller to present a sheet from: the top of what the key window shows. */
    fun presenter(): UIViewController? {
        var top = scene()?.keyWindow?.rootViewController ?: return null
        while (true) top = top.presentedViewController ?: return top
    }
}

/** For the app shell: [onChange] hears whether the open reader wants the status bar and the home indicator hidden. */
public fun observeReaderFullScreen(onChange: (Boolean) -> Unit) {
    ReaderWindowState.listen(onChange)
}

/** For the app shell's supported orientations: the turns the open reader allows, as a UIInterfaceOrientationMask. */
public fun readerOrientations(): ULong = ReaderWindowState.orientations

/** Applies the reader's [plan] to the window while the reader shows: the screen kept awake, full screen and the rotation lock. */
@Composable
internal fun ReaderWindowEffect(plan: WindowPlan?) {
    val awake = plan?.keepAwake == true
    DisposableEffect(awake) {
        UIApplication.sharedApplication.idleTimerDisabled = awake
        onDispose { if (awake) UIApplication.sharedApplication.idleTimerDisabled = false }
    }
    val immersive = plan?.immersive == true
    DisposableEffect(immersive) {
        ReaderWindowState.immersive(immersive)
        onDispose { ReaderWindowState.immersive(false) }
    }
    val orientation = plan?.orientation ?: RotationLock.Automatic
    DisposableEffect(orientation) {
        ReaderWindowState.lock(orientation)
        onDispose { ReaderWindowState.lock(RotationLock.Automatic) }
    }
}
