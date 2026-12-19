package moe.boundless.data.backup.container

/** AES under one key, as AES GCM needs it: a block and a counter mode. A platform with an AES but no GCM supplies this. */
internal interface AesKey {
    /** One 16 byte block through AES. */
    fun encryptBlock(block: ByteArray): ByteArray

    /** [data] XORed with the AES counter keystream that starts at the 16 byte [counter] block and counts up as a big endian number. */
    fun counterXor(
        counter: ByteArray,
        data: ByteArray,
    ): ByteArray
}

/**
 * AES 256 GCM with a 96 bit nonce, no associated data and a 128 bit tag appended to the ciphertext: what the Flutter container uses
 * (backup design 3.1). The mode is NIST SP 800 38D over [AesKey], so a platform that has the block cipher but not the mode can
 * still read and write the file. The tag is compared without stopping at the first difference.
 */
internal class GcmCore(
    private val aes: AesKey,
) {
    private val hashKey: LongArray = pair(aes.encryptBlock(ByteArray(BLOCK)))

    /** [plain] encrypted: the ciphertext followed by its tag. */
    fun seal(
        nonce: ByteArray,
        plain: ByteArray,
    ): ByteArray {
        require(nonce.size == NONCE) { "The nonce is 12 bytes." }
        val counter = firstCounter(nonce)
        val body = aes.counterXor(increment(counter), plain)
        val tag = tagOf(counter, body)
        return body + tag
    }

    /** The plaintext of [sealed] (ciphertext then tag), or null when the tag does not match: a wrong key, a damaged file. */
    fun open(
        nonce: ByteArray,
        sealed: ByteArray,
    ): ByteArray? {
        require(nonce.size == NONCE) { "The nonce is 12 bytes." }
        if (sealed.size < TAG) return null
        val body = sealed.copyOfRange(0, sealed.size - TAG)
        val tag = sealed.copyOfRange(sealed.size - TAG, sealed.size)
        val counter = firstCounter(nonce)
        val expected = tagOf(counter, body)
        var difference = 0
        for (i in 0 until TAG) difference = difference or (expected[i].toInt() xor tag[i].toInt())
        if (difference != 0) return null
        return aes.counterXor(increment(counter), body)
    }

    // The tag is the first counter block's keystream XOR the GHASH of the ciphertext and the lengths.
    private fun tagOf(
        counter: ByteArray,
        body: ByteArray,
    ): ByteArray {
        var y = longArrayOf(0L, 0L)
        var offset = 0
        val block = ByteArray(BLOCK)
        while (offset < body.size) {
            val count = minOf(BLOCK, body.size - offset)
            block.fill(0)
            body.copyInto(block, 0, offset, offset + count)
            y = multiply(xor(y, pair(block)), hashKey)
            offset += BLOCK
        }
        // The length block: the associated data is empty, the ciphertext is body.size bytes, both counted in bits.
        val lengths = longArrayOf(0L, body.size.toLong() * BITS_PER_BYTE)
        y = multiply(xor(y, lengths), hashKey)
        val mask = aes.encryptBlock(counter)
        val hash = bytes(y)
        return ByteArray(TAG) { (hash[it].toInt() xor mask[it].toInt()).toByte() }
    }

    private fun firstCounter(nonce: ByteArray): ByteArray {
        val counter = ByteArray(BLOCK)
        nonce.copyInto(counter)
        counter[BLOCK - 1] = 1
        return counter
    }

    private fun increment(counter: ByteArray): ByteArray {
        val next = counter.copyOf()
        var i = BLOCK - 1
        while (i >= BLOCK - COUNTER_BYTES) {
            next[i] = (next[i] + 1).toByte()
            if (next[i].toInt() != 0) break
            i--
        }
        return next
    }

    // A block as two big endian 64 bit halves, the high half first.
    private fun pair(block: ByteArray): LongArray {
        var high = 0L
        var low = 0L
        for (i in 0 until HALF) high = (high shl BITS_PER_BYTE) or (block[i].toLong() and BYTE_MASK)
        for (i in HALF until BLOCK) low = (low shl BITS_PER_BYTE) or (block[i].toLong() and BYTE_MASK)
        return longArrayOf(high, low)
    }

    private fun bytes(pair: LongArray): ByteArray {
        val block = ByteArray(BLOCK)
        for (i in 0 until HALF) {
            block[i] = (pair[0] ushr (BITS_PER_BYTE * (HALF - 1 - i))).toByte()
            block[HALF + i] = (pair[1] ushr (BITS_PER_BYTE * (HALF - 1 - i))).toByte()
        }
        return block
    }

    private fun xor(
        a: LongArray,
        b: LongArray,
    ): LongArray = longArrayOf(a[0] xor b[0], a[1] xor b[1])

    // Multiplication in GF(2^128) with the GCM polynomial, bit by bit from the most significant end of [x].
    private fun multiply(
        x: LongArray,
        y: LongArray,
    ): LongArray {
        var zHigh = 0L
        var zLow = 0L
        var vHigh = y[0]
        var vLow = y[1]
        for (i in 0 until BLOCK * BITS_PER_BYTE) {
            val word = if (i < HALF * BITS_PER_BYTE) x[0] else x[1]
            val bit = (word ushr (LAST_BIT - i % (HALF * BITS_PER_BYTE))) and 1L
            if (bit == 1L) {
                zHigh = zHigh xor vHigh
                zLow = zLow xor vLow
            }
            val carry = vLow and 1L
            vLow = (vLow ushr 1) or (vHigh shl LAST_BIT)
            vHigh = vHigh ushr 1
            if (carry == 1L) vHigh = vHigh xor REDUCTION
        }
        return longArrayOf(zHigh, zLow)
    }

    private companion object {
        const val BLOCK = 16
        const val HALF = 8
        const val NONCE = 12
        const val TAG = 16
        const val COUNTER_BYTES = 4
        const val BITS_PER_BYTE = 8
        const val LAST_BIT = 63
        const val BYTE_MASK = 0xFFL

        // x^128 + x^7 + x^2 + x + 1, reduced: the high bits 11100001 followed by zeros.
        const val REDUCTION: Long = -0x1F00000000000000L
    }
}
