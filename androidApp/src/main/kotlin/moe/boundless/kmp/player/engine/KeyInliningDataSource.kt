package moe.boundless.kmp.player.engine

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.min

/**
 * Reads an HLS playlist with the AES-128 key of the stream in place of its key address ([HlsKeys.inline]) and everything else
 * as it is. A download goes through this, so the playlists it keeps hold the key and the key address is never asked for, and a
 * saved stream plays offline with no key address to reach. A playlist is told by its first line; any other answer, a segment
 * above all, is passed through with no more than its first bytes held back.
 */
@OptIn(UnstableApi::class)
internal class KeyInliningDataSource(
    private val upstream: DataSource,
    private val key: ByteArray,
) : DataSource {
    private var head = ByteArray(0)
    private var headAt = 0
    private var rewritten: ByteArray? = null
    private var rewrittenAt = 0

    override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        reset()
        val length = upstream.open(dataSpec)
        // A read that starts inside the file is never the start of a playlist.
        if (dataSpec.position != 0L) return length
        head = readHead()
        if (!HlsKeys.isPlaylist(head)) return length
        val text = (head + readRest()).decodeToString()
        val out = HlsKeys.inline(text, key).encodeToByteArray()
        rewritten = out
        head = ByteArray(0)
        return out.size.toLong()
    }

    override fun read(
        buffer: ByteArray,
        offset: Int,
        length: Int,
    ): Int {
        if (length == 0) return 0
        rewritten?.let { whole ->
            val left = whole.size - rewrittenAt
            if (left <= 0) return C.RESULT_END_OF_INPUT
            val count = min(left, length)
            System.arraycopy(whole, rewrittenAt, buffer, offset, count)
            rewrittenAt += count
            return count
        }
        if (headAt < head.size) {
            val count = min(head.size - headAt, length)
            System.arraycopy(head, headAt, buffer, offset, count)
            headAt += count
            return count
        }
        return upstream.read(buffer, offset, length)
    }

    override fun getUri() = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        reset()
        upstream.close()
    }

    private fun reset() {
        head = ByteArray(0)
        headAt = 0
        rewritten = null
        rewrittenAt = 0
    }

    // The first bytes of the answer, fewer when it ends first.
    private fun readHead(): ByteArray {
        val out = ByteArrayOutputStream()
        val chunk = ByteArray(HEAD_BYTES)
        while (out.size() < HEAD_BYTES) {
            val count = upstream.read(chunk, 0, HEAD_BYTES - out.size())
            if (count == C.RESULT_END_OF_INPUT) break
            out.write(chunk, 0, count)
        }
        return out.toByteArray()
    }

    // The rest of a playlist. A playlist longer than any real one is not read whole.
    private fun readRest(): ByteArray {
        val out = ByteArrayOutputStream()
        val chunk = ByteArray(CHUNK)
        while (true) {
            val count = upstream.read(chunk, 0, CHUNK)
            if (count == C.RESULT_END_OF_INPUT) return out.toByteArray()
            out.write(chunk, 0, count)
            if (out.size() > MAX_PLAYLIST_BYTES) throw IOException("The playlist is too long to read.")
        }
    }

    private companion object {
        const val HEAD_BYTES = 16
        const val CHUNK = 8 * 1024
        const val MAX_PLAYLIST_BYTES = 8 * 1024 * 1024
    }
}
