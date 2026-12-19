package moe.boundless.feature.security.applock

import moe.boundless.core.model.security.ScreenshotPolicy

/** What the App Lock page is doing. */
public enum class AppLockStage {
    /** The settings. */
    Settings,

    /** Choosing a PIN to turn the lock on. */
    CreatingPin,

    /** Choosing a new PIN for a lock that is on. */
    ChangingPin,
}

/** Everything the App Lock page shows. */
public data class AppLockUiState(
    val isLoaded: Boolean = false,
    val isEnabled: Boolean = false,
    val useBiometric: Boolean = true,
    /** Whether the device has a biometric to ask for. Without one the switch is not offered, it would do nothing. */
    val biometricAvailable: Boolean = false,
    val biometricName: String = "Biometrics",
    /** [moe.boundless.core.model.security.AppLockSettings.GRACE_NEVER], `GRACE_ALWAYS` or the minutes. */
    val graceMinutes: Int = 5,
    val hideInAppSwitcher: Boolean = false,
    val screenshotPolicy: ScreenshotPolicy = ScreenshotPolicy.Allow,
    val stage: AppLockStage = AppLockStage.Settings,
    /** Digits typed of the PIN being chosen, for the dots. */
    val dots: Int = 0,
    /** True while the second entry of the new PIN is being typed. */
    val confirming: Boolean = false,
    val error: String? = null,
)

/** What the App Lock page tells its state holder. */
public sealed interface AppLockEvent {
    /** The main switch. On starts choosing a PIN, off turns the lock and its PIN off at once. */
    public data class SetEnabled(
        val enabled: Boolean,
    ) : AppLockEvent

    public data class SetUseBiometric(
        val enabled: Boolean,
    ) : AppLockEvent

    public data object StartChangePin : AppLockEvent

    public data class SetGrace(
        val minutes: Int,
    ) : AppLockEvent

    public data class SetHideInAppSwitcher(
        val enabled: Boolean,
    ) : AppLockEvent

    public data class SetScreenshotPolicy(
        val policy: ScreenshotPolicy,
    ) : AppLockEvent

    public data class Digit(
        val value: Int,
    ) : AppLockEvent

    public data object Backspace : AppLockEvent

    public data object CancelPin : AppLockEvent
}
