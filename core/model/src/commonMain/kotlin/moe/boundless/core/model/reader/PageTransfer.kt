package moe.boundless.core.model.reader

/**
 * How far a page has got while its bytes arrive, and the words for it (the Flutter reader's "123 KB / 1.4 MB"). A page that has no
 * known size shows only what has come; one that has shows a share. Pure, so both platforms read the same words from one test.
 */
public object PageTransfer {
    private const val KB = 1024L
    private const val MB = KB * 1024L

    /** The share of the page that has come, 0 to 1, or null when the size is not known (no length from the host). */
    public fun fraction(
        loaded: Long,
        total: Long?,
    ): Float? = if (total == null || total <= 0L) null else (loaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)

    /** A size as the reader reads it: "120 KB" under a megabyte, "1.4 MB" from there. */
    public fun size(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return if (safe < MB) "${(safe + KB / 2) / KB} KB" else "${tenths(safe.toDouble() / MB)} MB"
    }

    /** "120 KB / 1.4 MB", or "120 KB" while the total is not known. A total under a kilobyte or below what came is no page size. */
    public fun readout(
        loaded: Long,
        total: Long?,
    ): String = if (total != null && total >= KB && total >= loaded) "${size(loaded)} / ${size(total)}" else size(loaded)

    // One decimal place without a locale: 1.449 MB is "1.4", 1.45 is "1.5".
    private fun tenths(value: Double): String {
        val rounded = (value * 10 + 0.5).toLong()
        return "${rounded / 10}.${rounded % 10}"
    }
}
