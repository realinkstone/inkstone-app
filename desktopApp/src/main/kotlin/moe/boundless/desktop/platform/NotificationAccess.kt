package moe.boundless.desktop.platform

/** The way to the system's page about notifications. */
internal object NotificationAccess {
    /** Opens the system's notification settings. False where there is no such page to open. */
    fun openSettings(): Boolean {
        val os = System.getProperty("os.name").orEmpty().lowercase()
        val command =
            when {
                "mac" in os -> listOf("open", "x-apple.systempreferences:com.apple.Notifications-Settings.extension")
                "win" in os -> listOf("cmd", "/c", "start", "", "ms-settings:notifications")
                else -> return false
            }
        return runCatching { ProcessBuilder(command).start() }.isSuccess
    }
}
