package app.inkstone.ios

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ComposeUIViewController
import app.inkstone.ios.platform.IosLockOverlay
import app.inkstone.ui.app.InkstoneApp
import moe.boundless.feature.shell.AppLinkRequests
import org.koin.mp.KoinPlatform
import platform.UIKit.UIViewController

/** The one screen of the iPhone app: Inkstone's Compose UI, with the object graph started before it draws. */
@OptIn(ExperimentalComposeUiApi::class)
@Suppress("FunctionName", "unused")
public fun MainViewController(): UIViewController {
    IosGraph.start()
    var self: UIViewController? = null
    val back = IosBack()
    val host = IosInkstoneHost(back) { self }
    self =
        // Compose 1.12's separate render thread keeps its own pool of screen surfaces, and can hold the main thread for up to a second
        // waiting for one (JetBrains CMP-11097). The system's own Metal layer does neither.
        ComposeUIViewController(configure = { parallelRendering = false }) {
            Box(Modifier.fillMaxSize()) {
                IosLockOverlay {
                    InkstoneApp(host = host, dark = isSystemInDarkTheme())
                    BackEdge(back)
                }
            }
        }
    return self
}

// A thin strip on the left edge turns a swipe to the right into a back step, as iOS apps do.
@androidx.compose.runtime.Composable
private fun BackEdge(back: IosBack) {
    if (!back.canGoBack) return
    val travelled = remember { floatArrayOf(0f) }
    Box(
        Modifier
            .width(EDGE_WIDTH.dp)
            .fillMaxHeight()
            .pointerInput(back) {
                detectHorizontalDragGestures(
                    onDragStart = { travelled[0] = 0f },
                    onHorizontalDrag = { _, amount -> travelled[0] += amount },
                    onDragEnd = { if (travelled[0] > SWIPE_PX * density) back.goBack() },
                )
            },
    )
}

private const val EDGE_WIDTH = 20
private const val SWIPE_PX = 60

/** Hands a link the system opened the app with (inkstone://addrepo?url=..., from the website's Add to Inkstone button) to the app. */
@Suppress("unused")
public fun openLink(text: String) {
    IosGraph.start()
    KoinPlatform.getKoin().get<AppLinkRequests>().offer(text)
}
