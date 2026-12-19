package moe.boundless.kmp.perf

import androidx.tracing.Trace

/** Writes sections to Perfetto through androidx.tracing. This is the one class that calls `Trace`. */
internal class AndroidxSectionSink : SectionSink {
    override fun begin(
        name: String,
        cookie: Int,
    ) = Trace.beginAsyncSection(name, cookie)

    override fun end(
        name: String,
        cookie: Int,
    ) = Trace.endAsyncSection(name, cookie)

    companion object {
        /** Whether the system is collecting a trace that includes this process. */
        fun tracingEnabled(): Boolean = Trace.isEnabled()
    }
}
