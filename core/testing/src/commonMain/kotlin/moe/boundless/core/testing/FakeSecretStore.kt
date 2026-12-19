package moe.boundless.core.testing

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.security.SecretStore

/**
 * A [SecretStore] in memory. [values] shows what was stored, so a test can prove a secret reached it and did not reach
 * SQLite. Set [failure] to make every call fail, which is how a test checks the paths where the platform store refuses.
 */
public class FakeSecretStore : SecretStore {
    public val values: MutableMap<String, String> = mutableMapOf()

    /** When set, every call returns it as a failure and changes nothing. */
    public var failure: AppError? = null

    override suspend fun put(
        key: String,
        value: String,
    ): Outcome<Unit> =
        failed() ?: run {
            values[key] = value
            Outcome.Success(Unit)
        }

    override suspend fun get(key: String): Outcome<String?> = failed() ?: Outcome.Success(values[key])

    override suspend fun remove(key: String): Outcome<Unit> =
        failed() ?: run {
            values.remove(key)
            Outcome.Success(Unit)
        }

    override suspend fun removeAllWithPrefix(prefix: String): Outcome<Unit> =
        failed() ?: run {
            values.keys.removeAll { it.startsWith(prefix) }
            Outcome.Success(Unit)
        }

    private fun failed(): Outcome.Failure? = failure?.let { Outcome.Failure(it) }
}
