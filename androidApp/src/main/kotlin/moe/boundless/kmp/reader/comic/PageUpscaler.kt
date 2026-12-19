package moe.boundless.kmp.reader.comic

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import moe.boundless.core.images.ImageRef
import moe.boundless.data.upscale.UpscaleKind
import moe.boundless.data.upscale.UpscaleService
import java.util.IdentityHashMap

/**
 * AI upscaling of the pages of a long strip (the Flutter page widgets that ask the upscaler): once a page is on screen it is asked of the
 * service, and the sharper copy replaces the picture when it arrives. A page nobody asked about costs nothing, and a page that is recycled
 * or scrolled past lets go, which stops its upscale between two tiles.
 */
internal class PageUpscaler(
    private val scope: CoroutineScope,
    private val service: UpscaleService?,
) {
    private class Entry(
        val ref: ImageRef,
    ) {
        var job: Job? = null
    }

    private val entries = IdentityHashMap<PageView, Entry>()

    /** Whether the service can upscale pages now. */
    val available: Boolean get() = service?.status?.value?.pagesAvailable == true

    /**
     * Asks for the sharper copy of [ref], shown at [targetWidthPx] wide in [view]. [onReady] is called on the main thread with the address
     * of the copy; it is not called when there is nothing to gain, the page was let go, or the upscale failed.
     */
    fun request(
        view: PageView,
        ref: ImageRef,
        targetWidthPx: Int,
        onReady: (ImageRef) -> Unit,
    ) {
        val service = service ?: return
        if (entries[view]?.ref == ref) return
        stop(view)
        val entry = Entry(ref)
        entries[view] = entry
        entry.job =
            scope.launch {
                val file = service.request(ref, UpscaleKind.Page, targetWidth = targetWidthPx, owner = ownerOf(view))
                if (file == null || entries[view] !== entry) return@launch
                onReady(ImageRef(url = FILE_PREFIX + file))
            }
    }

    /** A sharper copy that would not load: the original is shown for the rest of the session. */
    fun forget(ref: ImageRef) {
        val service = service ?: return
        scope.launch { service.forget(ref.url) }
    }

    /** [view] stopped showing its page: the request is dropped. */
    fun unbind(view: PageView) {
        stop(view)
    }

    /** The reader closes: every page lets go. */
    fun release() {
        for (view in entries.keys.toList()) stop(view)
    }

    private fun stop(view: PageView) {
        val entry = entries.remove(view) ?: return
        entry.job?.cancel()
        service?.release(entry.ref.url, ownerOf(view))
    }

    private fun ownerOf(view: PageView): String = "page-upscale-${System.identityHashCode(view)}"

    private companion object {
        const val FILE_PREFIX = "file://"
    }
}
