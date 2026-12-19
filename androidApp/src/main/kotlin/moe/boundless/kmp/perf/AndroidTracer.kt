package moe.boundless.kmp.perf

import moe.boundless.core.tracing.TraceSpan
import moe.boundless.core.tracing.Tracer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * A [Tracer] that writes async sections, which unlike a thread bound slice can end on a different thread than they began
 * on, as a span around a suspending call does. With tracing off a span costs one read of the switch and no allocation.
 */
internal class AndroidTracer(
    private val sink: SectionSink = AndroidxSectionSink(),
    private val cookies: CookieSource = CookieSource(),
    private val switch: TracingSwitch = TracingSwitch.platform(),
) : Tracer {
    override fun begin(name: String): TraceSpan {
        if (!switch.isOn) return idleSpan
        val section = sectionName(name)
        val cookie = cookies.next()
        sink.begin(section, cookie)
        return OpenSection(sink, section, cookie)
    }

    /** One open section. Ending twice ends it once, so a mistake in a caller cannot close another span's section. */
    private class OpenSection(
        private val sink: SectionSink,
        private val name: String,
        private val cookie: Int,
    ) : TraceSpan {
        private val ended = AtomicBoolean(false)

        override fun end() {
            if (ended.compareAndSet(false, true)) sink.end(name, cookie)
        }
    }

    private companion object {
        /** What every span is while tracing is off: nothing to end. */
        val idleSpan = TraceSpan { }
    }
}
