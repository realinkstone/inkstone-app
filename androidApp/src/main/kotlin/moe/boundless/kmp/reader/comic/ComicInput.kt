package moe.boundless.kmp.reader.comic

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import coil3.ImageLoader
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.images.ImageDescrambleGateway
import moe.boundless.core.images.ImageRequestResolver
import moe.boundless.core.model.reader.ChapterPullState
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.data.translation.PageTranslationService
import moe.boundless.data.upscale.UpscaleService
import moe.boundless.feature.reader.ComicBook
import moe.boundless.feature.reader.ReaderAutoScroll
import moe.boundless.feature.reader.ReaderCommandRequest
import moe.boundless.feature.reader.ReaderLanding
import moe.boundless.feature.reader.platform.ReaderDevice
import moe.boundless.feature.reader.translation.TranslationUi

/** Everything the composable hands the renderer on each composition. */
internal class ComicInput(
    val book: ComicBook,
    val settings: ComicReaderSettings,
    val command: ReaderCommandRequest?,
    val autoScroll: ReaderAutoScroll,
    val chromeVisible: Boolean,
    /** The theme's colours, for the reader backgrounds that follow it. */
    val themeBackground: Int,
    val themeForeground: Int,
    /** Which pages Live Translation shows translated. */
    val translation: TranslationUi = TranslationUi(),
    /** The room the pages leave for a display cutout they may not draw into. */
    val cutout: CutoutInsets = CutoutInsets.None,
    /** Where a renderer made again over an open reader lands when the book has no landing (`ResumeLanding`). */
    val resume: ReaderLanding? = null,
)

/** The pixels of a display cutout on each side of the window. */
internal data class CutoutInsets(
    val left: Int = 0,
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0,
) {
    companion object {
        val None = CutoutInsets()

        /** What the pages keep clear of: nothing while they may draw into the cutout ([intoCutout]), else the cutout [raw]. */
        fun keeping(
            intoCutout: Boolean,
            raw: CutoutInsets,
        ): CutoutInsets = if (intoCutout) None else raw
    }
}

/** What the renderer needs from the app, resolved once: the reader's loader and the seams the page loader reads. */
internal class ComicDeps(
    val imageLoader: ImageLoader,
    val resolver: Lazy<ImageRequestResolver>,
    val gateway: Lazy<ImageDescrambleGateway>,
    val dispatchers: DispatcherProvider,
    val device: ReaderDevice,
    /** The page translation service, or null where a graph has none. */
    val translation: PageTranslationService? = null,
    /** The upscaler, or null where a graph has none. */
    val upscaler: UpscaleService? = null,
)

/**
 * The parts of the comic that Compose draws over the views: the pull hint and the zoom buttons. The renderer writes them as the
 * finger moves, and only the small composables that read them recompose, so a pull never recomposes the screen.
 */
@Stable
internal class ComicOverlayState {
    /** The pull hint to draw, or null. */
    var pull: ChapterPullState? by mutableStateOf(null)

    /** The chapter the pull opens, or null for the generic words. */
    var pullLabel: String? by mutableStateOf(null)

    /** Whether the pull comes from the top or bottom edge, and whether the horizontal edges are swapped. */
    var pullVertical: Boolean by mutableStateOf(true)
    var pullReverse: Boolean by mutableStateOf(false)

    /** Which zoom buttons answer. */
    var zoom: ZoomButtonState by mutableStateOf(ZoomButtonState(canZoomIn = true, canZoomOut = false))
}
