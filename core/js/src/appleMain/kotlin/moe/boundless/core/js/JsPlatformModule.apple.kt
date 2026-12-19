package moe.boundless.core.js

import kotlinx.coroutines.ExperimentalCoroutinesApi
import moe.boundless.core.common.DispatcherProvider
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Threads scripts may hold at once: the loaded engine cap (6) plus two. JavaScriptCore cannot stop a script, so one that
 * loops keeps its thread for good; a bounded set keeps it from starving the app's own `Default` work.
 */
internal const val JSC_THREADS: Int = 8

@OptIn(ExperimentalCoroutinesApi::class)
public actual val jsPlatformModule: Module =
    module {
        single<JsRuntimeFactory> { JavaScriptCoreRuntimeFactory(get<DispatcherProvider>().io.limitedParallelism(JSC_THREADS)) }
    }
