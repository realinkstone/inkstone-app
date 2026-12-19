package moe.boundless.core.tracing

/**
 * Marks a stretch of work on the platform's trace timeline: Perfetto on Android, Instruments signposts on Apple. A span can
 * start on one thread and end on another, which a suspending call does, so the platform tracers use async sections and
 * signpost intervals and never a thread-bound slice.
 *
 * Names are the constants in [TraceNames], a small fixed set: a name that varies per call would flood a trace.
 */
public interface Tracer {
    /** Starts a span. Call [TraceSpan.end] exactly once, on any thread. */
    public fun begin(name: String): TraceSpan
}

/** The end of one span. */
public fun interface TraceSpan {
    /** Ends the span. Call it once. */
    public fun end()
}

/** The tracer used until an app installs a real one, and in every test: it records nothing and costs nothing. */
public object NoTracer : Tracer {
    private val silent = TraceSpan { }

    override fun begin(name: String): TraceSpan = silent
}

/** Runs [block] inside a span called [name]. The span ends however the block ends, a failure or a cancellation included. */
public suspend inline fun <T> Tracer.traced(
    name: String,
    block: suspend () -> T,
): T {
    val span = begin(name)
    try {
        return block()
    } finally {
        span.end()
    }
}
