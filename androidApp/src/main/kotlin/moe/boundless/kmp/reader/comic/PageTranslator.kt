package moe.boundless.kmp.reader.comic

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.translation.PageTranslation
import moe.boundless.data.translation.PageTranslationService
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.translation.TranslationUi
import java.util.IdentityHashMap

/**
 * Live Translation on the pages (the Flutter `PageTranslationLayer`): asks the page service for each bound page that wants a translation,
 * hands the result to the page view to draw, says what went wrong through the reader's events, and lets go of a page that is recycled or
 * no longer wanted. A page nobody asked about costs nothing.
 */
internal class PageTranslator(
    private val scope: CoroutineScope,
    private val service: PageTranslationService?,
    private val send: (ReaderEvent) -> Unit,
) {
    private class Entry(
        val ref: ImageRef,
    ) {
        var job: Job? = null
        var key: String? = null
        var result: PageTranslation? = null
    }

    private val entries = IdentityHashMap<PageView, Entry>()

    /** Brings [view], which shows [ref], in line with what the reader wants: asks, shows the original or stops. */
    fun sync(
        view: PageView,
        ref: ImageRef,
        ui: TranslationUi,
        rtl: Boolean,
    ) {
        val service = service
        val url = ref.url
        if (service == null || !ui.available || !ui.wants(url)) {
            stop(view)
            return
        }
        val entry = entries.getOrPut(view) { Entry(ref) }
        val key = "$url|${ui.retry}"
        if (entry.key == key) {
            // Only the peek at the original changed.
            view.showTranslation(entry.result, hidden = ui.showsOriginal(url))
            return
        }
        entry.job?.cancel()
        entry.key = key
        entry.result = null
        view.showTranslation(null, hidden = false)
        view.translationWorking = true
        val owner = ownerOf(view)
        entry.job =
            scope.launch {
                val result = service.request(ref, owner, ui.seriesKey.ifEmpty { null }, rtl, urgent = ui.isManual(url))
                if (entries[view]?.key != key) return@launch
                view.translationWorking = false
                entry.result = result
                view.showTranslation(result, hidden = false)
                val error = service.entries.value[url]?.error
                if (error != null) {
                    send(ReaderEvent.TranslationProblem(url, error.code, error.message, error.languages))
                } else if (result != null && result.isEmpty) {
                    send(ReaderEvent.TranslationNotice(url, EMPTY_PAGE))
                }
            }
    }

    /** [view] stopped showing its page: the request is dropped and the plates go. */
    fun unbind(view: PageView) {
        stop(view)
    }

    /** The reader closes: every page lets go. */
    fun release() {
        for (view in entries.keys.toList()) stop(view)
    }

    private fun stop(view: PageView) {
        val entry = entries.remove(view)
        view.translationWorking = false
        view.showTranslation(null, hidden = false)
        if (entry != null) {
            entry.job?.cancel()
            val service = service ?: return
            scope.launch { service.release(entry.ref.url, ownerOf(view)) }
        }
    }

    private fun ownerOf(view: PageView): String = "page-view-${System.identityHashCode(view)}"

    private companion object {
        const val EMPTY_PAGE = "No text found on this page."
    }
}
