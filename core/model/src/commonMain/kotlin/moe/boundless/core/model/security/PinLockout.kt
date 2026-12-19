package moe.boundless.core.model.security

/**
 * How many wrong PINs in a row a PIN has taken and until when it refuses guesses. A four digit PIN has few combinations, so
 * the ladder in [PinLockout] is the one real defense against someone with the device in hand. Both fields are stored, so quitting
 * the app does not reset it.
 */
public data class LockoutState(
    val failedAttempts: Int = 0,
    val lockedUntilEpochMillis: Long? = null,
) {
    /** Whether guesses are refused at [nowMillis]. */
    public fun isLockedOut(nowMillis: Long): Boolean = lockedUntilEpochMillis?.let { nowMillis < it } == true

    /** Milliseconds of lockout left at [nowMillis], zero when there is none. */
    public fun remainingMillis(nowMillis: Long): Long = lockedUntilEpochMillis?.let { (it - nowMillis).coerceAtLeast(0) } ?: 0

    /** The state after one more wrong PIN at [nowMillis]: the count goes up and the highest rung reached starts a lockout. */
    public fun afterWrongPin(nowMillis: Long): LockoutState {
        val attempts = failedAttempts + 1
        val duration = PinLockout.durationMillisFor(attempts)
        return LockoutState(attempts, if (duration == null) lockedUntilEpochMillis else nowMillis + duration)
    }

    /** True when a correct PIN has something to clear. */
    public val isDirty: Boolean get() = failedAttempts != 0 || lockedUntilEpochMillis != null
}

/** The escalating delay after wrong PINs. */
public object PinLockout {
    /** The digits of every PIN of the app. */
    public const val PIN_LENGTH: Int = 4

    private const val SECOND = 1_000L
    private const val MINUTE = 60 * SECOND

    // Ascending by attempts: durationMillisFor takes the highest rung reached. It follows the cadence of the iOS passcode, a little
    // shorter, because this PIN guards content and privacy and not the whole device.
    private val ladder: List<Pair<Int, Long>> =
        listOf(
            5 to 30 * SECOND,
            6 to MINUTE,
            7 to 5 * MINUTE,
            8 to 15 * MINUTE,
            9 to 30 * MINUTE,
        )

    /** The longest lockout of the ladder. */
    public val MAX_DURATION_MILLIS: Long get() = ladder.last().second

    /** The lockout a PIN with [failedAttempts] wrong guesses in a row earns, or null below the first rung. */
    public fun durationMillisFor(failedAttempts: Int): Long? = ladder.lastOrNull { failedAttempts >= it.first }?.second

    /** Whether [pin] is a well formed PIN: exactly [PIN_LENGTH] digits. */
    public fun isWellFormed(pin: String): Boolean = pin.length == PIN_LENGTH && pin.all { it in '0'..'9' }
}
