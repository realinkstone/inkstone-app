package moe.boundless.data.backup.container

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The GCM mode of [GcmCore] over a plain AES, checked against the one the JVM ships and against the NIST vector. */
class GcmCoreTest {
    private class JcaAes(
        key: ByteArray,
    ) : AesKey {
        private val spec = SecretKeySpec(key, "AES")

        override fun encryptBlock(block: ByteArray): ByteArray =
            Cipher.getInstance("AES/ECB/NoPadding").run {
                init(Cipher.ENCRYPT_MODE, spec)
                doFinal(block)
            }

        override fun counterXor(
            counter: ByteArray,
            data: ByteArray,
        ): ByteArray =
            Cipher.getInstance("AES/CTR/NoPadding").run {
                init(Cipher.ENCRYPT_MODE, spec, IvParameterSpec(counter))
                doFinal(data)
            }
    }

    private fun hex(text: String): ByteArray = ByteArray(text.length / 2) { text.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    private fun ByteArray.toHex(): String = joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    @Test
    fun `it gives the NIST vector for a zero key, a zero nonce and one zero block`() {
        val core = GcmCore(JcaAes(ByteArray(32)))

        val sealed = core.seal(ByteArray(12), ByteArray(16))

        assertEquals("cea7403d4d606b6e074ec5d3baf39d18" + "d0d1c8a799996bf0265b98b5d48ab919", sealed.toHex())
    }

    @Test
    fun `it seals as the JVM GCM does for every length from empty to a few blocks`() {
        val random = SecureRandom()
        repeat(40) { length ->
            val key = ByteArray(32).also(random::nextBytes)
            val nonce = ByteArray(12).also(random::nextBytes)
            val plain = ByteArray(length * 7).also(random::nextBytes)
            val jca =
                Cipher.getInstance("AES/GCM/NoPadding").run {
                    init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
                    doFinal(plain)
                }

            assertContentEquals(jca, GcmCore(JcaAes(key)).seal(nonce, plain), "length ${plain.size}")
        }
    }

    @Test
    fun `it opens what the JVM GCM sealed`() {
        val random = SecureRandom()
        val key = ByteArray(32).also(random::nextBytes)
        val nonce = ByteArray(12).also(random::nextBytes)
        val plain = ByteArray(10_000).also(random::nextBytes)
        val jca =
            Cipher.getInstance("AES/GCM/NoPadding").run {
                init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
                doFinal(plain)
            }

        assertContentEquals(plain, GcmCore(JcaAes(key)).open(nonce, jca))
    }

    @Test
    fun `a wrong key, a flipped bit and a short input all fail the tag`() {
        val random = SecureRandom()
        val key = ByteArray(32).also(random::nextBytes)
        val nonce = ByteArray(12).also(random::nextBytes)
        val sealed = GcmCore(JcaAes(key)).seal(nonce, "boundless".encodeToByteArray())

        assertNull(GcmCore(JcaAes(ByteArray(32).also(random::nextBytes))).open(nonce, sealed))
        assertNull(GcmCore(JcaAes(key)).open(nonce, sealed.copyOf().also { it[0] = (it[0].toInt() xor 1).toByte() }))
        assertNull(GcmCore(JcaAes(key)).open(nonce, ByteArray(15)))
    }
}
