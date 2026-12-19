package moe.boundless.kmp.reader.novel

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import moe.boundless.core.model.reader.novel.ParagraphMeasurer
import kotlin.coroutines.coroutineContext

/**
 * Measures every paragraph of a scrolling chapter off the main thread, so the extent and the offset the holder reads are exact and
 * stable. The views still lay out only the paragraphs near the viewport; this pass only reads their heights from the measurer, whose
 * cache the views' own widths share. A newer request cancels the one running, and a cancelled pass delivers nothing.
 */
internal class HeightsPass(
    private val scope: CoroutineScope,
    private val worker: CoroutineDispatcher,
) {
    private var job: Job? = null

    /** Whether a pass is running. */
    val busy: Boolean get() = job?.isActive == true

    /** Starts a pass over [paragraphs] at [width] dp, dropping the one before it. [deliver] gets each paragraph's height in dp. */
    fun request(
        paragraphs: List<String>,
        measurer: ParagraphMeasurer,
        width: Double,
        deliver: (DoubleArray) -> Unit,
    ) {
        job?.cancel()
        job =
            scope.launch(worker) {
                val self = coroutineContext[Job] ?: return@launch
                val heights = DoubleArray(paragraphs.size)
                try {
                    for (i in paragraphs.indices) {
                        if (!self.isActive) throw CancellationException("superseded by a newer measure")
                        heights[i] = measurer.lines(paragraphs[i], width).sumOf { it.height }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    return@launch
                }
                scope.launch { if (job === self) deliver(heights) }
            }
    }

    /** Stops the pass in flight, if any. */
    fun cancel() {
        job?.cancel()
        job = null
    }
}
