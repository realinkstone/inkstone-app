package moe.boundless.desktop.ui.reader.comic

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import moe.boundless.core.images.ImageRef
import moe.boundless.desktop.reader.DecodedPage
import moe.boundless.desktop.reader.PageDecoder
import moe.boundless.desktop.reader.PageDims
import moe.boundless.desktop.reader.PageErrorKind
import moe.boundless.desktop.reader.PageFetchProgress
import moe.boundless.desktop.reader.ReaderPageFiles
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Where a page is on its way to the screen. */
internal sealed interface PagePhase {
    /** Nothing asked for it, or it was let go to make room. */
    data object Idle : PagePhase

    /** The bytes are coming or the picture is being decoded. [transfer] says how far the bytes have got, when they are coming. */
    class Loading(
        val transfer: PageFetchProgress?,
    ) : PagePhase

    /** The picture is ready to be drawn. */
    class Ready(
        val page: DecodedPage,
    ) : PagePhase

    /** The page could not be had. */
    class Failed(
        val kind: PageErrorKind,
    ) : PagePhase
}

/** One page of the chapter on its way to the screen. The renderer reads [phase] while it draws, so a page that lands redraws it. */
@Stable
internal class PageSlot(
    val key: String,
    val ref: ImageRef,
) {
    var phase: PagePhase by mutableStateOf(PagePhase.Idle)
        internal set

    internal var job: Job? = null
    internal var requestedWidth: Int = 0
    internal var urgent: Boolean = false
    internal var touched: Long = 0

    /** The picture when it is ready. */
    val page: DecodedPage? get() = (phase as? PagePhase.Ready)?.page
}

/** What the pages tell their renderer. */
internal interface PageListener {
    /** The header of a page was read: its size is known, so its row can take its real height. */
    fun dims(
        slot: PageSlot,
        dims: PageDims,
    )

    /** A page has a picture now, for the first time in this reader. */
    fun decoded(slot: PageSlot)
}

/**
 * The pages a comic renderer holds: one [PageSlot] for each page it has been asked for, loaded in the order the renderer wants them,
 * decoded off the main thread, and let go again (least recently used first) when the decoded pictures pass the budget. A page that is
 * wanted is never let go, whatever the budget says, so what is on screen is always whole.
 *
 * Used on the main thread only. [scope] must be the composition's, so a closed reader stops its loads.
 */
internal class PageStore(
    private val files: ReaderPageFiles,
    private val scope: CoroutineScope,
    private val decoding: CoroutineDispatcher,
    private val budgetBytes: () -> Long,
    private val listener: PageListener,
    readAhead: Int = DEFAULT_READ_AHEAD,
) {
    private val turns = Semaphore(readAhead)
    private val slots = HashMap<String, PageSlot>()
    private var clock = 0L

    /** The slot of [key], made on the first ask. */
    fun slot(
        key: String,
        ref: ImageRef,
    ): PageSlot = slots.getOrPut(key) { PageSlot(key, ref) }

    /** The slot of [key] if it was asked for before. */
    fun existing(key: String): PageSlot? = slots[key]

    /**
     * Makes sure [slot] is loading or loaded for a picture about [widthPx] wide. A page that is ready is only touched, unless it was
     * decoded much smaller than now wanted (the reader zoomed in), when it is decoded again and the small one stays until the sharp one
     * is there.
     */
    fun request(
        slot: PageSlot,
        widthPx: Int,
        urgent: Boolean = true,
    ) {
        slot.touched = ++clock
        val ready = slot.page
        if (ready != null && !tooSmall(ready, widthPx)) return
        val running = slot.job
        if (running != null && running.isActive) {
            // A page that scrolls into view while it waits for its turn is not made to wait any longer.
            if (slot.requestedWidth >= widthPx && (slot.urgent || !urgent)) return
            running.cancel()
        }
        if (slot.phase is PagePhase.Failed) return
        slot.requestedWidth = widthPx
        slot.urgent = urgent
        slot.job = scope.launch { load(slot, widthPx, urgent) }
    }

    /** Tries a failed page again, past what was kept for it. */
    fun retry(slot: PageSlot) {
        val width = slot.requestedWidth.coerceAtLeast(RETRY_WIDTH)
        slot.job?.cancel()
        slot.phase = PagePhase.Idle
        slot.requestedWidth = width
        slot.urgent = true
        slot.job =
            scope.launch {
                files.evict(slot.ref)
                load(slot, width, urgent = true)
            }
    }

    /** Stops the loads of pages that are not wanted any more. A page that had begun to load goes back to idle. */
    fun cancelLoadsOutside(wanted: Set<String>) {
        for (slot in slots.values) {
            if (slot.key in wanted) continue
            val job = slot.job ?: continue
            if (job.isActive) {
                job.cancel()
                if (slot.phase is PagePhase.Loading) slot.phase = PagePhase.Idle
            }
        }
    }

    /** Lets pictures go, least recently used first, until what is held fits the budget. Pages in [keep] stay. */
    fun trim(keep: Set<String>) {
        val budget = budgetBytes()
        var held = 0L
        val candidates = ArrayList<PageSlot>()
        for (slot in slots.values) {
            val page = slot.page ?: continue
            held += page.bytes
            if (slot.key !in keep) candidates += slot
        }
        if (held <= budget) return
        candidates.sortBy { it.touched }
        for (slot in candidates) {
            if (held <= budget) break
            val page = slot.page ?: continue
            held -= page.bytes
            drop(slot)
        }
    }

    /** Lets every picture go but the pages in [keep], for a system that is short of memory. */
    fun trimAll(keep: Set<String>) {
        for (slot in slots.values) if (slot.key !in keep && slot.page != null) drop(slot)
    }

    /** Stops every load and frees every picture. The reader is closing. */
    fun release() {
        for (slot in slots.values) {
            slot.job?.cancel()
            slot.page?.let(::bury)
            slot.phase = PagePhase.Idle
        }
        slots.clear()
    }

    private fun tooSmall(
        page: DecodedPage,
        widthPx: Int,
    ): Boolean {
        // By the decoder's own rule, so a page it holds down in size is not decoded again and again for being small.
        val wanted = PageDecoder.sizeFor(page.sourceWidth, page.sourceHeight, widthPx).first
        return page.width < wanted * SHARP_ENOUGH
    }

    private suspend fun load(
        slot: PageSlot,
        widthPx: Int,
        urgent: Boolean,
    ) {
        try {
            if (slot.page == null) slot.phase = PagePhase.Loading(null)
            val progress: (PageFetchProgress) -> Unit = { transfer -> if (slot.page == null) slot.phase = PagePhase.Loading(transfer) }
            // The pages on screen are fetched at once; the ones being read ahead take turns, a few at a time.
            val bytes = if (urgent) files.bytes(slot.ref, progress) else turns.withPermit { files.bytes(slot.ref, progress) }
            val decoded = withContext(decoding) { PageDecoder.decode(bytes, widthPx) } ?: throw IOException("The page is not a picture.")
            val before = slot.page
            slot.phase = PagePhase.Ready(decoded)
            before?.let(::bury)
            listener.dims(slot, PageDims(decoded.sourceWidth, decoded.sourceHeight))
            if (before == null) listener.decoded(slot)
        } catch (cancelled: CancellationException) {
            if (slot.page == null) slot.phase = PagePhase.Idle
            throw cancelled
        } catch (failure: IOException) {
            if (slot.page == null) slot.phase = PagePhase.Failed(PageErrorKind.of(failure))
        } catch (failure: RuntimeException) {
            // A codec that fails in a way nobody planned still ends as a page with a Retry, never as a crash.
            if (slot.page == null) slot.phase = PagePhase.Failed(PageErrorKind.Unknown)
        } catch (outOfMemory: OutOfMemoryError) {
            // One page too large for the memory left is that page's failure, not the reader's.
            if (slot.page == null) slot.phase = PagePhase.Failed(PageErrorKind.Unknown)
        }
    }

    private fun drop(slot: PageSlot) {
        val page = slot.page ?: return
        slot.phase = PagePhase.Idle
        bury(page)
    }

    // A picture that has been drawn may still be in a frame that is on its way to the screen, so it is closed a moment later.
    private fun bury(page: DecodedPage) {
        graveyard.schedule({ page.close() }, CLOSE_DELAY_MILLIS, TimeUnit.MILLISECONDS)
    }

    private companion object {
        const val DEFAULT_READ_AHEAD = 4
        const val RETRY_WIDTH = 900
        const val SHARP_ENOUGH = 0.85
        const val CLOSE_DELAY_MILLIS = 400L
        val graveyard =
            Executors.newSingleThreadScheduledExecutor { task ->
                Thread(task, "reader-page-graveyard").apply { isDaemon = true }
            }
    }
}
