package moe.boundless.core.tracing

import org.koin.core.module.Module
import org.koin.dsl.module

/** Binds the silent [NoTracer]. An app lists its own module after this one to install a real tracer. */
public val tracingModule: Module =
    module {
        single<Tracer> { NoTracer }
    }
