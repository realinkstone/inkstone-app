package moe.boundless.core.diagnostics

/**
 * Writes an exception nothing caught into [log] before the process ends, then lets the platform carry on as it would have. Call it
 * once, as early as the app can.
 */
public expect fun installCrashHook(log: JournalErrorLog)

/** The text of a crash: the exception, its cause chain and its stack, cut to the journal's message limit by the log. */
internal fun crashText(
    where: String,
    error: Throwable,
): String = "Uncaught exception in $where\n${error.stackTraceToString()}"
