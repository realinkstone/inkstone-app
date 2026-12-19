package moe.boundless.integration

import moe.boundless.core.tracing.TraceSpan
import moe.boundless.core.tracing.Tracer
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * A [Tracer] that records every span, safe to call from the engine's threads. The shared recording tracer of the fakes
 * keeps a plain list, which real threads would corrupt.
 */
internal class RecordingSpans : Tracer {
    private val begins = CopyOnWriteArrayList<String>()
    private val ends = CopyOnWriteArrayList<String>()
    private val running = AtomicInteger()

    /** The names of the spans begun, in order. */
    val begun: List<String> get() = begins.toList()

    /** The names of the spans ended, in the order they ended. */
    val ended: List<String> get() = ends.toList()

    /** How many spans began and have not ended yet. */
    val open: Int get() = running.get()

    override fun begin(name: String): TraceSpan {
        begins += name
        running.incrementAndGet()
        return TraceSpan {
            ends += name
            running.decrementAndGet()
        }
    }
}
