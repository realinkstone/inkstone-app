package moe.boundless.kmp.player.engine

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.hls.playlist.DefaultHlsPlaylistParserFactory
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParserFactory
import androidx.media3.exoplayer.upstream.ParsingLoadable
import java.io.ByteArrayInputStream
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import androidx.annotation.OptIn as AndroidOptIn

/** The AES-128 key a source sends with a stream (`VideoStream.hlsKey`), as the 16 bytes the player needs. */
@OptIn(ExperimentalEncodingApi::class)
internal object HlsKeys {
    /** 32 hex characters (any case, blank space around) as 16 bytes; anything else is null. */
    fun bytesOf(hex: String?): ByteArray? {
        val text = hex?.trim() ?: return null
        if (text.length != KEY_HEX_LENGTH) return null
        val bytes = ByteArray(KEY_HEX_LENGTH / 2)
        for (index in bytes.indices) {
            val high = Character.digit(text[index * 2], HEX)
            val low = Character.digit(text[index * 2 + 1], HEX)
            if (high < 0 || low < 0) return null
            bytes[index] = (high shl 4 or low).toByte()
        }
        return bytes
    }

    /**
     * The playlist [text] with the address of every AES-128 key (`EXT-X-KEY`, `EXT-X-SESSION-KEY`) replaced by a `data:` address that
     * holds [key] itself, so the player never asks the key address for it. Other methods (SAMPLE-AES, NONE) and lines that are not
     * key tags are left as they are, and a playlist with no key line comes back unchanged.
     */
    fun inline(
        text: String,
        key: ByteArray,
    ): String {
        if (!text.contains("EXT-X-KEY") && !text.contains("EXT-X-SESSION-KEY")) return text
        val address = "data:text/plain;base64," + Base64.Default.encode(key)
        return text
            .split("\n")
            .joinToString("\n") { line ->
                val body = line.trimStart()
                val isKey = body.startsWith("#EXT-X-KEY:") || body.startsWith("#EXT-X-SESSION-KEY:")
                if (isKey && AES_128.containsMatchIn(body)) URI_ATTRIBUTE.replace(line) { "${it.groupValues[1]}URI=\"$address\"" } else line
            }
    }

    /** Whether [head], the first bytes of an answer, is the start of an HLS playlist: `#EXTM3U` after a byte order mark or blank space. */
    fun isPlaylist(head: ByteArray): Boolean =
        head.decodeToString().trimStart { it.isWhitespace() || it == BYTE_ORDER_MARK }.startsWith("#EXTM3U")

    // Written as a number: a formatter rewrites the escape of this character into the character, which then disappears.
    private val BYTE_ORDER_MARK = 0xFEFF.toChar()

    private const val KEY_HEX_LENGTH = 32
    private const val HEX = 16

    // A whole attribute: METHOD=AES-128 between a colon or comma and a comma or the end, and URI= not as PUBLISHER-URI.
    private val AES_128 = Regex("""[:,]\s*METHOD=AES-128(?:,|\s*$)""")
    private val URI_ATTRIBUTE = Regex("""([:,\s])URI="[^"]*"""")
}

/**
 * Reads the playlists of one stream with its [key] in place of the key address (see [HlsKeys.inline]). The playlist is read whole and
 * parsed by the stock parser, so everything else about it is unchanged.
 */
@AndroidOptIn(UnstableApi::class)
internal class KeyedHlsPlaylistParserFactory(
    private val key: ByteArray,
    private val stock: HlsPlaylistParserFactory = DefaultHlsPlaylistParserFactory(),
) : HlsPlaylistParserFactory {
    override fun createPlaylistParser(): ParsingLoadable.Parser<HlsPlaylist> = keyed(stock.createPlaylistParser())

    override fun createPlaylistParser(
        multivariantPlaylist: HlsMultivariantPlaylist,
        previousMediaPlaylist: HlsMediaPlaylist?,
    ): ParsingLoadable.Parser<HlsPlaylist> = keyed(stock.createPlaylistParser(multivariantPlaylist, previousMediaPlaylist))

    private fun keyed(inner: ParsingLoadable.Parser<HlsPlaylist>): ParsingLoadable.Parser<HlsPlaylist> =
        ParsingLoadable.Parser { uri, input ->
            val text = input.readBytes().decodeToString()
            inner.parse(uri, ByteArrayInputStream(HlsKeys.inline(text, key).encodeToByteArray()))
        }
}
