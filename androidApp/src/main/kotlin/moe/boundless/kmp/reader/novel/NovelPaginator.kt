package moe.boundless.kmp.reader.novel

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import moe.boundless.core.model.reader.novel.LineMetric
import moe.boundless.core.model.reader.novel.ParagraphMeasurer
import moe.boundless.core.model.reader.novel.ProsePagination
import moe.boundless.core.model.reader.novel.ProseSlice
import moe.boundless.core.tracing.TraceNames
import moe.boundless.core.tracing.Tracer
import kotlin.coroutines.coroutineContext

/** What one pagination pass is asked to lay out, in dp. */
internal class PaginationRequest(
    val paragraphs: List<String>,
    val measurer: ParagraphMeasurer,
    val width: Double,
    val height: Double,
    val paragraphSpacing: Double,
)

/**
 * Runs `ProsePagination.paginate` off the main thread inside a `reader.novel.paginate` span. A page break depends on the page before
 * it, so a pass starts at the first paragraph and there is no incremental answer; a newer request cancels the pass in flight, which
 * notices between two paragraphs because the measurer it is given stops as soon as its job is cancelled. [deliver] runs on the
 * thread of [scope], and never for a request that was superseded.
 */
internal class NovelPaginator(
    private val scope: CoroutineScope,
    private val worker: CoroutineDispatcher,
    private val tracer: Tracer,
) {
    private var job: Job? = null

    /** Whether a pass is running. */
    val busy: Boolean get() = job?.isActive == true

    /** Starts a pass for [request], dropping the one before it. */
    fun request(
        request: PaginationRequest,
        deliver: (List<List<ProseSlice>>) -> Unit,
    ) {
        job?.cancel()
        val started =
            scope.launch(worker) {
                val self = coroutineContext[Job] ?: return@launch
                val pages = paginate(request, self)
                scope.launch { if (job === self) deliver(pages) }
            }
        job = started
    }

    /** Stops the pass in flight, if any. */
    fun cancel() {
        job?.cancel()
        job = null
    }

    private fun paginate(
        request: PaginationRequest,
        self: Job,
    ): List<List<ProseSlice>> {
        val span = tracer.begin(TraceNames.READER_PAGINATE)
        try {
            return ProsePagination.paginate(
                request.paragraphs,
                Cancellable(self, request.measurer),
                request.width,
                request.height,
                request.paragraphSpacing,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A text engine that fails on one paragraph must not take the reader down: the page is blank and a reflow tries again.
            return listOf(emptyList())
        } finally {
            span.end()
        }
    }

    // Throws the cancellation of the pass into the shared arithmetic, which has no suspension point of its own.
    private class Cancellable(
        private val job: Job,
        private val inner: ParagraphMeasurer,
    ) : ParagraphMeasurer {
        override fun lines(
            text: String,
            width: Double,
        ): List<LineMetric> {
            if (!job.isActive) throw CancellationException("superseded by a newer pagination")
            return inner.lines(text, width)
        }
    }
}
