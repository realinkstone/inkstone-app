package moe.boundless.core.security

import moe.boundless.core.common.Outcome

/**
 * Where the app keeps what must not sit in plain SQLite or preferences: a source's password setting, the session token
 * a source stores for itself, the cookies of a saved login. Android keeps values encrypted with a Keystore key
 * (AES-GCM) and Apple keeps them in the Keychain. See ADR 0003.
 *
 * Keys are plain text and are not secret, so they must not carry one. Values are text, expected to stay under 64 KB.
 * Every call returns an [Outcome]: [moe.boundless.core.common.AppError.Storage] when the platform store refuses.
 * A value that can no longer be decrypted (a restored backup, a reset keystore) reads as absent, never as a failure.
 */
public interface SecretStore {
    /** Stores [value] under [key], replacing any earlier value. An empty [value] is a value, not a removal. */
    public suspend fun put(
        key: String,
        value: String,
    ): Outcome<Unit>

    /** The value under [key], or null when there is none. */
    public suspend fun get(key: String): Outcome<String?>

    /** Removes [key]. Removing a key that is not there succeeds. */
    public suspend fun remove(key: String): Outcome<Unit>

    /** Removes every key that starts with [prefix], such as everything one source stored. Nothing matching succeeds. */
    public suspend fun removeAllWithPrefix(prefix: String): Outcome<Unit>
}
