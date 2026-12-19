package moe.boundless.kmp.player.logic

import moe.boundless.kmp.player.model.StreamOption

/** The server and quality of the stream that last reached play for a source. */
internal data class RememberedServer(
    val server: String,
    val quality: String,
) {
    companion object {
        private const val SEPARATOR = '\u001F'
        private const val PARTS = 2

        /**
         * What [option] would be remembered as, or null when its source does not name a server. A player page that was not opened is
         * never remembered: the server is kept once its stream played.
         */
        fun of(option: StreamOption): RememberedServer? =
            if (option.isPending) null else option.server?.let { RememberedServer(it, option.label.trim()) }

        /** The text a memory is kept as. */
        fun encode(value: RememberedServer): String = value.server + SEPARATOR + value.quality

        /** The memory kept as [text], or null for none and for text with no server in it. */
        fun decode(text: String?): RememberedServer? {
            if (text.isNullOrBlank()) return null
            val parts = text.split(SEPARATOR, limit = PARTS)
            val server = ServerPreference.name(parts[0]) ?: return null
            return RememberedServer(server, parts.getOrNull(1).orEmpty().trim())
        }
    }
}

/**
 * Which stream an episode opens on. Every stream plays on Android (ExoPlayer reads HLS, MP4, DASH and Matroska), so no option is left
 * out of the choice and the source's order is the only order. A player page that must be opened first (pending) is never the choice
 * while the episode has a stream.
 */
internal object ServerPreference {
    /** A server name as the player keeps it: trimmed, and null when nothing is left. */
    fun name(raw: String?): String? = raw?.trim()?.takeIf { it.isNotEmpty() }

    /** Whether two server names are the same server: the same letters, whatever their case. Two missing names are not. */
    fun same(
        first: String?,
        second: String?,
    ): Boolean {
        val a = name(first) ?: return false
        val b = name(second) ?: return false
        return a.equals(b, ignoreCase = true)
    }

    /**
     * The option to open on. The remembered server when the episode has one, and inside it the option whose quality is the remembered
     * quality, else the first of that server. With no memory, or a server this episode lacks, the first option. Only streams are
     * considered while the episode has one; an episode of player pages alone opens on the first of them (or the remembered server's).
     */
    fun initialIndex(
        options: List<StreamOption>,
        remembered: RememberedServer?,
    ): Int {
        val pool = options.indices.filter { !options[it].isPending }.ifEmpty { options.indices.toList() }
        val first = pool.firstOrNull() ?: 0
        if (remembered == null) return first
        val ofServer = pool.filter { same(options[it].server, remembered.server) }
        if (ofServer.isEmpty()) return first
        val quality = remembered.quality.trim()
        // Audio language streams ("Auto, French audio") follow the source's own audio setting, never an old pick.
        if (options[ofServer.first()]
                .label
                .trim()
                .lowercase()
                .endsWith(" audio")
        ) {
            return ofServer.first()
        }
        val sameQuality = ofServer.firstOrNull { quality.isNotEmpty() && options[it].label.trim().equals(quality, ignoreCase = true) }
        return sameQuality ?: ofServer.first()
    }
}
