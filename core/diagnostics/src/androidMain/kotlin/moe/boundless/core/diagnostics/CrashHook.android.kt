package moe.boundless.core.diagnostics

public actual fun installCrashHook(log: JournalErrorLog) {
    val previous = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, error ->
        runCatching { log.recordCrash(crashText(thread.name, error)) }
        previous?.uncaughtException(thread, error)
    }
}
