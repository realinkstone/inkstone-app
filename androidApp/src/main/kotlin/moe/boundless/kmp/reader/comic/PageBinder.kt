package moe.boundless.kmp.reader.comic

import android.content.Context
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.EndOfChapterAlignment
import moe.boundless.core.model.reader.ImageBackground
import moe.boundless.core.model.reader.PageFit
import moe.boundless.core.model.reader.PageHalf
import moe.boundless.core.model.reader.PagedFit
import moe.boundless.core.model.reader.PagedPageFit
import moe.boundless.core.model.reader.ScaleType
import moe.boundless.core.model.reader.ZoomTransform
import moe.boundless.kmp.R
import java.util.IdentityHashMap

/**
 * Binds a page view to its picture: starts the load when a row binds, shows the ring, the picture or the error, tells the renderer
 * what the picture's size is, and works out how the page is presented (the fit, the crop, the turn, the colour behind it). A load that
 * finishes after its row was recycled is thrown away and its tiles are released. The rows reach it through [RowHost].
 */
internal class PageBinder(
    private val renderer: ComicRenderer,
    private val loader: PageLoader,
    private val context: Context,
) : RowHost {
    private class Binding(
        val chapterId: String,
        val page: Int,
        val ref: ImageRef,
        val slot: PageSlot,
    ) {
        val key: String = "$chapterId:$page"
        var job: Job? = null
        var small: SmallRaster? = null
        var shown = false
    }

    private val bindings = IdentityHashMap<PageView, Binding>()
    private val delegates = IdentityHashMap<PageView, ResourceNameDelegate>()
    private val autoZoomed = HashSet<String>()

    // The last tall pages that scrolled away, still decoded: about four webtoon slices, fewer on a phone short of memory.
    private val tallPages = TilePageRetainer(TALL_PAGES_KEPT, renderer.budgets.maxDirectPageBytes * TALL_PAGES_BUDGET_PAGES)

    override val ink: Int get() = renderer.pageColors.foreground
    override val sideInsetPx: Int get() = renderer.sideInsetPx
    override val autoInsetPx: Int get() = renderer.autoInsetPx
    override val gapPx: Int get() = renderer.gapPx
    override val cellInsetX: Int get() = renderer.cellInsetX
    override val cellInsetY: Int get() = renderer.cellInsetY
    override val endAlignment: EndOfChapterAlignment get() = renderer.settings.endOfChapterAlignment
    override val pullPrompt: Boolean get() = renderer.settings.chapterNavigation.isPull
    override val reverse: Boolean get() = renderer.reverse

    override fun bindPage(
        view: PageView,
        chapterId: String,
        page: Int,
        ref: ImageRef,
        slot: PageSlot,
    ) {
        unbindPage(view)
        val binding = Binding(chapterId, page, ref, slot)
        bindings[view] = binding
        view.contentDescription = context.getString(R.string.reader_comic_page, page + 1)
        tagOf(view).name = ComicTags.page(page, decoded = false)
        view.onRetry = { retry(view) }
        view.panLocked = false
        view.visibleBounds = if (renderer.strip) ({ renderer.visibleBoundsFor(view) }) else null
        renderer.translator.sync(view, ref, renderer.translationUi, renderer.reverse)
        // A tall page kept since it scrolled away comes back decoded, so its sharp tiles show at once.
        val retained = tallPages.take(binding.key)
        if (retained != null) {
            val dims = PageDims(retained.sourceWidth, retained.sourceHeight)
            renderer.learn(chapterId, page, dims)
            view.showTiles(retained)
            binding.small = { side -> retained.small(side) }
            stylePage(view)
            afterShown(view, binding, dims)
            return
        }
        // A page decoded a moment ago (the reader scrolled back over it) shows in this very frame; only a new one waits behind its skeleton.
        val kept = loader.peek(ref, PageSpec(pageId = binding.key, targetWidthPx = renderer.decodeWidthPx()))
        if (kept != null) {
            val dims = PageDims(kept.width, kept.height)
            renderer.learn(chapterId, page, dims)
            view.showBitmap(kept.bitmap, dims.width, dims.height)
            binding.small = kept.small
            stylePage(view)
            afterShown(view, binding, dims)
            return
        }
        view.showLoading()
        stylePage(view)
        renderer.spinner.start()
        start(view, binding)
    }

    override fun unbindPage(view: PageView) {
        val binding = bindings.remove(view) ?: return
        binding.job?.cancel()
        view.onRetry = null
        view.visibleBounds = null
        renderer.translator.unbind(view)
        renderer.upscaler.unbind(view)
        view.detachTiles()?.let { tallPages.keep(binding.key, it) }
        view.reset()
        autoZoomed.remove(binding.key)
    }

    override fun stylePage(view: PageView) {
        val binding = bindings[view] ?: return
        view.presentation = presentationFor(view, binding)
        if (renderer.strip) {
            val aspect = renderer.dimsOf(binding.chapterId, binding.page)?.aspect
            val wide = WidePages.treatment(renderer.settings, true, binding.page, aspect, renderer.viewportWidth < renderer.viewportHeight)
            view.zoom =
                if (wide == WideTreatment.AutoZoom && aspect != null && view.width > 0) {
                    WidePages.autoZoom(renderer.settings, aspect, view.width.toDouble(), view.height.toDouble())
                } else {
                    ZoomTransform.Identity
                }
        }
        if (binding.shown) analyze(binding)
    }

    override fun nextChapter() = renderer.nextChapter()

    /** Live Translation changed (a page asked for, the chapter switched, an original shown): every bound page is brought in line. */
    fun translationChanged() {
        for ((view, binding) in bindings.entries.toList()) {
            renderer.translator.sync(view, binding.ref, renderer.translationUi, renderer.reverse)
        }
    }

    /** Upscale Webtoon Pages was switched: every page on screen asks for its sharper copy, or lets go of it. */
    fun upscalingChanged() {
        for (binding in bindings.values.toList()) if (binding.shown) upscale(binding)
    }

    /** Every page that is bound is presented again, after a setting or a size changed. */
    fun restyleAll() {
        for (view in bindings.keys.toList()) stylePage(view)
    }

    /** Applies the automatic zoom of a wide page to the page on screen, once for each visit. */
    fun applyAutoZoom(view: PageView?) {
        view ?: return
        val binding = bindings[view] ?: return
        val settings = renderer.settings
        val aspect = renderer.dimsOf(binding.chapterId, binding.page)?.aspect ?: return
        if (renderer.strip || !binding.shown || view.width <= 0 || binding.key in autoZoomed) return
        val wide = WidePages.treatment(settings, false, binding.page, aspect, view.width < view.height)
        if (wide != WideTreatment.AutoZoom) return
        autoZoomed += binding.key
        renderer.zoom.setPagedZoom(view, WidePages.autoZoom(settings, aspect, view.width.toDouble(), view.height.toDouble()))
        view.panLocked = WidePages.panLocked(settings, false)
    }

    /** Forgets that a page was zoomed on arrival, so the next visit does it again. */
    fun leave(view: PageView?) {
        view ?: return
        bindings[view]?.let { autoZoomed.remove(it.key) }
    }

    /** The page view of [chapterId] and [page], or null. */
    fun viewOf(
        chapterId: String,
        page: Int,
    ): PageView? = bindings.entries.firstOrNull { it.value.chapterId == chapterId && it.value.page == page }?.key

    /** The chapter and page a page view shows, or null. */
    fun pageOf(view: PageView): Pair<String, Int>? = bindings[view]?.let { it.chapterId to it.page }

    /** Memory is short: the tall pages kept since they scrolled away are freed. */
    fun trimTall() {
        tallPages.clear()
    }

    /** Stops every load and frees every page, when the reader closes. */
    fun release() {
        for (view in bindings.keys.toList()) unbindPage(view)
        bindings.clear()
        tallPages.clear()
    }

    private fun start(
        view: PageView,
        binding: Binding,
        evictFirst: Boolean = false,
    ) {
        binding.job =
            renderer.scope.launch {
                // A retry fetches the page again, past what the caches kept.
                if (evictFirst) loader.evict(binding.ref, renderer.decodeWidthPx())
                val spec = PageSpec(pageId = binding.key, targetWidthPx = renderer.decodeWidthPx())
                // While the bytes arrive the ring shows how many have come. The listener runs on a loader thread, so it hands the
                // numbers to the main one, and a page that was recycled meanwhile ignores them.
                PageProgress.listen(binding.ref.url) { loaded, total ->
                    view.post { if (bindings[view] === binding) view.showProgress(loaded, total) }
                }
                val result =
                    try {
                        loader.load(binding.ref, spec)
                    } finally {
                        PageProgress.stop(binding.ref.url)
                    }
                val live = bindings[view] === binding
                when (result) {
                    is PageLoad.Whole -> {
                        if (live) {
                            val dims = PageDims(result.width, result.height)
                            renderer.learn(binding.chapterId, binding.page, dims)
                            view.showBitmap(result.bitmap, dims.width, dims.height)
                            binding.small = result.small
                            afterShown(view, binding, dims)
                        }
                    }

                    is PageLoad.Tiled -> {
                        if (live) {
                            val dims = PageDims(result.page.sourceWidth, result.page.sourceHeight)
                            renderer.learn(binding.chapterId, binding.page, dims)
                            view.showTiles(result.page)
                            // Decoded whole at once, so the sharp tiles replace the small copy as soon as can be.
                            result.page.warm { if (bindings[view] === binding) view.refreshTiles() }
                            binding.small = { side -> result.page.small(side) }
                            afterShown(view, binding, dims)
                        } else {
                            result.page.release()
                        }
                    }

                    is PageLoad.Failed -> {
                        if (live) {
                            val reason = context.getString(reasonOf(PageErrors.kindOf(result.error)))
                            val message = context.getString(R.string.reader_comic_page_error, binding.page + 1, reason)
                            view.showError(message, context.getString(R.string.reader_comic_retry))
                            stylePage(view)
                        }
                    }
                }
            }
    }

    private fun afterShown(
        view: PageView,
        binding: Binding,
        dims: PageDims,
    ) {
        binding.shown = true
        tagOf(view).name = ComicTags.page(binding.page, decoded = true)
        stylePage(view)
        renderer.decoded(binding.chapterId, binding.page, dims.aspect)
        if (!renderer.strip) {
            renderer.pageShownInPaged(view)
        } else {
            upscale(binding)
        }
    }

    // A strip page that is on screen asks for its sharper copy when the reader turned Upscale Webtoon Pages on.
    private fun upscale(binding: Binding) {
        val view = viewFor(binding) ?: return
        if (!renderer.settings.upscaleWebtoonPages || !renderer.upscaler.available) {
            renderer.upscaler.unbind(view)
            return
        }
        renderer.upscaler.request(view, binding.ref, renderer.decodeWidthPx()) { sharper -> swapIn(view, binding, sharper) }
    }

    // The sharper copy replaces the picture. It is twice the size and the same shape, so the layout does not move.
    private fun swapIn(
        view: PageView,
        binding: Binding,
        sharper: ImageRef,
    ) {
        if (bindings[view] !== binding) return
        renderer.scope.launch {
            val spec = PageSpec(pageId = binding.key + UPSCALED, targetWidthPx = renderer.decodeWidthPx())
            when (val result = loader.load(sharper, spec)) {
                is PageLoad.Whole -> if (bindings[view] === binding) view.showBitmap(result.bitmap, result.width, result.height)

                is PageLoad.Tiled -> if (bindings[view] === binding) view.showTiles(result.page) else result.page.release()

                // A copy that will not load is dropped, and the original stays on the page.
                is PageLoad.Failed -> renderer.upscaler.forget(binding.ref)
            }
        }
    }

    // Asks for the scans this page's settings need and has not got yet. Each is asked once.
    private fun analyze(binding: Binding) {
        val small = binding.small ?: return
        val settings = renderer.settings
        val strip = renderer.strip
        val view = viewFor(binding)
        if (CropPlan.of(settings, strip) is CropPlan.Auto && view?.isTiled != true) {
            renderer.analyzer.scan(binding.chapterId, binding.page, small) { refresh(binding) }
        }
        if (settings.imageBackground == ImageBackground.Auto) {
            renderer.analyzer.sample(binding.key, small) {
                refresh(binding)
                renderer.sampleReady(binding.chapterId, binding.page)
            }
        }
    }

    private fun refresh(binding: Binding) {
        viewFor(binding)?.let { view -> view.presentation = presentationFor(view, binding) }
    }

    private fun viewFor(binding: Binding): PageView? = bindings.entries.firstOrNull { it.value === binding }?.key

    private fun retry(view: PageView) {
        val binding = bindings[view] ?: return
        binding.job?.cancel()
        binding.shown = false
        view.showLoading()
        stylePage(view)
        renderer.spinner.start()
        start(view, binding, evictFirst = true)
    }

    private fun presentationFor(
        view: PageView,
        binding: Binding,
    ): PagePresentation {
        val settings = renderer.settings
        val strip = renderer.strip
        val aspect = renderer.dimsOf(binding.chapterId, binding.page)?.aspect
        val crop = CropMath.draw(CropPlan.of(settings, strip), renderer.analyzer.crops.get(binding.chapterId, binding.page))
        val ink = renderer.pageColors.foreground
        if (strip) {
            val wide = WidePages.treatment(settings, true, binding.page, aspect, renderer.viewportWidth < renderer.viewportHeight)
            return PagePresentation(
                fit = StripLayout.fit(settings),
                crop = crop,
                colorFilter = renderer.colorFilter,
                rotated = wide == WideTreatment.Rotate && !view.isTiled,
                backdrop = PageBackdrop.stripPage(settings, renderer.analyzer.samples.get(binding.key)),
                ink = ink,
            )
        }
        val cellW = if (view.width > 0) view.width.toDouble() else renderer.viewportWidth.toDouble()
        val cellH = if (view.height > 0) view.height.toDouble() else renderer.viewportHeight.toDouble()
        // The two pages of a spread are shown whole and meet at the spine, like a book; half of a wide page fills the cell like a page.
        when (binding.slot) {
            PageSlot.SpreadLeft, PageSlot.SpreadRight -> {
                return PagePresentation(
                    fit = PageFit.Contain,
                    crop = crop,
                    colorFilter = renderer.colorFilter,
                    backdrop = null,
                    ink = ink,
                    align = if (binding.slot == PageSlot.SpreadLeft) 1f else 0f,
                )
            }

            PageSlot.HalfLeft, PageSlot.HalfRight -> {
                return PagePresentation(
                    fit = PageFit.Contain,
                    crop = crop,
                    colorFilter = renderer.colorFilter,
                    backdrop = null,
                    ink = ink,
                    half = if (binding.slot == PageSlot.HalfLeft) PageHalf.Left else PageHalf.Right,
                )
            }

            PageSlot.Whole -> {}
        }
        val fit = pagedFit(settings.scaleType, settings.readingMode, aspect, cellW, cellH)
        val wide = WidePages.treatment(settings, false, binding.page, aspect, cellW < cellH)
        return PagePresentation(
            fit = fit.fit,
            panHeight = fit.panHeight,
            crop = crop,
            colorFilter = renderer.colorFilter,
            rotated = wide == WideTreatment.Rotate && !view.isTiled,
            backdrop = null,
            ink = ink,
        )
    }

    private fun pagedFit(
        scaleType: ScaleType,
        mode: ComicReadingMode,
        aspect: Double?,
        cellW: Double,
        cellH: Double,
    ): PagedPageFit =
        if (scaleType == ScaleType.FitWidth || scaleType == ScaleType.SmartFit) {
            PagedFit.forPaged(
                scaleType,
                aspect,
                cellW,
                cellH,
                canPan = mode != ComicReadingMode.PagedVertical,
                trim = !renderer.isLargeWindow,
            )
        } else {
            PagedPageFit(PagedFit.of(scaleType), null)
        }

    private fun tagOf(view: PageView): ResourceNameDelegate = delegates.getOrPut(view) { view.tagAs(null) }

    private fun reasonOf(kind: PageErrorKind): Int =
        when (kind) {
            PageErrorKind.NoConnection -> R.string.reader_comic_error_no_connection
            PageErrorKind.TimedOut -> R.string.reader_comic_error_timed_out
            PageErrorKind.ServerError -> R.string.reader_comic_error_server
            PageErrorKind.Unknown -> R.string.reader_comic_error_unknown
        }
}

// Added to the page id of a sharper copy, so it keeps its own place in the page cache.
private const val UPSCALED = ":up"
private const val TALL_PAGES_KEPT = 4
private const val TALL_PAGES_BUDGET_PAGES = 5
