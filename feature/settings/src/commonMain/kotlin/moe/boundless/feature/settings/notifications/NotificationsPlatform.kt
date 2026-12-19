package moe.boundless.feature.settings.notifications

/** Whether the system lets the app show notifications. */
public enum class NotificationPermissionState {
    Allowed,
    Denied,
    Unknown,
}

/** What the Notifications page asks of the platform: the permission, the system's own settings, and keeping the reminders scheduled. */
public interface NotificationsPlatform {
    public suspend fun permission(): NotificationPermissionState

    /** Asks for the permission when it is still undecided, and returns whether notifications are allowed after. */
    public suspend fun requestPermission(): Boolean

    /** Opens the app's notification settings in the system. */
    public fun openSystemSettings()

    /** Whether background work can be stopped by the maker of the phone, so a guide to the fix is worth offering (Android). */
    public val hasBackgroundGuide: Boolean

    /** Opens the guide to the phone maker's battery rules. */
    public fun openBackgroundGuide()

    /** Schedules or cancels the reminders to match what the reader turned on, and re-reads the history. */
    public suspend fun refreshReminders()
}

/** The platform that does nothing: a graph with no notifications, and a test. */
public object NoNotificationsPlatform : NotificationsPlatform {
    override suspend fun permission(): NotificationPermissionState = NotificationPermissionState.Unknown

    override suspend fun requestPermission(): Boolean = false

    override fun openSystemSettings(): Unit = Unit

    override val hasBackgroundGuide: Boolean = false

    override fun openBackgroundGuide(): Unit = Unit

    override suspend fun refreshReminders(): Unit = Unit
}
