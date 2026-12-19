package moe.boundless.core.security.sealed

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome

/** What a reader sees when the platform store refuses and nothing more specific is known. */
internal const val STORAGE_UNAVAILABLE = "Secure storage is not available right now. Try again."

/** A refusal of the platform store, in the shape every [moe.boundless.core.security.SecretStore] call returns it. */
internal fun storageFailure(message: String = STORAGE_UNAVAILABLE): Outcome.Failure = Outcome.Failure(AppError.Storage(message))

/**
 * Turns a secret into bytes that may sit in a file, and back. Android seals with a Keystore key and the JVM tests with
 * a software key, so the file store above is the same code in both.
 */
internal interface Sealer {
    /** Seals [plain] bound to [associatedData], so the result opens only for that same data. Fails when the keystore refuses. */
    fun seal(
        plain: ByteArray,
        associatedData: ByteArray,
    ): Outcome<ByteArray>

    /**
     * The plain bytes, or success with null when [sealed] cannot be opened: it was changed, it was sealed for other
     * [associatedData], or its key is gone. Fails only when the keystore itself refuses.
     */
    fun open(
        sealed: ByteArray,
        associatedData: ByteArray,
    ): Outcome<ByteArray?>
}
