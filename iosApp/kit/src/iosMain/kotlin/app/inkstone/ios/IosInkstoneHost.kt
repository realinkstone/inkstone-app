package app.inkstone.ios

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.UIKitView
import app.inkstone.ios.video.IosInkVideo
import app.inkstone.ios.video.PlayerView
import app.inkstone.ui.app.DownloadPlace
import app.inkstone.ui.app.InkstoneHost
import app.inkstone.ui.app.LocalCaptionLift
import app.inkstone.ui.app.watch.InkVideo
import io.ktor.client.HttpClient
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ChapterRef
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import okio.FileSystem
import org.koin.compose.koinInject
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSBundle
import platform.Foundation.NSURL
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIDevice
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIInterfaceOrientationMask
import platform.UIKit.UIInterfaceOrientationMaskLandscape
import platform.UIKit.UIInterfaceOrientationMaskPortrait
import platform.UIKit.UIUserInterfaceIdiomPhone
import platform.UIKit.UIViewController
import platform.UIKit.UIWindowScene
import platform.UIKit.UIWindowSceneGeometryPreferencesIOS
import platform.UIKit.popoverPresentationController
import platform.UniformTypeIdentifiers.UTTypeData
import platform.darwin.NSObject

/** What iOS gives the Inkstone screens: pictures, back by swiping from the left edge, the reader, links, files and sharing. */
internal class IosInkstoneHost(
    private val back: IosBack,
    private val controller: () -> UIViewController?,
) : InkstoneHost {
    @Composable
    override fun Image(
        ref: ImageRef?,
        blurred: Boolean,
        modifier: Modifier,
    ) {
        RemoteImage(ref = ref, modifier = modifier, blurred = blurred)
    }

    @Composable
    override fun Logo(
        ref: ImageRef,
        modifier: Modifier,
    ) {
        RemoteImage(ref = ref, modifier = modifier, contentScale = ContentScale.Fit, alignment = Alignment.CenterStart)
    }

    @Composable
    override fun BackHandler(
        enabled: Boolean,
        onBack: () -> Unit,
    ) {
        val current = rememberUpdatedState(onBack)
        val entry = remember { IosBack.Entry { current.value() } }
        entry.enabled = enabled
        DisposableEffect(entry) {
            back.push(entry)
            onDispose { back.remove(entry) }
        }
    }

    @Composable
    override fun Reader(
        chapter: ChapterRef,
        onClose: () -> Unit,
        onSettings: (ReadingSettingsKind) -> Unit,
    ) {
        BackHandler(true, onClose)
        IosReader(chapter = chapter, onClose = onClose, onSettings = onSettings)
    }

    override fun openUrl(url: String) {
        val link = NSURL.URLWithString(url) ?: return
        UIApplication.sharedApplication.openURL(link, options = emptyMap<Any?, Any>(), completionHandler = null)
    }

    @Composable
    override fun rememberFileChooser(onPicked: (String) -> Unit): () -> Unit {
        val picked = rememberUpdatedState(onPicked)
        val delegate = remember { PickerDelegate { picked.value(it) } }
        return remember(delegate) {
            {
                val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeData), asCopy = true)
                picker.delegate = delegate
                controller()?.presentViewController(picker, animated = true, completion = null)
            }
        }
    }

    @OptIn(ExperimentalForeignApi::class)
    override fun shareFile(
        path: String,
        name: String,
    ) {
        val file = NSURL.fileURLWithPath(path)
        val sheet = UIActivityViewController(activityItems = listOf(file), applicationActivities = null)
        val presenter = controller() ?: return
        // On iPad the sheet is a popover and needs somewhere to point, or UIKit stops the app.
        sheet.popoverPresentationController?.let { popover ->
            popover.sourceView = presenter.view
            popover.sourceRect = presenter.view.bounds.useContents { CGRectMake(size.width / 2, size.height / 2, 1.0, 1.0) }
        }
        presenter.presentViewController(sheet, animated = true, completion = null)
    }

    @Composable
    override fun rememberVideo(): InkVideo? {
        val client = koinInject<HttpClient>()
        val scope = rememberCoroutineScope()
        val video = remember { IosInkVideo(client, scope) }
        DisposableEffect(video) { onDispose { video.stop() } }
        return video
    }

    @Composable
    override fun VideoSurface(
        video: InkVideo,
        modifier: Modifier,
        fill: Boolean,
    ) {
        val player = video as? IosInkVideo ?: return
        WatchingLandscape()
        val cue by player.cue.collectAsState()
        Box(modifier.background(Color.Black)) {
            UIKitView(
                factory = { PlayerView(player.player).also { player.routePicker = it.routes } },
                modifier = Modifier.fillMaxSize(),
                update = { it.fill = fill },
                onRelease = { if (player.routePicker === it.routes) player.routePicker = null },
            )
            cue?.let { words ->
                BasicText(
                    words,
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 40.dp + LocalCaptionLift.current, start = 32.dp, end = 32.dp)
                            .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    style = TextStyle(color = Color.White, fontSize = 19.sp, textAlign = TextAlign.Center, lineHeight = 25.sp),
                )
            }
        }
    }

    // Covers, reader pages and scratch files: all of it comes back from the network or the downloads when needed.
    private val cacheFolders get() = listOf(IosPaths.images, IosPaths.readerPages, IosPaths.scratch)

    override suspend fun cacheBytes(): Long? =
        withContext(Dispatchers.IO) {
            cacheFolders.sumOf { folder ->
                FileSystem.SYSTEM.listRecursively(folder).sumOf { FileSystem.SYSTEM.metadataOrNull(it)?.size ?: 0L }
            }
        }

    override suspend fun clearCache() {
        withContext(Dispatchers.IO) {
            cacheFolders.forEach { folder ->
                FileSystem.SYSTEM.list(folder).forEach { runCatching { FileSystem.SYSTEM.deleteRecursively(it) } }
            }
        }
    }

    override fun appVersion(): String? = NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String

    override fun downloadPlaces(): List<DownloadPlace> =
        listOf(DownloadPlace(IosPaths.downloads.toString(), "On this iPhone", "In the Files app, under On My iPhone, Inkstone"))
}

/** The back steps of the open screens, newest last. A swipe from the left edge runs the newest one that is on. */
internal class IosBack {
    class Entry(
        val run: () -> Unit,
    ) {
        var enabled: Boolean = true
    }

    private val entries = mutableStateListOf<Entry>()

    val canGoBack: Boolean get() = entries.any { it.enabled }

    fun push(entry: Entry) {
        entries.add(entry)
    }

    fun remove(entry: Entry) {
        entries.remove(entry)
    }

    fun goBack(): Boolean {
        val top = entries.lastOrNull { it.enabled } ?: return false
        top.run()
        return true
    }
}

// The picker hands back a copy in the app's own temporary folder, so the path stays readable after it closes.
@OptIn(ExperimentalForeignApi::class)
private class PickerDelegate(
    private val onPicked: (String) -> Unit,
) : NSObject(),
    UIDocumentPickerDelegateProtocol {
    override fun documentPicker(
        controller: UIDocumentPickerViewController,
        didPickDocumentsAtURLs: List<*>,
    ) {
        (didPickDocumentsAtURLs.firstOrNull() as? NSURL)?.path?.let(onPicked)
    }
}

// On a phone the picture turns sideways while it shows and the screen stays awake, as the Android app does; back upright after.
@Composable
private fun WatchingLandscape() {
    DisposableEffect(Unit) {
        val phone = UIDevice.currentDevice.userInterfaceIdiom == UIUserInterfaceIdiomPhone
        UIApplication.sharedApplication.idleTimerDisabled = true
        if (phone) turn(UIInterfaceOrientationMaskLandscape)
        onDispose {
            UIApplication.sharedApplication.idleTimerDisabled = false
            if (phone) turn(UIInterfaceOrientationMaskPortrait)
        }
    }
}

private fun turn(orientations: UIInterfaceOrientationMask) {
    val scene = UIApplication.sharedApplication.connectedScenes.firstOrNull { it is UIWindowScene } as? UIWindowScene ?: return
    scene.requestGeometryUpdateWithPreferences(
        UIWindowSceneGeometryPreferencesIOS(interfaceOrientations = orientations),
        errorHandler = null,
    )
}
