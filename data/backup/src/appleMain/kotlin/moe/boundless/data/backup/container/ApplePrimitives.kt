@file:OptIn(ExperimentalForeignApi::class, ExperimentalUnsignedTypes::class)

package moe.boundless.data.backup.container

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.refTo
import kotlinx.cinterop.value
import platform.CoreCrypto.CCCryptorCreateWithMode
import platform.CoreCrypto.CCCryptorRefVar
import platform.CoreCrypto.CCCryptorRelease
import platform.CoreCrypto.CCCryptorUpdate
import platform.CoreCrypto.CCKeyDerivationPBKDF
import platform.CoreCrypto.ccNoPadding
import platform.CoreCrypto.kCCAlgorithmAES
import platform.CoreCrypto.kCCEncrypt
import platform.CoreCrypto.kCCModeCTR
import platform.CoreCrypto.kCCModeECB
import platform.CoreCrypto.kCCModeOptionCTR_BE
import platform.CoreCrypto.kCCPBKDF2
import platform.CoreCrypto.kCCPRFHmacAlgSHA256
import platform.Security.SecRandomCopyBytes
import platform.Security.kSecRandomDefault
import platform.posix.size_tVar

/** The AES and PBKDF2 of Apple's CommonCrypto, and the system random source, the way the container needs them. */
internal object ApplePrimitives {
    private const val ROUNDS = 100_000u
    private const val SUCCESS = 0

    /** PBKDF2 with HMAC SHA 256 over the UTF-8 bytes of [password]. The container fixes the 100,000 rounds. */
    fun pbkdf2(
        password: String,
        salt: ByteArray,
        length: Int,
    ): ByteArray {
        val secret = password.encodeToByteArray()
        val derived = ByteArray(length)
        val status =
            CCKeyDerivationPBKDF(
                kCCPBKDF2,
                secret.refTo(0),
                secret.size.toULong(),
                salt.asUByteArray().refTo(0),
                salt.size.toULong(),
                kCCPRFHmacAlgSHA256,
                ROUNDS,
                derived.asUByteArray().refTo(0),
                length.toULong(),
            )
        check(status == SUCCESS) { "The key could not be derived." }
        return derived
    }

    /** [length] bytes from the system random source. */
    fun randomBytes(length: Int): ByteArray {
        val bytes = ByteArray(length)
        val status = SecRandomCopyBytes(kSecRandomDefault, length.toULong(), bytes.refTo(0))
        check(status == SUCCESS) { "The system gave no random bytes." }
        return bytes
    }

    /** The AES 256 of [key], as [AesKey]. */
    fun aes(key: ByteArray): AesKey =
        object : AesKey {
            override fun encryptBlock(block: ByteArray): ByteArray = run(kCCModeECB, null, key, block)

            override fun counterXor(
                counter: ByteArray,
                data: ByteArray,
            ): ByteArray = if (data.isEmpty()) data else run(kCCModeCTR, counter, key, data)
        }

    // One pass of CommonCrypto's AES in [mode] over [input]. The counter mode counts the whole block as a big endian number.
    private fun run(
        mode: UInt,
        iv: ByteArray?,
        key: ByteArray,
        input: ByteArray,
    ): ByteArray =
        memScoped {
            val cryptor = alloc<CCCryptorRefVar>()
            val created =
                CCCryptorCreateWithMode(
                    kCCEncrypt,
                    mode,
                    kCCAlgorithmAES,
                    ccNoPadding,
                    iv?.refTo(0),
                    key.refTo(0),
                    key.size.toULong(),
                    null,
                    0u,
                    0,
                    kCCModeOptionCTR_BE,
                    cryptor.ptr,
                )
            check(created == SUCCESS) { "The cipher could not be made." }
            val output = ByteArray(input.size)
            val moved = alloc<size_tVar>()
            val updated =
                CCCryptorUpdate(cryptor.value, input.refTo(0), input.size.toULong(), output.refTo(0), output.size.toULong(), moved.ptr)
            CCCryptorRelease(cryptor.value)
            check(updated == SUCCESS && moved.value.toInt() == input.size) { "The cipher did not finish." }
            output
        }
}
