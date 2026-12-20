package app.inkstone.ui.app.watch

/** One size an HLS stream offers: its picture and the bitrate it needs. */
public data class HlsRung(
    val width: Int,
    val height: Int,
    val bandwidth: Long,
) {
    /** The short side, which names the size: a portrait 1080 by 1920 stream is 1080p, as a landscape one is. */
    val tier: Int get() = minOf(width, height)
}

/** The sizes in an HLS master playlist, for a player that cannot list them itself (AVPlayer). */
public object HlsLadder {
    /**
     * The rungs of [playlist], one per size, the best bitrate of each, largest first. Empty for a media playlist (no
     * `EXT-X-STREAM-INF`), for an audio only one, and for anything that is not a playlist at all.
     */
    public fun parse(playlist: String): List<HlsRung> {
        if (!playlist.trimStart().startsWith("#EXTM3U")) return emptyList()
        return playlist
            .lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("#EXT-X-STREAM-INF:") }
            .mapNotNull { line ->
                val attrs = attributes(line.substringAfter(':'))
                val size = attrs["RESOLUTION"]?.split('x', 'X')?.mapNotNull { it.trim().toIntOrNull() } ?: return@mapNotNull null
                if (size.size != 2 || size[0] <= 0 || size[1] <= 0) return@mapNotNull null
                // The peak, which is what a player compares its bitrate cap against.
                val bandwidth = attrs["BANDWIDTH"]?.toLongOrNull() ?: 0L
                HlsRung(size[0], size[1], bandwidth)
            }.groupBy { it.tier }
            .map { (_, same) -> same.maxBy { it.bandwidth } }
            .sortedByDescending { it.tier }
            .toList()
    }

    /** The quality list a player shows: nothing when the stream has a single size, since there is nothing to choose. */
    public fun tracks(rungs: List<HlsRung>): List<InkVideoTrack> =
        if (rungs.size < 2) emptyList() else rungs.map { InkVideoTrack("q:${it.tier}", qualityLabel(it.tier)) }

    /** The rung for a track id from [tracks], or null for Auto or an id this ladder does not have. */
    public fun rung(
        rungs: List<HlsRung>,
        id: String?,
    ): HlsRung? {
        val tier = id?.removePrefix("q:")?.toIntOrNull() ?: return null
        return rungs.firstOrNull { it.tier == tier }
    }

    // KEY=value pairs, where a quoted value may hold commas.
    private fun attributes(text: String): Map<String, String> {
        val out = mutableMapOf<String, String>()
        var i = 0
        while (i < text.length) {
            val eq = text.indexOf('=', i).takeIf { it >= 0 } ?: break
            val key =
                text
                    .substring(i, eq)
                    .trim()
                    .trimStart(',')
                    .trim()
            var j = eq + 1
            val value: String
            if (j < text.length && text[j] == '"') {
                val close = text.indexOf('"', j + 1).takeIf { it >= 0 } ?: text.length
                value = text.substring(j + 1, close)
                j = close + 1
            } else {
                val comma = text.indexOf(',', j).takeIf { it >= 0 } ?: text.length
                value = text.substring(j, comma)
                j = comma
            }
            out[key.uppercase()] = value.trim()
            i = j + 1
        }
        return out
    }
}
