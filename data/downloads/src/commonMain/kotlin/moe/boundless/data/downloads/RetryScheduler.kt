package moe.boundless.data.downloads

/**
 * Asks the platform to wake the download queue at a time even when the app is not running, so a failed chapter is tried again when
 * it is due. Android binds a WorkManager job. The Apple apps have nothing like it: their queue looks again at launch, when the app
 * comes to the front and from a timer while it runs.
 */
public interface RetryScheduler {
    /**
     * Wakes the queue once, at or after [atEpochMillis] and while the device has a link to the network: any link, or an unmetered one
     * when [unmeteredOnly]. A later call replaces the one before it.
     */
    public fun schedule(
        atEpochMillis: Long,
        unmeteredOnly: Boolean,
    )

    /** Takes the wake back: no chapter is waiting for a retry. */
    public fun cancel()
}

/** No wake at all: the default until a platform binds its own. */
public object NoRetryScheduler : RetryScheduler {
    override fun schedule(
        atEpochMillis: Long,
        unmeteredOnly: Boolean,
    ): Unit = Unit

    override fun cancel(): Unit = Unit
}
