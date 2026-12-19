package moe.boundless.core.js

import org.koin.core.module.Module
import org.koin.dsl.module

/** Supplies the platform's [JsRuntimeFactory]: QuickJS on Android and the JVM, JavaScriptCore on Apple. */
public expect val jsPlatformModule: Module

/** Koin module of `core/js`: the platform's [JsRuntimeFactory]. The composition roots list it. */
public val jsModule: Module =
    module {
        includes(jsPlatformModule)
    }
