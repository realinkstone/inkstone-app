package moe.boundless.kmp.reader.comic

import android.content.ComponentCallbacks2
import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.images.ImageDescrambleGateway
import moe.boundless.core.images.ImageRequestResolver
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.data.translation.PageTranslationService
import moe.boundless.data.upscale.UpscaleService
import moe.boundless.feature.reader.ComicBook
import moe.boundless.feature.reader.ReaderAutoScroll
import moe.boundless.feature.reader.ReaderCommandRequest
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderLanding
import moe.boundless.feature.reader.platform.ReaderDevice
import moe.boundless.feature.reader.translation.TranslationUi
import moe.boundless.kmp.R
import moe.boundless.kmp.reader.chrome.BottomInsets
import moe.boundless.kmp.reader.common.ChapterPullOverlay
import moe.boundless.kmp.reader.common.ReaderPalette
import moe.boundless.kmp.reader.common.readerTag
import moe.boundless.kmp.reader.platform.readerImageLoader
import moe.boundless.kmp.ui.MintHost
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintType
import org.koin.mp.KoinPlatform

/**
 * The comic body (design 17.8): a long strip or a pager of page pictures, drawn by views because a 400 page strip with 4x zoom needs
 * recycling and a view cache the app controls (ADR 0016). The views draw and scroll; the holder decides. The body sends what the
 * views measure (`ComicViewport`, `PageDecoded`, `Tap`, `PagedOverscroll`, `PullReleased`, `TouchingPages`) and performs each
 * command once, answering with `CommandHandled`. The zoom buttons and the pull hint are Compose over the views, because they change
 * with the finger and are Material surfaces that may fade.
 */
@Composable
internal fun ComicReaderBody(
    book: ComicBook,
    settings: ComicReaderSettings,
    command: ReaderCommandRequest?,
    autoScroll: ReaderAutoScroll,
    chromeVisible: Boolean,
    onEvent: (ReaderEvent) -> Unit,
    modifier: Modifier = Modifier,
    translation: TranslationUi = TranslationUi(),
    intoCutout: Boolean = false,
    resume: ReaderLanding? = null,
) {
    val context = LocalContext.current
    val loader = readerImageLoader()
    val deps =
        remember(loader) {
            val koin = KoinPlatform.getKoin()
            // The resolver reads the saved session, so it is asked for when a page needs it and not while the body is composed.
            ComicDeps(
                imageLoader = loader,
                resolver = lazy { koin.get<ImageRequestResolver>() },
                gateway = lazy { koin.get<ImageDescrambleGateway>() },
                dispatchers = koin.get<DispatcherProvider>(),
                device = koin.get<ReaderDevice>(),
                translation = koin.getOrNull<PageTranslationService>(),
                upscaler = koin.getOrNull<UpscaleService>(),
            )
        }
    val latestEvent by rememberUpdatedState(onEvent)
    val overlay = remember { ComicOverlayState() }
    val renderer = remember(deps) { ComicRenderer(context, deps, overlay) { event -> latestEvent(event) } }
    DisposableEffect(renderer) { onDispose { renderer.release() } }
    // Short of memory the kept tall pages and the decoded tiles go, so the system does not take the reader down for them.
    DisposableEffect(renderer, context) {
        val callbacks =
            object : ComponentCallbacks2 {
                override fun onTrimMemory(level: Int) {
                    if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) renderer.trimMemory()
                }

                override fun onConfigurationChanged(newConfig: Configuration) = Unit

                @Deprecated("Replaced by onTrimMemory.")
                override fun onLowMemory() = renderer.trimMemory()
            }
        context.registerComponentCallbacks(callbacks)
        onDispose { context.unregisterComponentCallbacks(callbacks) }
    }
    val strip = settings.readingMode.isLongStrip
    val background = MaterialTheme.colorScheme.background.toArgb()
    val foreground = MaterialTheme.colorScheme.onBackground.toArgb()
    val cutout = CutoutInsets.keeping(intoCutout, rememberCutoutInsets())
    Box(modifier.fillMaxSize()) {
        AndroidView(
            factory = { renderer.root },
            update = {
                renderer.update(
                    ComicInput(book, settings, command, autoScroll, chromeVisible, background, foreground, translation, cutout, resume),
                )
            },
            modifier = Modifier.fillMaxSize().readerTag(ComicTags.body(strip)),
        )
        PullHint(overlay)
        if (!strip && settings.zoomButtons) {
            ZoomButtons(
                state = overlay.zoom,
                chromeVisible = chromeVisible,
                onZoomIn = { renderer.zoomStep(zoomIn = true) },
                onZoomOut = { renderer.zoomStep(zoomIn = false) },
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
}

// The display cutout as the window reports it now: the sides of a camera hole in landscape, the top of a notch in portrait.
@Composable
private fun rememberCutoutInsets(): CutoutInsets {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val cutout = WindowInsets.displayCutout
    return CutoutInsets(
        left = cutout.getLeft(density, direction),
        top = cutout.getTop(density),
        right = cutout.getRight(density, direction),
        bottom = cutout.getBottom(density),
    )
}

// The pill is drawn from state the renderer writes while the finger moves, and only this function reads it.
@Composable
private fun PullHint(overlay: ComicOverlayState) {
    ChapterPullOverlay(
        state = overlay.pull,
        vertical = overlay.pullVertical,
        reverse = overlay.pullReverse,
        chapterLabel = overlay.pullLabel,
        colors = ReaderPalette.colors(ReaderPalette.comicTone),
    )
}

/**
 * Plus and minus for the page on screen, 46 dp round Material buttons at the trailing edge. Each dims at its limit (0.8x, or 1x with
 * Disable Zoom Out, and 4x), and the pair is at half opacity while the controls are hidden, because a Material surface may fade.
 */
@Composable
internal fun ZoomButtons(
    state: ZoomButtonState,
    chromeVisible: Boolean,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MintHost {
        Column(
            modifier = modifier.windowInsetsPadding(BottomInsets).padding(end = 13.dp).alpha(ZoomLimits.buttonAlpha(chromeVisible)),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ZoomDisc("+", stringResource(R.string.reader_comic_zoom_in), state.canZoomIn, ComicTags.ZOOM_IN, onZoomIn)
            ZoomDisc("\u2212", stringResource(R.string.reader_comic_zoom_out), state.canZoomOut, ComicTags.ZOOM_OUT, onZoomOut)
        }
    }
}

/** A Mint disc with a large sign, dimmed when it can go no further. */
@Composable
private fun ZoomDisc(
    sign: String,
    label: String,
    enabled: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(ZoomLimits.BUTTON_SIZE_DP.dp)
            .readerTag(tag)
            .clip(CircleShape)
            .background(MintColors.Surface, CircleShape)
            .border(1.dp, MintColors.Line, CircleShape)
            .semantics { contentDescription = label }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            sign,
            style = MintType.title(LocalMintFonts.current).copy(color = if (enabled) MintColors.Bone else MintColors.Dim, fontSize = 20.sp),
        )
    }
}
