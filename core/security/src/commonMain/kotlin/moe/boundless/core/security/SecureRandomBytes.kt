package moe.boundless.core.security

/**
 * Cryptographically secure random bytes, for a PKCE verifier, an OAuth state and the salt of a PIN. The platform module binds the
 * system's own: `SecureRandom` on the JVM and Android, `SecRandomCopyBytes` on Apple.
 */
public fun interface SecureRandomBytes {
    /** [count] random bytes. */
    public fun bytes(count: Int): ByteArray
}
