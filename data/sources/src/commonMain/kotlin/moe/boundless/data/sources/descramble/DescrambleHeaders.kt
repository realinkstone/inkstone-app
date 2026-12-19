package moe.boundless.data.sources.descramble

private const val HEADER_ENCODING_SEED = "x-enc-seed"
private const val HEADER_ENCODING_LENGTH = "x-enc-len"
private const val HEADER_ENCODING_ALGO = "x-enc-algo"
private const val HEADER_SCRAMBLE_GRID = "x-scramble-grid"
private const val HEADER_SCRAMBLE_SEED = "x-scramble-seed"
private const val HEADER_SCRAMBLE_ALGO = "x-scramble-algo"
private const val HEADER_SCRAMBLE_HASH = "x-scramble-hash"

private const val GRID_VALUE = "5x5"
private const val ALGO_FIRST = "1"
private const val ALGO_SECOND = "2"
private const val ALGO_XORSHIFT = "3"

private const val HASH_FIRST_KEY = "03632"
private const val HASH_FIRST_VALUE = 58414L
private const val HASH_SECOND_KEY = "02900"
private const val HASH_SECOND_VALUE = 117532L

/** Layer one is asked for: XOR the first [length] bytes with the keystream of [algo] from [seed]. */
internal class ByteEncoding(
    val seed: Long,
    val length: Long,
    val algo: String?,
)

/** Layer two is asked for: shuffle the 5 by 5 tiles from [seed], already combined with the hash, with xorshift when [useXorshift]. */
internal class TileScramble(
    val seed: Long,
    val useXorshift: Boolean,
)

/** Which of the two layers a response asks for. A layer that is null is skipped. */
internal class DescrambleRequest(
    val encoding: ByteEncoding?,
    val scramble: TileScramble?,
)

/**
 * Reads the layers a response asks for from its [headers], whose names compare ignoring case. A layer is skipped, not
 * failed, when its headers are absent or not usable: byte encoding needs a seed that parses and is not zero and a length
 * that parses, and the tile shuffle needs the grid header to be exactly `5x5`, an algorithm that is absent or 1, 2 or 3,
 * and a seed that parses and is not zero.
 */
internal fun readDescrambleHeaders(headers: Map<String, String>): DescrambleRequest {
    val lower = headers.entries.associate { it.key.lowercase() to it.value }
    return DescrambleRequest(encodingOf(lower), scrambleOf(lower))
}

private fun encodingOf(lower: Map<String, String>): ByteEncoding? {
    val seed = lower[HEADER_ENCODING_SEED]?.let(::parseDartInt)
    val length = lower[HEADER_ENCODING_LENGTH]?.let(::parseDartInt)
    if (seed == null || seed == 0L || length == null) return null
    return ByteEncoding(seed, length, lower[HEADER_ENCODING_ALGO])
}

private fun scrambleOf(lower: Map<String, String>): TileScramble? {
    val algo = lower[HEADER_SCRAMBLE_ALGO]
    val seed = lower[HEADER_SCRAMBLE_SEED]?.let(::parseDartInt)
    val recognized = algo == null || algo == ALGO_FIRST || algo == ALGO_SECOND || algo == ALGO_XORSHIFT
    if (lower[HEADER_SCRAMBLE_GRID] != GRID_VALUE || !recognized || seed == null || seed == 0L) return null
    return TileScramble(seed xor scrambleHashOf(lower[HEADER_SCRAMBLE_HASH]), algo == ALGO_XORSHIFT)
}

/** The two hash values the scrambler is known to use. The header is trimmed, and anything else counts as 0. */
private fun scrambleHashOf(hash: String?): Long =
    when (hash?.trimDart()) {
        HASH_FIRST_KEY -> HASH_FIRST_VALUE
        HASH_SECOND_KEY -> HASH_SECOND_VALUE
        else -> 0L
    }
