package moe.boundless.data.servers

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import moe.boundless.core.common.Outcome
import moe.boundless.core.security.SecretStore
import okio.ByteString.Companion.encodeUtf8

/**
 * The logins of the saved servers, in the secret store and nowhere else. A value read is kept in memory until the server is changed or
 * removed, so a page of covers does not ask the Keychain for every picture.
 */
public class ServerSecrets(
    private val store: SecretStore,
) {
    private val lock = Mutex()
    private val cache = HashMap<String, String>()

    /** The API key or password of server [id], or null when none is saved. */
    public suspend fun get(id: String): String? =
        lock.withLock {
            cache[id]?.let { return it }
            val read = (store.get(keyFor(id)) as? Outcome.Success)?.value ?: return null
            cache[id] = read
            read
        }

    public suspend fun put(
        id: String,
        secret: String,
    ): Outcome<Unit> =
        lock.withLock {
            val saved = store.put(keyFor(id), secret)
            if (saved is Outcome.Success) cache[id] = secret else cache.remove(id)
            saved
        }

    /** Forgets everything saved for server [id]. */
    public suspend fun remove(id: String): Outcome<Unit> =
        lock.withLock {
            cache.remove(id)
            store.removeAllWithPrefix(prefixFor(id))
        }

    public companion object {
        internal fun prefixFor(id: String): String = "server/$id/"

        internal fun keyFor(id: String): String = prefixFor(id) + "secret"
    }
}

/** The login of one server as a request needs it. */
internal class ServerLogin(
    val authKind: ServerAuthKind,
    val username: String?,
    val secret: String,
) {
    /** The request headers that sign in. */
    fun headers(): Map<String, String> =
        when (authKind) {
            ServerAuthKind.ApiKey -> mapOf("X-API-Key" to secret)
            ServerAuthKind.Basic -> mapOf("Authorization" to "Basic " + basicToken(username.orEmpty(), secret))
            ServerAuthKind.None -> emptyMap()
        }
}

internal fun basicToken(
    user: String,
    password: String,
): String = "$user:$password".encodeUtf8().base64()
