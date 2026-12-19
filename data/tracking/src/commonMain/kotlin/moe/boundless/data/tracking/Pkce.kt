package moe.boundless.data.tracking

import moe.boundless.core.security.SecureRandomBytes
import okio.ByteString.Companion.encodeUtf8

/** The PKCE and OAuth state helpers (RFC 7636). */
internal object Pkce {
    /** RFC 3986 unreserved characters, the only ones RFC 7636 allows. */
    const val UNRESERVED = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"

    /** The charset MyAnimeList's verifier is drawn from. */
    const val MAL_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz-._~0123456789"

    private const val STATE_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
    private const val BYTE_RANGE = 256

    fun verifier(
        random: SecureRandomBytes,
        length: Int = 64,
        chars: String = UNRESERVED,
    ): String = draw(random, length, chars)

    fun state(
        random: SecureRandomBytes,
        length: Int = 32,
    ): String = draw(random, length, STATE_CHARS)

    /** The S256 challenge: the unpadded base64url of the verifier's SHA-256. */
    fun challengeS256(verifier: String): String =
        verifier
            .encodeUtf8()
            .sha256()
            .base64Url()
            .trimEnd('=')

    // Rejection sampling, so every character is equally likely whatever the charset size.
    private fun draw(
        random: SecureRandomBytes,
        length: Int,
        chars: String,
    ): String {
        val limit = BYTE_RANGE - BYTE_RANGE % chars.length
        val out = StringBuilder(length)
        while (out.length < length) {
            for (b in random.bytes(length)) {
                val v = b.toInt() and 0xFF
                if (v < limit && out.length < length) out.append(chars[v % chars.length])
            }
        }
        return out.toString()
    }
}
