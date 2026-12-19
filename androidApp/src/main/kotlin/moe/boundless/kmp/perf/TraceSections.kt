package moe.boundless.kmp.perf

import java.util.concurrent.atomic.AtomicInteger

/** The longest section name the platform accepts: `Trace.MAX_TRACE_LABEL_LENGTH`. A longer name is cut by the system. */
internal const val MAX_SECTION_NAME_LENGTH: Int = 127

/** [name] cut to the length the trace API allows, so two long names never differ only in a part the system drops. */
internal fun sectionName(name: String): String = if (name.length <= MAX_SECTION_NAME_LENGTH) name else name.take(MAX_SECTION_NAME_LENGTH)

/**
 * Hands out the cookie that tells two open sections of one name apart. It counts up from [start] and wraps to zero after
 * [Int.MAX_VALUE], so a cookie is never negative and the counter never runs out. Safe from any thread.
 */
internal class CookieSource(
    start: Int = 0,
) {
    private val counter = AtomicInteger(start)

    /** A cookie no open span of this source holds, until two billion spans have come and gone. */
    fun next(): Int = counter.getAndUpdate { if (it == Int.MAX_VALUE) 0 else it + 1 }
}

/** Where sections are written. The only implementation that touches the framework is [AndroidxSectionSink]. */
internal interface SectionSink {
    /** Opens the async section [name], told apart from others of its name by [cookie]. */
    fun begin(
        name: String,
        cookie: Int,
    )

    /** Closes the section opened with the same [name] and [cookie], from any thread. */
    fun end(
        name: String,
        cookie: Int,
    )
}

/** Whether tracing is on right now. Read at every span, so a trace started later picks up the spans after it. */
internal class TracingSwitch(
    private val enabled: () -> Boolean,
) {
    /** True when a span should be written. */
    val isOn: Boolean get() = enabled()

    companion object {
        /** The switch of a running app: on while the system is tracing this process. */
        fun platform(): TracingSwitch = TracingSwitch { AndroidxSectionSink.tracingEnabled() }
    }
}
