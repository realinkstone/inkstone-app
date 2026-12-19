package moe.boundless.data.sources.descramble

private const val ENCODING_MULTIPLIER = 1000005
private const val ENCODING_INCREMENT = 1234567891
private const val SHUFFLE_MULTIPLIER = 1664525
private const val SHUFFLE_INCREMENT = 1013904223
private const val XORSHIFT_LEFT_FIRST = 13
private const val XORSHIFT_RIGHT = 17
private const val XORSHIFT_LEFT_SECOND = 5

// Every generator below works on the low 32 bits of the header seed. Int arithmetic wraps at 32 bits, which is what the
// Dart code spells out with masks on a 64 bit int, so the same sequences come out.

/** One step of the 32 bit xorshift generator (13, 17, 5). */
internal fun nextXorshift(state: Int): Int {
    var next = state
    next = next xor (next shl XORSHIFT_LEFT_FIRST)
    next = next xor (next ushr XORSHIFT_RIGHT)
    next = next xor (next shl XORSHIFT_LEFT_SECOND)
    return next
}

/** One step of the linear congruential generator that makes the byte keystream. */
internal fun nextEncodingLcg(state: Int): Int = state * ENCODING_MULTIPLIER + ENCODING_INCREMENT

/** One step of the linear congruential generator that shuffles the tiles. */
internal fun nextShuffleLcg(state: Int): Int = state * SHUFFLE_MULTIPLIER + SHUFFLE_INCREMENT
