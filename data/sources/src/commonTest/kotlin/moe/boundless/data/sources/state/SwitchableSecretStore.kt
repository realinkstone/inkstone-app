package moe.boundless.data.sources.state

import kotlinx.coroutines.yield
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.security.SecretStore

/**
 * A [SecretStore] that wraps another and can refuse one kind of call at a time, which the all-or-nothing switch of
 * `FakeSecretStore` cannot: a locked keychain that still answers reads, or a removal by key that works while a removal
 * by prefix does not. [yieldInGet] hands the thread over between a read and the write that follows, so two unlocked
 * writers interleave and lose each other.
 */
internal class SwitchableSecretStore(
    private val inner: SecretStore,
) : SecretStore {
    var refusePut: AppError? = null
    var refuseGet: AppError? = null
    var refuseRemove: AppError? = null
    var refusePrefixRemoval: AppError? = null
    var yieldInGet: Boolean = false

    override suspend fun put(
        key: String,
        value: String,
    ): Outcome<Unit> = refusePut?.let { Outcome.Failure(it) } ?: inner.put(key, value)

    override suspend fun get(key: String): Outcome<String?> {
        refuseGet?.let { return Outcome.Failure(it) }
        val read = inner.get(key)
        if (yieldInGet) yield()
        return read
    }

    override suspend fun remove(key: String): Outcome<Unit> = refuseRemove?.let { Outcome.Failure(it) } ?: inner.remove(key)

    override suspend fun removeAllWithPrefix(prefix: String): Outcome<Unit> =
        refusePrefixRemoval?.let { Outcome.Failure(it) } ?: inner.removeAllWithPrefix(prefix)
}
