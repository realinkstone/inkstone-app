package moe.boundless.core.security

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import moe.boundless.core.common.Outcome

/** A [SecretStore] in memory, for the JVM target only. */
internal class InMemorySecretStore : SecretStore {
    private val lock = Mutex()
    private val values = mutableMapOf<String, String>()

    override suspend fun put(
        key: String,
        value: String,
    ): Outcome<Unit> =
        lock.withLock {
            values[key] = value
            Outcome.Success(Unit)
        }

    override suspend fun get(key: String): Outcome<String?> = lock.withLock { Outcome.Success(values[key]) }

    override suspend fun remove(key: String): Outcome<Unit> =
        lock.withLock {
            values.remove(key)
            Outcome.Success(Unit)
        }

    override suspend fun removeAllWithPrefix(prefix: String): Outcome<Unit> =
        lock.withLock {
            values.keys.removeAll { it.startsWith(prefix) }
            Outcome.Success(Unit)
        }
}
