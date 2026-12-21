package moe.boundless.desktop.ui.inkstone

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkstone.ui.app.DownloadPlace
import app.inkstone.ui.app.InkstoneApp
import app.inkstone.ui.app.InkstoneHost
import app.inkstone.ui.app.LocalCaptionLift
import app.inkstone.ui.app.watch.InkVideo
import app.web.inkstone.desktop.video.LibMpv
import app.web.inkstone.desktop.video.MpvInkVideo
import app.web.inkstone.desktop.video.VideoFrames
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ChapterRef
import moe.boundless.desktop.platform.DesktopPaths
import moe.boundless.desktop.platform.ExternalLinks
import moe.boundless.desktop.platform.LocalWindowFrame
import moe.boundless.desktop.ui.RemoteImage
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.Navigator
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.desktop.ui.reader.ReaderScreen
import moe.boundless.desktop.video.AvBridge
import moe.boundless.desktop.video.DesktopInkVideo
import moe.boundless.desktop.video.cast.CastingInkVideo
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.ui.app.LocalCoverPixels
import org.koin.compose.KoinContext
import org.koin.core.Koin
import java.awt.FileDialog
import java.awt.Frame
import java.nio.file.Path
import app.inkstone.ui.ink.face.LocalCoverPixels as InkCoverPixels

/** The Inkstone screens in the desktop window, over the desktop's own object graph. */
@Composable
internal fun InkstoneDesktop(
    koin: Koin,
    paths: DesktopPaths,
) {
    val host = remember(paths) { DesktopInkstoneHost(paths) }
    // The desktop graph is a local Koin app, not the global one, so the screens are handed it here.
    @Suppress("DEPRECATION")
    KoinContext(koin) {
        InkstoneApp(host = host, dark = isSystemInDarkTheme())
    }
}

/** Desktop pieces for the Inkstone screens: covers, Escape for back, the desktop reader, the browser and file dialogs. */
internal class DesktopInkstoneHost(
    private val paths: DesktopPaths,
) : InkstoneHost {
    @Composable
    override fun Image(
        ref: ImageRef?,
        blurred: Boolean,
        modifier: Modifier,
    ) {
        // The loader reports the pixels it decoded to the old local; Inkstone's face finder listens on its own.
        val report = InkCoverPixels.current
        CompositionLocalProvider(LocalCoverPixels provides report) {
            RemoteImage(ref = ref, modifier = modifier, contentScale = ContentScale.Crop, blurred = blurred)
        }
    }

    @Composable
    override fun Logo(
        ref: ImageRef,
        modifier: Modifier,
    ) {
        RemoteImage(ref = ref, modifier = modifier, contentScale = ContentScale.Fit, surface = false, alignment = Alignment.CenterStart)
    }

    @Composable
    override fun BackHandler(
        enabled: Boolean,
        onBack: () -> Unit,
    ) {
        moe.boundless.desktop.ui
            .BackHandler(enabled, onBack)
    }

    @Composable
    override fun Reader(
        chapter: ChapterRef,
        onClose: () -> Unit,
        onSettings: (ReadingSettingsKind) -> Unit,
    ) {
        // The desktop reader closes by popping its navigator, so it gets one of its own and an empty stack means closed.
        val route = remember(chapter) { Route.Reader(chapter.series.sourceId, chapter.series.mangaId, chapter.chapterId) }
        val navigator = remember(route) { Navigator().apply { push(route) } }
        LaunchedEffect(navigator) {
            snapshotFlow { navigator.top }.collect { top ->
                when {
                    top == null -> {
                        onClose()
                    }

                    // The reader's settings open in Inkstone's Settings; nothing else opens over the reader.
                    top != route -> {
                        navigator.pop()
                        when (top) {
                            is Route.ReadingSettings -> {
                                onSettings(ReadingSettingsKind.entries.firstOrNull { it.name == top.kind } ?: ReadingSettingsKind.General)
                            }

                            Route.TextReplacement -> {
                                onSettings(ReadingSettingsKind.Novels)
                            }

                            else -> {}
                        }
                    }
                }
            }
        }
        CompositionLocalProvider(LocalNavigator provides navigator) { ReaderScreen(route) }
    }

    @Composable
    override fun rememberVideo(): InkVideo? {
        // AVPlayer plays here on a Mac and libmpv on Windows and Linux; every desktop can also send the video to a TV on the network.
        val scope = rememberCoroutineScope()
        val video =
            remember {
                val local = localPlayer(scope)
                CastingInkVideo(local, scope, if (local == null) LibMpv.missing else null)
            }
        DisposableEffect(video) { onDispose { video.close() } }
        return video
    }

    // A Mac uses AVPlayer unless INKSTONE_VIDEO=mpv asks for libmpv, and falls back to libmpv when AVPlayer is missing.
    private fun localPlayer(scope: CoroutineScope): InkVideo? {
        val av = AvBridge.instance
        if (av != null && !LibMpv.preferredOnMac) return DesktopInkVideo(av, scope)
        LibMpv.instance?.let { return MpvInkVideo(it) }
        LibMpv.loadError?.let { System.err.println("No video player here: $it") }
        return av?.let { DesktopInkVideo(it, scope) }
    }

    @Composable
    override fun VideoSurface(
        video: InkVideo,
        modifier: Modifier,
        fill: Boolean,
    ) {
        val player = (video as? CastingInkVideo)?.local as? VideoFrames ?: video as? VideoFrames ?: return
        // A new frame is asked for once per display frame; drawing reads the counter so only the canvas redraws.
        var tick by remember { mutableLongStateOf(0L) }
        var picture by remember { mutableStateOf<ImageBitmap?>(null) }
        LaunchedEffect(player) {
            while (true) {
                withFrameNanos { tick = it }
                picture = player.frame()
            }
        }
        val cue by player.cue.collectAsState()
        Box(modifier.background(Color.Black).onSizeChanged { player.viewWidth(it.width) }) {
            Canvas(Modifier.fillMaxSize().clipToBounds()) {
                @Suppress("UNUSED_EXPRESSION")
                tick
                val frame = picture ?: return@Canvas
                // Fit shows the whole frame with bars; fill covers the window and the edges that run over are cut.
                val across = size.width / frame.width
                val down = size.height / frame.height
                val scale = if (fill) maxOf(across, down) else minOf(across, down)
                val w = frame.width * scale
                val h = frame.height * scale
                drawImage(
                    frame,
                    dstOffset = IntOffset(((size.width - w) / 2).toInt(), ((size.height - h) / 2).toInt()),
                    dstSize = IntSize(w.toInt(), h.toInt()),
                    filterQuality = FilterQuality.Medium,
                )
            }
            cue?.let { words ->
                BasicText(
                    words,
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 64.dp + LocalCaptionLift.current, start = 48.dp, end = 48.dp)
                            .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    style = TextStyle(color = Color.White, fontSize = 22.sp, textAlign = TextAlign.Center, lineHeight = 28.sp),
                )
            }
        }
    }

    @Composable
    override fun fullscreenSwitch(): Pair<Boolean, () -> Unit>? {
        val frame = LocalWindowFrame.current
        return frame.fullscreen to frame::toggleFullscreen
    }

    override fun openUrl(url: String) {
        ExternalLinks.browse(url)
    }

    @Composable
    override fun rememberFileChooser(onPicked: (String) -> Unit): () -> Unit =
        remember(onPicked) {
            {
                val dialog = FileDialog(null as Frame?, "Choose a file", FileDialog.LOAD)
                dialog.isVisible = true
                val name = dialog.file
                if (name != null) onPicked(Path.of(dialog.directory, name).toString())
            }
        }

    // There is no share sheet on a desktop: the file is shown in its folder instead.
    override fun shareFile(
        path: String,
        name: String,
    ) {
        Path.of(path).parent?.let(ExternalLinks::open)
    }

    // Covers, reader pages and shared copies: they come back from the network or the downloads when needed.
    private val cacheFolders get() = listOf("images", "reader_pages", "reader_share").map { paths.cacheDirectory.resolve(it).toFile() }

    override suspend fun cacheBytes(): Long? =
        withContext(Dispatchers.IO) { cacheFolders.sumOf { f -> f.walkBottomUp().filter { it.isFile }.sumOf { it.length() } } }

    override suspend fun clearCache() {
        withContext(Dispatchers.IO) { cacheFolders.forEach { f -> f.listFiles()?.forEach { it.deleteRecursively() } } }
    }

    override fun downloadPlaces(): List<DownloadPlace> =
        listOf(DownloadPlace(paths.downloadsDirectory.toString(), "Inkstone folder", "In the app's own data folder"))

    // Inkstone's own updates, started with the window (see DesktopAppUpdates).
    override fun appVersion(): String = moe.boundless.desktop.app.DesktopBuild.VERSION

    override fun appUpdates(): app.inkstone.ui.app.update.AppUpdates? = moe.boundless.desktop.update.DesktopAppUpdates.current
}
