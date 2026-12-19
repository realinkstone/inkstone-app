package moe.boundless.core.testing

import moe.boundless.core.common.DefaultDispatcherProvider
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.js.JsRuntimeFactory
import moe.boundless.core.js.jsPlatformModule
import org.koin.dsl.koinApplication
import org.koin.dsl.module

/**
 * The real QuickJS [JsRuntimeFactory] for JVM tests, which have no Koin container of their own. It builds the one the
 * apps get, so a test runs the engine exactly as shipped and `core:js` exposes no test-only function.
 */
public fun quickJsRuntimeFactory(): JsRuntimeFactory =
    koinApplication {
        modules(
            module { single<DispatcherProvider> { DefaultDispatcherProvider } },
            jsPlatformModule,
        )
    }.koin.get()
