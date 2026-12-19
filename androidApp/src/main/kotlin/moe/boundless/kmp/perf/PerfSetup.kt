package moe.boundless.kmp.perf

import android.app.Application
import android.content.pm.ApplicationInfo
import moe.boundless.core.tracing.TraceNames
import moe.boundless.core.tracing.TraceSpan
import moe.boundless.core.tracing.Tracer
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * The one place the application asks for its performance tooling, so the application class never changes when the tooling
 * does: StrictMode in debug builds, and the tracer that writes to Perfetto through androidx.tracing.
 */
object PerfSetup {
    /** Turns on the debug only checks. Called first in `Application.onCreate`. Release builds get none. */
    fun install(application: Application) {
        val debuggable = application.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        StrictModeSetup.install(StrictModePlan.forApp(debuggable))
    }

    /** Replaces the silent tracer of `tracingModule`. Listed after it in the Koin modules. */
    fun tracerModule(): Module = module { single<Tracer> { AndroidTracer() } }

    /**
     * Begins the `TraceNames.APP_START` span. The application ends it when the Koin graph is built. It cannot come from the
     * graph, which does not exist yet, so it builds an `AndroidTracer` directly.
     */
    fun beginAppStart(): TraceSpan = AndroidTracer().begin(TraceNames.APP_START)
}
