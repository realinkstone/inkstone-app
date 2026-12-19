package moe.boundless.data.account

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import moe.boundless.core.common.Outcome
import moe.boundless.core.security.SecretStore

@Serializable
private class StoredSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresAt: Long,
    val userId: String,
    val email: String,
    val anonymous: Boolean = false,
)

private val json = Json { ignoreUnknownKeys = true }

/**
 * Keeps the session in the [SecretStore] (Keychain on Apple, Keystore on Android) as one JSON value. A value that cannot be
 * read is no session: the reader signs in again, nothing crashes.
 */
internal class SessionStore(
    private val secrets: SecretStore,
) {
    suspend fun read(): AccountSession? {
        val stored = (secrets.get(SESSION_KEY) as? Outcome.Success)?.value ?: return null
        val parsed = runCatching { json.decodeFromString<StoredSession>(stored) }.getOrNull() ?: return null
        return AccountSession(parsed.accessToken, parsed.refreshToken, parsed.expiresAt, parsed.userId, parsed.email, parsed.anonymous)
    }

    suspend fun write(session: AccountSession): Outcome<Unit> {
        val stored =
            StoredSession(
                session.accessToken,
                session.refreshToken,
                session.expiresAtEpochSeconds,
                session.userId,
                session.email,
                session.isAnonymous,
            )
        return secrets.put(SESSION_KEY, json.encodeToString(StoredSession.serializer(), stored))
    }

    suspend fun clear() {
        secrets.remove(SESSION_KEY)
    }
}
