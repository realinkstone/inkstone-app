package moe.boundless.data.sources.descramble

private const val SIGNATURE_LENGTH = 12
private const val BYTE_MASK = 0xFF
private const val HIGH_BYTE_SHIFT = 24
private const val ALGORITHM_AMBIGUOUS = "2"

private const val JPEG_FIRST = 0xFF
private const val JPEG_SECOND = 0xD8
private const val PNG_FIRST = 0x89
private const val PNG_P = 0x50
private const val PNG_N = 0x4E
private const val PNG_G = 0x47
private const val RIFF_R = 0x52
private const val RIFF_I = 0x49
private const val RIFF_F = 0x46
private const val WEBP_W = 0x57
private const val WEBP_E = 0x45
private const val WEBP_B = 0x42
private const val WEBP_P = 0x50
private const val WEBP_TAG_START = 8

/**
 * Undoes the byte level obfuscation: XORs the first `min(length, size)` bytes with a keystream and returns a copy,
 * leaving [data] alone. Any algorithm but `2` is the plain linear congruential keystream. Algorithm `2` is ambiguous
 * between three xorshift variants and that keystream, so the first of the four that leaves a JPEG, PNG or WebP
 * signature wins, and the first variant is kept when none does.
 */
internal fun decodeEncodedBytes(
    data: ByteArray,
    seed: Long,
    length: Long,
    algo: String?,
): ByteArray {
    if (algo != ALGORITHM_AMBIGUOUS) return Keystream.Lcg.xor(data, seed, length)
    // A signature lives in the first twelve bytes, so each candidate is tried on that prefix and only the winner
    // pays for a copy of the whole file. Under twelve bytes none can match, which falls through to the first.
    if (data.size >= SIGNATURE_LENGTH) {
        val prefix = data.copyOf(SIGNATURE_LENGTH)
        for (candidate in Keystream.entries) {
            if (hasImageSignature(candidate.xor(prefix, seed, length))) return candidate.xor(data, seed, length)
        }
    }
    return Keystream.entries.first().xor(data, seed, length)
}

/** The keystreams algorithm `2` may mean, in the order they are tried. */
internal enum class Keystream {
    /** Xorshift from the seed with its lowest bit set, low byte of each state. */
    XorshiftOddLow,

    /** Xorshift from the seed as it is, low byte of each state. */
    XorshiftRawLow,

    /** Xorshift from the seed with its lowest bit set, high byte of each state. */
    XorshiftOddHigh,

    /** The linear congruential generator, high byte of each state. */
    Lcg,
    ;

    fun xor(
        data: ByteArray,
        seed: Long,
        length: Long,
    ): ByteArray =
        when (this) {
            XorshiftOddLow -> xorKeystream(data, seed or 1L, length, ::nextXorshift) { it and BYTE_MASK }
            XorshiftRawLow -> xorKeystream(data, seed, length, ::nextXorshift) { it and BYTE_MASK }
            XorshiftOddHigh -> xorKeystream(data, seed or 1L, length, ::nextXorshift) { it ushr HIGH_BYTE_SHIFT }
            Lcg -> xorKeystream(data, seed, length, ::nextEncodingLcg) { it ushr HIGH_BYTE_SHIFT }
        }
}

private inline fun xorKeystream(
    data: ByteArray,
    seed: Long,
    length: Long,
    advance: (Int) -> Int,
    keyOf: (Int) -> Int,
): ByteArray {
    val result = data.copyOf()
    // Clamp as a Long: narrowing a very negative length to Int first would wrap it into a positive count.
    val limit = length.coerceIn(0L, result.size.toLong()).toInt()
    var state = seed.toInt()
    for (index in 0 until limit) {
        state = advance(state)
        result[index] = (result[index].toInt() xor keyOf(state)).toByte()
    }
    return result
}

/** Whether [data] starts like a JPEG, a PNG or a WebP file. Anything under twelve bytes is none of them. */
internal fun hasImageSignature(data: ByteArray): Boolean {
    if (data.size < SIGNATURE_LENGTH) return false

    fun at(index: Int): Int = data[index].toInt() and BYTE_MASK
    val jpeg = at(0) == JPEG_FIRST && at(1) == JPEG_SECOND
    val png = at(0) == PNG_FIRST && at(1) == PNG_P && at(2) == PNG_N && at(3) == PNG_G
    val webp =
        at(0) == RIFF_R && at(1) == RIFF_I && at(2) == RIFF_F && at(3) == RIFF_F &&
            at(WEBP_TAG_START) == WEBP_W && at(WEBP_TAG_START + 1) == WEBP_E &&
            at(WEBP_TAG_START + 2) == WEBP_B && at(WEBP_TAG_START + 3) == WEBP_P
    return jpeg || png || webp
}
