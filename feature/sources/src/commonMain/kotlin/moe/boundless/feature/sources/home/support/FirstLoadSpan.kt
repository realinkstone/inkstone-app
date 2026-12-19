package moe.boundless.feature.sources.home.support

import moe.boundless.core.tracing.TraceSpan
import moe.boundless.core.tracing.Tracer

/**
 * The span around a screen's first load (design section 13). It begins when the holder is made and ends once, at the first
 * state that shows the screen or when the holder is cleared first, so a screen left early never leaves a trace section open.
 * Used on the main thread only.
 */
internal class FirstLoadSpan(
    tracer: Tracer,
    name: String,
) {
    private var span: TraceSpan? = tracer.begin(name)

    /** Ends the span. A second call does nothing. */
    fun end() {
        span?.end()
        span = null
    }
}
