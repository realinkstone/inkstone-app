package moe.boundless.feature.settings.notifications

import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.reminders.ReminderPlanner

/** Everything the Notifications page shows. */
public data class NotificationsUiState(
    val isLoaded: Boolean = false,
    /** Whether this build has the push service configured. When it has not, the card says so and its switch stays off. */
    val pushAvailable: Boolean = false,
    val pushEnabled: Boolean = false,
    val permission: NotificationPermissionState = NotificationPermissionState.Unknown,
    val streakEnabled: Boolean = false,
    val weeklyGoalEnabled: Boolean = false,
    val chaptersPerWeek: Int = ReminderPlanner.DEFAULT_TARGET,
    /** The chapters completed so far this week, which the target is read against. */
    val completedThisWeek: Int = 0,
    val hasBackgroundGuide: Boolean = false,
    /** A switch is waiting on the permission prompt. */
    val busy: Boolean = false,
    val message: UserMessage? = null,
)

/** What the reader can do on the Notifications page. */
public sealed interface NotificationsEvent {
    public data class SetPush(
        val on: Boolean,
    ) : NotificationsEvent

    public data class SetStreak(
        val on: Boolean,
    ) : NotificationsEvent

    public data class SetWeeklyGoal(
        val on: Boolean,
    ) : NotificationsEvent

    public data class SetChaptersPerWeek(
        val chapters: Int,
    ) : NotificationsEvent

    public data object OpenSystemSettings : NotificationsEvent

    public data object OpenBackgroundGuide : NotificationsEvent

    /** The page came back to the front: the permission may have changed in the system's settings. */
    public data object Resumed : NotificationsEvent

    public data class MessageShown(
        val id: Long,
    ) : NotificationsEvent
}
