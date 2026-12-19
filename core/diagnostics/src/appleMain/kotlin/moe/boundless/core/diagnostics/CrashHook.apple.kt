package moe.boundless.core.diagnostics

import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.setUnhandledExceptionHook

@OptIn(ExperimentalNativeApi::class)
public actual fun installCrashHook(log: JournalErrorLog) {
    // The hook runs, then the runtime terminates the process, so the entry has to be on disk before it returns.
    setUnhandledExceptionHook { error -> runCatching { log.recordCrash(crashText("Kotlin", error)) } }
}
