package moe.boundless.kmp.player.logic

/**
 * A stream that played and then lost its connection (a cut socket, a network switch, a signed address that expired) is opened again
 * once, from the same second, with no tap, as the Apple player does after a stall. A second loss before it plays again shows the
 * failure card. A stream that never played is the server fallback's, and a receiver that casts handles its own connection.
 */
internal class StreamRecovery {
    private var used = false

    /** The stream plays again, so a later loss may reopen it once more. */
    fun onPlaying() {
        used = false
    }

    /** The viewer chose an episode: it starts with a clean slate. */
    fun reset() {
        used = false
    }

    /** Whether the failure with [errorCode] reopens the stream; a yes is counted. */
    fun takeReopen(
        errorCode: Int,
        opened: Boolean,
        casting: Boolean,
    ): Boolean {
        if (used || !opened || casting || errorCode !in NETWORK) return false
        used = true
        return true
    }

    /** Whether a stream that held its connection and sent nothing is opened again; a yes is counted. */
    fun takeStallReopen(
        opened: Boolean,
        casting: Boolean,
    ): Boolean {
        if (used || !opened || casting) return false
        used = true
        return true
    }

    companion object {
        /** Media3's `ERROR_CODE_IO_UNSPECIFIED`, `_NETWORK_CONNECTION_FAILED`, `_NETWORK_CONNECTION_TIMEOUT` and `_BAD_HTTP_STATUS`. */
        val NETWORK = setOf(2000, 2001, 2002, 2004)
    }
}
