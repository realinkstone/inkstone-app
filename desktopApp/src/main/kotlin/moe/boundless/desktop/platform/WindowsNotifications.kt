package moe.boundless.desktop.platform

import moe.boundless.feature.settings.notifications.NotificationPermissionState
import moe.boundless.feature.settings.notifications.NotificationsPlatform

/**
 * What the Notifications page asks of the desktop. A desktop app needs no permission to show a toast, so the state is always allowed,
 * and the page opens the system's own notification settings. The reminders are kept in the settings; this build shows none.
 */
internal class WindowsNotifications : NotificationsPlatform {
    override suspend fun permission(): NotificationPermissionState = NotificationPermissionState.Allowed

    override suspend fun requestPermission(): Boolean = true

    override fun openSystemSettings() {
        NotificationAccess.openSettings()
    }

    override val hasBackgroundGuide: Boolean = false

    override fun openBackgroundGuide(): Unit = Unit

    override suspend fun refreshReminders(): Unit = Unit
}
