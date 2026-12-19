package moe.boundless.feature.security.lock

/** What the lock screen is asking for. */
public enum class LockPhase {
    /** The PIN pad. */
    Pin,

    /** A PIN that did not carry over: confirm with the device, then choose a new one. */
    NeedsNewPin,

    /** Choosing the new PIN. */
    ChoosingNewPin,

    /** Choosing it again to confirm. */
    ChoosingNewPinAgain,

    /** The lock is on but there is no PIN to check: the only way in is to turn it off. */
    NoRecord,

    /** Asking whether to turn the lock off, for [NoRecord]. */
    ConfirmingReset,
}

/** Everything the lock overlay shows. The overlay covers the app while [blocksApp]. */
public data class LockUiState(
    /** False until the stored settings are read at launch: the app stays covered, so a locked app never flashes its content. */
    val resolved: Boolean = false,
    val isLocked: Boolean = false,
    /** The plain cover over the app while it is not in front, when Hide in App Switcher is on. */
    val coverShown: Boolean = false,
    val phase: LockPhase = LockPhase.Pin,
    /** Digits typed, 0 to 4, for the dots. */
    val dots: Int = 0,
    /** The wrong PIN, mismatch or lockout notice under the dots. */
    val message: String? = null,
    /** True while a lockout runs: the pad does not answer. */
    val keypadLocked: Boolean = false,
    val useBiometric: Boolean = false,
    /** Whether the device can be asked for a biometric now: the hardware is there and one is enrolled. */
    val biometricAvailable: Boolean = false,
    val biometricName: String = "Biometrics",
    /** True while the system's sheet is up. */
    val authInFlight: Boolean = false,
) {
    /** Whether the app must not be shown or touched. */
    public val blocksApp: Boolean get() = !resolved || isLocked
}

/** What the lock overlay and the app's lifecycle tell the gate. */
public sealed interface LockEvent {
    public data class Digit(
        val value: Int,
    ) : LockEvent

    public data object Backspace : LockEvent

    /** The Use Face ID button. */
    public data object RetryBiometric : LockEvent

    /** Forgot PIN, and Set New PIN: prove it is the owner with the device passcode. */
    public data object ForgotPin : LockEvent

    /** Asks to turn the lock off, for a lock with no PIN. */
    public data object AskReset : LockEvent

    public data object ConfirmReset : LockEvent

    public data object CancelReset : LockEvent

    /**
     * The app left the front. [background] is true when it went to the background for real (Android's stop, Apple's background) and
     * false for a pause the system's own sheet causes, which counts only while no authentication is in flight.
     */
    public data class LeftFront(
        val background: Boolean,
    ) : LockEvent

    /** The app is back in front. */
    public data object ReturnedToFront : LockEvent
}
