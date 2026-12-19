package moe.boundless.core.security.sealed

import moe.boundless.core.common.Outcome
import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import kotlin.coroutines.cancellation.CancellationException

/**
 * Seals with AES-256 in GCM mode. A seal is a fresh random 12 byte IV followed by the ciphertext and its 128 bit tag, with
 * the associated data covered by the tag. The IV is never chosen here: the key's provider makes it (the Keystore requires
 * that), and it is read back from the cipher.
 */
internal class AesGcmSealer(
    private val keys: KeySource,
) : Sealer {
    override fun seal(
        plain: ByteArray,
        associatedData: ByteArray,
    ): Outcome<ByteArray> =
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, keys.obtain())
            cipher.updateAAD(associatedData)
            val iv: ByteArray? = cipher.iv
            if (iv == null || iv.size != IV_BYTES) {
                storageFailure()
            } else {
                Outcome.Success(iv + cipher.doFinal(plain))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            storageFailure()
        }

    override fun open(
        sealed: ByteArray,
        associatedData: ByteArray,
    ): Outcome<ByteArray?> {
        if (sealed.size < IV_BYTES + TAG_BYTES) return Outcome.Success(null)
        return try {
            val key = keys.existing()
            if (key == null) {
                Outcome.Success(null)
            } else {
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, sealed, 0, IV_BYTES))
                cipher.updateAAD(associatedData)
                Outcome.Success(cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: GeneralSecurityException) {
            // A changed blob, another key name or a key that is gone: the value cannot be read, so it is absent.
            Outcome.Success(null)
        } catch (e: Exception) {
            // Anything else is the keystore failing rather than the data being unreadable.
            storageFailure()
        }
    }

    private companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
        const val TAG_BYTES = TAG_BITS / 8
    }
}
