package moe.boundless.data.backup.container

import okio.Buffer
import okio.IOException
import okio.Source
import okio.Timeout

/** Raised by a [CappedSource] when more than its limit has been read. A stream can only report a failure by throwing. */
internal class ExpandedSizeException(
    limit: Long,
) : IOException("More than $limit bytes")

/**
 * Passes [delegate] through and fails once more than [limit] bytes have flowed. Placed after the inflater, it stops a
 * gzip bomb within one read of the cap.
 */
internal class CappedSource(
    private val delegate: Source,
    private val limit: Long,
) : Source {
    private var total = 0L

    override fun read(
        sink: Buffer,
        byteCount: Long,
    ): Long {
        val read = delegate.read(sink, byteCount)
        if (read > 0) {
            total += read
            if (total > limit) throw ExpandedSizeException(limit)
        }
        return read
    }

    override fun timeout(): Timeout = delegate.timeout()

    override fun close() = delegate.close()
}
