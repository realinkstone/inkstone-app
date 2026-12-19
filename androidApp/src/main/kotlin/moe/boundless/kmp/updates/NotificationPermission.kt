package moe.boundless.kmp.updates

/** The rule for when the Library Updates page asks for the notification permission. */
internal object NotificationPermission {
    /** The first Android version (13) where posting a notification needs the runtime permission. */
    const val FIRST_SDK_WITH_PERMISSION: Int = 33

    /**
     * Whether to show the system's permission request now: only on Android 13 and later, only when notifications are not
     * [enabled] already, and only once. A refusal is [askedBefore], so the page does not ask again and says why instead.
     */
    fun shouldAsk(
        sdkInt: Int,
        enabled: Boolean,
        askedBefore: Boolean,
    ): Boolean = sdkInt >= FIRST_SDK_WITH_PERMISSION && !enabled && !askedBefore
}
