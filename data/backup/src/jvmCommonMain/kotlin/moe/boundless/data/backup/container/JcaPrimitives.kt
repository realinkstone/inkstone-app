package moe.boundless.data.backup.container

import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** The two JCA primitives of the container, apart from the file handling so public test vectors can reach them. */
internal object JcaPrimitives {
    private const val KDF = "PBKDF2WithHmacSHA256"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val TAG_BITS = EncryptedLayout.TAG_BYTES * 8

    /** PBKDF2 HMAC SHA 256 over the UTF-8 bytes of [password], giving [keyBytes] bytes. */
    fun pbkdf2(
        password: String,
        salt: ByteArray,
        iterations: Int,
        keyBytes: Int,
    ): ByteArray {
        // A lone surrogate becomes U+FFFD here as it does in Dart's utf8.encode, not the '?' the JCA would write.
        val spec = PBEKeySpec(password.encodeToByteArray().decodeToString().toCharArray(), salt, iterations, keyBytes * 8)
        try {
            return SecretKeyFactory.getInstance(KDF).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    /** The key of the container for [password] and [salt]. */
    fun containerKey(
        password: String,
        salt: ByteArray,
    ): ByteArray = pbkdf2(password, salt, EncryptedLayout.PBKDF2_ITERATIONS, EncryptedLayout.KEY_BYTES)

    /** AES 256 GCM with no associated data: the ciphertext with the 128 bit tag appended. */
    fun gcmSeal(
        key: ByteArray,
        nonce: ByteArray,
        plain: ByteArray,
    ): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        return cipher.doFinal(plain)
    }

    /** The reverse of [gcmSeal] over `sealed[offset, offset + length)`. Throws an `AEADBadTagException` when the tag fails. */
    fun gcmOpen(
        key: ByteArray,
        nonce: ByteArray,
        sealed: ByteArray,
        offset: Int,
        length: Int,
    ): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        return cipher.doFinal(sealed, offset, length)
    }
}
