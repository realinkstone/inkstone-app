package moe.boundless.core.security

import com.sun.jna.platform.win32.Crypt32Util
import com.sun.jna.platform.win32.WinCrypt

/**
 * Wraps a small secret, here the AES key of the secret store, with the operating system's own per user protection, and unwraps it.
 * The wrapped bytes may sit in a file: only the same user on the same machine can unwrap them.
 */
internal interface KeyProtector {
    /** The wrapped form of [plain]. */
    fun protect(plain: ByteArray): ByteArray

    /** The bytes [wrapped] holds, or null when this user cannot unwrap them: another user, another machine, a damaged file. */
    fun unprotect(wrapped: ByteArray): ByteArray?

    /** Whether [wrapped] is in an older, weaker form that [protect] should write again. */
    fun needsRewrap(wrapped: ByteArray): Boolean = false
}

/**
 * Windows DPAPI: `CryptProtectData` and `CryptUnprotectData` with the current user's logon secret. No dialog is ever shown, and a
 * fixed entropy ties the bytes to this app, so another program of the same user does not unwrap them by accident.
 */
internal class DpapiKeyProtector : KeyProtector {
    override fun protect(plain: ByteArray): ByteArray =
        Crypt32Util.cryptProtectData(plain, ENTROPY, WinCrypt.CRYPTPROTECT_UI_FORBIDDEN, DESCRIPTION, null)

    override fun unprotect(wrapped: ByteArray): ByteArray? =
        try {
            Crypt32Util.cryptUnprotectData(wrapped, ENTROPY, WinCrypt.CRYPTPROTECT_UI_FORBIDDEN, null)
        } catch (e: RuntimeException) {
            // JNA reports a refusal of the Win32 call as a Win32Exception, which is a runtime exception: the data was sealed for
            // another user or machine, or was changed.
            null
        }

    private companion object {
        val ENTROPY: ByteArray = "moe.boundless.secrets.v1".encodeToByteArray()
        const val DESCRIPTION = "Boundless"
    }
}

/**
 * No protection beyond the file's own permissions. For development on a host that is not Windows, where the app runs to be
 * worked on and holds no real login: a person with the file can read the key, so a release never uses it.
 */
internal object PlainKeyProtector : KeyProtector {
    override fun protect(plain: ByteArray): ByteArray = plain.copyOf()

    override fun unprotect(wrapped: ByteArray): ByteArray? = wrapped.copyOf()
}
