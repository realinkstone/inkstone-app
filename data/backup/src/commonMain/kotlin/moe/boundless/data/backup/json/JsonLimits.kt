package moe.boundless.data.backup.json

/** The caps of backup 11 that keep a hostile file from exhausting memory. A pass over a file fails when one is crossed. */
internal class JsonLimits(
    /** The most containers open at once. */
    val maxDepth: Int = MAX_DEPTH,
    /** The most bytes between the quotes of one string, escapes counted as written. */
    val maxStringBytes: Long = MAX_STRING_BYTES,
    /** The most elements of one array and members of one object. */
    val maxElements: Int = MAX_ELEMENTS,
) {
    companion object {
        const val MAX_DEPTH: Int = 64
        const val MAX_STRING_BYTES: Long = 1024L * 1024L
        const val MAX_ELEMENTS: Int = 250_000

        /** A number longer than this is not a number a backup holds. */
        const val MAX_NUMBER_CHARS: Int = 1024
    }
}
