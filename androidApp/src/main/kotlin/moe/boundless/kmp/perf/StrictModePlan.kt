package moe.boundless.kmp.perf

/**
 * Which StrictMode detections to turn on, decided apart from the framework so a test can pin it. A debuggable app gets the
 * full thread policy and three VM checks, all reported to logcat; any other app gets nothing, because a penalty has a cost
 * and a release build must never crash or slow down for a check meant for the developer.
 */
internal data class StrictModePlan(
    /** Every thread detection: disk reads and writes, network calls, slow calls, unbuffered IO, resource mismatches. */
    val threadDetectAll: Boolean,
    /** Write a thread violation to logcat. */
    val threadPenaltyLog: Boolean,
    /** Detect a `Closeable` that was finalized without being closed. */
    val vmDetectLeakedClosableObjects: Boolean,
    /** Detect a database cursor or database that was finalized without being closed. */
    val vmDetectLeakedSqlLiteObjects: Boolean,
    /** Detect an activity kept alive after it was destroyed. */
    val vmDetectActivityLeaks: Boolean,
    /** Write a VM violation to logcat. */
    val vmPenaltyLog: Boolean,
) {
    /** True when the plan turns nothing on, so the framework need not be called at all. */
    val isOff: Boolean
        get() =
            !threadDetectAll && !threadPenaltyLog && !vmDetectLeakedClosableObjects && !vmDetectLeakedSqlLiteObjects &&
                !vmDetectActivityLeaks && !vmPenaltyLog

    companion object {
        /** The plan for an app that is [debuggable] or not. */
        fun forApp(debuggable: Boolean): StrictModePlan =
            StrictModePlan(
                threadDetectAll = debuggable,
                threadPenaltyLog = debuggable,
                vmDetectLeakedClosableObjects = debuggable,
                vmDetectLeakedSqlLiteObjects = debuggable,
                vmDetectActivityLeaks = debuggable,
                vmPenaltyLog = debuggable,
            )
    }
}
