package moe.boundless.core.common

/** How serious a logged problem is. The error log screen shows all of them, newest first. */
public enum class LogLevel {
    Info,
    Warning,
    Error,

    /** An exception nothing caught, the last words of a process that is about to end. */
    Crash,
}

/**
 * Where problems the reader may need to report end up (Settings, Error Log). Failures still travel to the caller as
 * an [Outcome]; this only keeps the detail, such as a source's stack, that a screen should not show inline.
 */
public interface ErrorLog {
    /**
     * Keeps [message]. [source] is the id of the installed source the problem came from, when it came from one: the log tags such an
     * entry as the source's, so a reader can see it is not a problem with Boundless.
     */
    public fun record(
        message: String,
        level: LogLevel = LogLevel.Error,
        source: String? = null,
    )
}

/** An [ErrorLog] that keeps nothing, for code that runs before the log is wired and for tests that do not care. */
public object NoErrorLog : ErrorLog {
    override fun record(
        message: String,
        level: LogLevel,
        source: String?,
    ) {
    }
}
