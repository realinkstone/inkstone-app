package moe.boundless.data.sources

/**
 * The keys this module uses in the `SecretStore`. Every part is percent encoded, so a slash or any other separator
 * inside a source id, a setting key or an origin can never make one source's prefix cover another's keys.
 */
internal object SecretKeys {
    /** The value of a secure setting field. */
    fun setting(
        sourceId: String,
        key: String,
    ): String = "source-setting/${encode(sourceId)}/${encode(key)}"

    /** Prefix of every secure setting of one source. */
    fun settingsOf(sourceId: String): String = "source-setting/${encode(sourceId)}/"

    /**
     * Everything one source stored through `App.createSourceStateManager`: one value per source, a JSON object of its
     * keys, so the size cap is a cap on one value and removing a source's state is removing one key.
     */
    fun state(sourceId: String): String = "source-state/${encode(sourceId)}"

    /** The cookie header of a saved session. */
    fun sessionCookies(origin: String): String = "session-cookies/${encode(origin)}"

    /** Prefix of every saved session's cookies. */
    const val ALL_SESSION_COOKIES: String = "session-cookies/"

    private const val UNRESERVED = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"

    private fun encode(part: String): String =
        buildString {
            for (byte in part.encodeToByteArray()) {
                val char = (byte.toInt() and 0xFF).toChar()
                if (char in
                    UNRESERVED
                ) {
                    append(char)
                } else {
                    append('%').append(HEX[(byte.toInt() shr 4) and 0xF]).append(HEX[byte.toInt() and 0xF])
                }
            }
        }

    private const val HEX = "0123456789ABCDEF"
}
