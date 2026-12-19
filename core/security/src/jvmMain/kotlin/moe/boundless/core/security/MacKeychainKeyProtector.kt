package moe.boundless.core.security

import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Runs a command and gives its output when it ended well, or null. */
internal fun interface CommandRunner {
    fun run(command: List<String>): String?
}

internal object SecurityTool : CommandRunner {
    override fun run(command: List<String>): String? =
        runCatching {
            val process = ProcessBuilder(command).redirectErrorStream(false).redirectError(ProcessBuilder.Redirect.DISCARD).start()
            process.outputStream.close()
            val text = process.inputStream.bufferedReader().readText()
            if (process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS) && process.exitValue() == 0) text else null
        }.getOrNull()

    private const val TIMEOUT_SECONDS = 20L
}

/**
 * macOS: the key is sealed with AES-GCM under a wrapping key that lives in the login Keychain, so the file beside the secrets is
 * useless without the user's Keychain. The `security` tool makes and reads the item, so no signing of the app is needed and no sheet
 * is shown. A Keychain that does not answer reads as a key that cannot be unwrapped (and a new one is made), never as plain bytes.
 * A key an older build wrote in the clear is read once and written again sealed ([needsRewrap]).
 */
internal class MacKeychainKeyProtector(
    private val runner: CommandRunner = SecurityTool,
) : KeyProtector {
    override fun protect(plain: ByteArray): ByteArray {
        val wrap = wrappingKey(create = true) ?: error("The Keychain would not keep the key")
        val nonce = ByteArray(NONCE_BYTES).also(SecureRandom()::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(wrap, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        return byteArrayOf(VERSION) + nonce + cipher.doFinal(plain)
    }

    override fun unprotect(wrapped: ByteArray): ByteArray? {
        // A key an older build wrote in the clear is exactly the key's length, and a sealed one is longer.
        if (wrapped.size == LEGACY_BYTES) return wrapped.copyOf()
        if (wrapped.size <= 1 + NONCE_BYTES || wrapped[0] != VERSION) return null
        val wrap = wrappingKey(create = false) ?: return null
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(wrap, "AES"),
                GCMParameterSpec(TAG_BITS, wrapped.copyOfRange(1, 1 + NONCE_BYTES)),
            )
            cipher.doFinal(wrapped, 1 + NONCE_BYTES, wrapped.size - 1 - NONCE_BYTES)
        }.getOrNull()
    }

    override fun needsRewrap(wrapped: ByteArray): Boolean = wrapped.size == LEGACY_BYTES

    private fun wrappingKey(create: Boolean): ByteArray? {
        find()?.let { return it }
        if (!create) return null
        val fresh = ByteArray(LEGACY_BYTES).also(SecureRandom()::nextBytes)
        val encoded = Base64.getEncoder().encodeToString(fresh)
        runner.run(listOf("security", "add-generic-password", "-U", "-s", SERVICE, "-a", ACCOUNT, "-w", encoded)) ?: return null
        return find() ?: return null
    }

    private fun find(): ByteArray? =
        runner
            .run(listOf("security", "find-generic-password", "-s", SERVICE, "-a", ACCOUNT, "-w"))
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() }
            ?.takeIf { it.size == LEGACY_BYTES }

    private companion object {
        const val SERVICE = "moe.boundless.secrets"
        const val ACCOUNT = "wrapping-key"
        const val VERSION: Byte = 1
        const val NONCE_BYTES = 12
        const val TAG_BITS = 128
        const val LEGACY_BYTES = 32
    }
}
