package moe.boundless.core.model.security

/** When the system may capture the screen. Android only: iOS has no setting that allows blocking it. [storedName] is the Flutter name. */
public enum class ScreenshotPolicy(
    public val storedName: String,
) {
    Allow("allow"),
    BlockBySafety("blockBySafety"),
    BlockAlways("blockAlways"),
    ;

    /** Building them. */
    public companion object {
        /** The policy stored as [name], or [fallback]. */
        public fun of(
            name: String?,
            fallback: ScreenshotPolicy = Allow,
        ): ScreenshotPolicy = entries.firstOrNull { it.storedName == name } ?: fallback
    }
}

/**
 * The App Lock settings: whether the app asks for a biometric or a PIN before it opens, and what covers it while away. The PIN is
 * not here, it is a secret. [needsNewPin] marks a lock that came over from another install without a PIN this one can check: it
 * stays on and asks the owner to confirm with the device and choose a new one.
 */
public data class AppLockSettings(
    val isEnabled: Boolean = false,
    val useBiometric: Boolean = true,
    /** [GRACE_NEVER], [GRACE_ALWAYS], or the minutes away that skip the lock. */
    val graceMinutes: Int = DEFAULT_GRACE_MINUTES,
    val hideInAppSwitcher: Boolean = false,
    val screenshotPolicy: ScreenshotPolicy = ScreenshotPolicy.Allow,
    val needsNewPin: Boolean = false,
) {
    /** Whether coming back after [awayMillis] in the background asks for the lock again. */
    public fun relocksAfter(awayMillis: Long): Boolean =
        when (graceMinutes) {
            GRACE_ALWAYS -> true
            GRACE_NEVER -> false
            else -> awayMillis > graceMinutes * MILLIS_PER_MINUTE
        }

    /** The values of Lock After, in the order the page lists them. */
    public companion object {
        /** The app never relocks on its own once it is unlocked. */
        public const val GRACE_NEVER: Int = 0

        /** Every return from the background asks again. */
        public const val GRACE_ALWAYS: Int = -1

        /** The grace window of a fresh install. */
        public const val DEFAULT_GRACE_MINUTES: Int = 5

        /** The choices of Lock After. */
        public val GRACE_CHOICES: List<Int> = listOf(GRACE_NEVER, GRACE_ALWAYS, 1, 5, 15, 30)

        private const val MILLIS_PER_MINUTE = 60_000L
    }
}
