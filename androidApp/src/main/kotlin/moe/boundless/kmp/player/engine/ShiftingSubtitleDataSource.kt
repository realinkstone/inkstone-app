package moe.boundless.kmp.player.engine

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import moe.boundless.kmp.player.logic.SubtitleKinds
import moe.boundless.kmp.player.logic.SubtitleOffsets
import moe.boundless.kmp.player.logic.SubtitleShift

/**
 * Reads a subtitle file the way [upstream] does, except that a file a source gave an `offset` for, and a SubRip file, is read whole,
 * moved in time by [SubtitleShift] and handed on as UTF-8 text. Media3 has no setting for the offset on a sideloaded file, and its
 * SubRip reader skips a time line that is not `hh:mm:ss,mmm`, which a SubRip file with periods or centiseconds shows nothing from. A
 * subtitle file is small. Any other file with no offset passes straight through, untouched.
 */
@OptIn(UnstableApi::class)
internal class ShiftingSubtitleDataSource(
    private val upstream: DataSource,
) : DataSource {
    private var shifted: ByteArray? = null
    private var position = 0
    private var uri: Uri? = null

    override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        shifted = null
        val address = dataSpec.uri.toString()
        val offset = SubtitleOffsets.of(address)
        val subRip = SubtitleKinds.isSubRip(address)
        if (offset == 0 && !subRip) return upstream.open(dataSpec)
        val whole =
            try {
                upstream.open(dataSpec)
                upstream.readAllBytes()
            } finally {
                upstream.close()
            }
        val text = decode(whole)
        val bytes = (if (subRip) SubtitleShift.subRip(text, offset) else SubtitleShift.apply(text, offset)).toByteArray(Charsets.UTF_8)
        shifted = bytes
        uri = dataSpec.uri
        position = dataSpec.position.coerceIn(0L, bytes.size.toLong()).toInt()
        val left = (bytes.size - position).toLong()
        return if (dataSpec.length == C.LENGTH_UNSET.toLong()) left else minOf(left, dataSpec.length)
    }

    override fun read(
        buffer: ByteArray,
        offset: Int,
        length: Int,
    ): Int {
        val bytes = shifted ?: return upstream.read(buffer, offset, length)
        if (length == 0) return 0
        if (position >= bytes.size) return C.RESULT_END_OF_INPUT
        val count = minOf(length, bytes.size - position)
        System.arraycopy(bytes, position, buffer, offset, count)
        position += count
        return count
    }

    override fun getUri(): Uri? = if (shifted != null) uri else upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        shifted = null
        upstream.close()
    }

    private fun DataSource.readAllBytes(): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(READ_CHUNK)
        while (true) {
            val count = read(chunk, 0, chunk.size)
            if (count == C.RESULT_END_OF_INPUT) break
            out.write(chunk, 0, count)
        }
        return out.toByteArray()
    }

    /** UTF-16 when the file says so by its byte order mark, else UTF-8 (a UTF-8 mark is dropped). */
    private fun decode(bytes: ByteArray): String =
        when {
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() -> {
                String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            }

            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() -> {
                String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            }

            bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() -> {
                String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
            }

            else -> {
                String(bytes, Charsets.UTF_8)
            }
        }

    /** Gives each file its own reader, as [DataSource.Factory] asks. */
    class Factory(
        private val upstream: DataSource.Factory,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource = ShiftingSubtitleDataSource(upstream.createDataSource())
    }

    private companion object {
        const val READ_CHUNK = 16 * 1024
    }
}
