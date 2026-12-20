package moe.boundless.feature.security

/** The sentences the state holders of the locks put on screen. The static words of the pages are the platforms' own. */
public object SecurityTexts {
    /** A wrong PIN that has not earned a lockout. */
    public const val WRONG_PIN: String = "Wrong PIN. Try again."

    /** The two entries of a new PIN differ. */
    public const val MISMATCH: String = "PINs didn't match. Try again."

    /** A wrong Parental Controls PIN that has not earned a lockout. */
    public const val INCORRECT_PIN: String = "Incorrect PIN"

    /** The prompt of the device sheet that confirms a reset of Parental Controls. */
    public const val RESET_REASON: String = "Reset Parental Controls"

    /** The device did not confirm, so Parental Controls were left as they are. */
    public const val RESET_REFUSED: String = "Could not confirm it's you. Parental Controls were not reset."

    /** The secret store refused the PIN. */
    public const val SAVE_FAILED: String = "Could not save the PIN. Try again."

    /** The prompt of the biometric sheet. */
    public const val UNLOCK_REASON: String = "Unlock Inkstone"

    /**
     * The lockout notice for [remainingMillis] left: seconds below a minute, whole minutes rounded up above it, so the message never
     * undersells the wait.
     */
    public fun lockedOut(remainingMillis: Long): String {
        val seconds = (remainingMillis + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND
        return when {
            seconds <= 0 -> {
                "Too many wrong attempts. Try again."
            }

            seconds < SECONDS_PER_MINUTE -> {
                "Too many wrong attempts. Try again in $seconds second${plural(seconds)}."
            }

            else -> {
                val minutes = (seconds + SECONDS_PER_MINUTE - 1) / SECONDS_PER_MINUTE
                "Too many wrong attempts. Try again in $minutes minute${plural(minutes)}."
            }
        }
    }

    private fun plural(count: Long): String = if (count == 1L) "" else "s"

    private const val MILLIS_PER_SECOND = 1_000L
    private const val SECONDS_PER_MINUTE = 60L
}
