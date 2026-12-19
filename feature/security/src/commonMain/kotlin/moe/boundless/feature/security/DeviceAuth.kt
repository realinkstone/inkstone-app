package moe.boundless.feature.security

/**
 * The device's own authentication, which each platform implements: BiometricPrompt on Android, LocalAuthentication on Apple. The
 * lock asks it for a biometric first and, for a PIN the owner forgot, for the device passcode.
 */
public interface DeviceAuth {
    /** What the biometric is called here: Face ID, Touch ID, or the general word where the system does not say. */
    public suspend fun biometricName(): String

    /** Whether a biometric can be asked for now: the hardware is there and one is enrolled. */
    public suspend fun canUseBiometric(): Boolean

    /**
     * Asks the owner to prove it is them and returns whether they did. With [allowDeviceCredential] the device passcode or pattern
     * is accepted as well, which is how a forgotten PIN is recovered. A refusal, a cancel, a backgrounding mid prompt and a device
     * with nothing to ask all return false: the PIN pad stays the way in.
     */
    public suspend fun authenticate(
        reason: String,
        allowDeviceCredential: Boolean,
    ): Boolean

    /** A device with no authentication to offer, for tests and for a build that has none. */
    public companion object {
        /** Never available. */
        public val None: DeviceAuth =
            object : DeviceAuth {
                override suspend fun biometricName(): String = "Biometrics"

                override suspend fun canUseBiometric(): Boolean = false

                override suspend fun authenticate(
                    reason: String,
                    allowDeviceCredential: Boolean,
                ): Boolean = false
            }
    }
}
