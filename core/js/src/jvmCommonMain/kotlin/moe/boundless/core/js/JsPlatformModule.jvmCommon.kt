package moe.boundless.core.js

import moe.boundless.core.common.DispatcherProvider
import org.koin.core.module.Module
import org.koin.dsl.module

public actual val jsPlatformModule: Module =
    module {
        single<JsRuntimeFactory> { QuickJsRuntimeFactory(get<DispatcherProvider>().default) }
    }
