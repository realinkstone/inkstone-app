package moe.boundless.data.testing

import kotlinx.coroutines.CoroutineDispatcher
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.tracing.TraceSpan
import moe.boundless.core.tracing.Tracer

/** A [Tracer] that writes `begin name` and `end name` into [events], so a test sees which spans a screen opened. */
public class RecordingTracer : Tracer {
    /** Every `begin name` and `end name`, in the order they happened. */
    public val events: MutableList<String> = mutableListOf()

    override fun begin(name: String): TraceSpan {
        events += "begin $name"
        return TraceSpan { events += "end $name" }
    }

    /** The names of the spans begun, in order. */
    public val begun: List<String> get() = events.filter { it.startsWith("begin ") }.map { it.removePrefix("begin ") }
}

/** [DispatcherProvider] with one dispatcher for every lane, normally a test dispatcher. */
public class TestDispatcherProvider(
    dispatcher: CoroutineDispatcher,
) : DispatcherProvider {
    override val io: CoroutineDispatcher = dispatcher
    override val default: CoroutineDispatcher = dispatcher
    override val main: CoroutineDispatcher = dispatcher
}
