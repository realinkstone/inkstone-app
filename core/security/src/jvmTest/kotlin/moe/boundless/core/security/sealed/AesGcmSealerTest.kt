package moe.boundless.core.security.sealed

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import java.security.ProviderException
import javax.crypto.SecretKey
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull

/** The sealing Android runs, with a software key in place of the Keystore. */
class AesGcmSealerTest {
    private val keys = SoftwareKeys()
    private val sealer = AesGcmSealer(keys)
    private val aad = "source-setting/a/password".encodeToByteArray()

    private fun seal(
        plain: ByteArray,
        associatedData: ByteArray = aad,
    ): ByteArray = assertIs<Outcome.Success<ByteArray>>(sealer.seal(plain, associatedData)).value

    private fun open(
        sealed: ByteArray,
        associatedData: ByteArray = aad,
        from: Sealer = sealer,
    ): ByteArray? = assertIs<Outcome.Success<ByteArray?>>(from.open(sealed, associatedData)).value

    @Test
    fun `a sealed value opens to the same bytes`() {
        val plain = "hunter2 passé中文🔒".encodeToByteArray()

        assertContentEquals(plain, open(seal(plain)))
    }

    @Test
    fun `an empty value is sealed and opened`() {
        assertContentEquals(ByteArray(0), open(seal(ByteArray(0))))
    }

    @Test
    fun `a seal is a twelve byte iv then the ciphertext then a sixteen byte tag`() {
        assertEquals(12 + 7 + 16, seal(ByteArray(7)).size)
    }

    @Test
    fun `sealing the same value twice gives different bytes`() {
        val plain = "same".encodeToByteArray()

        val first = seal(plain)
        val second = seal(plain)

        assertFalse(first.contentEquals(second))
        assertFalse(first.copyOfRange(0, 12).contentEquals(second.copyOfRange(0, 12)))
        assertContentEquals(plain, open(first))
        assertContentEquals(plain, open(second))
    }

    @Test
    fun `other associated data does not open`() {
        assertNull(open(seal("v".encodeToByteArray()), associatedData = "other-key".encodeToByteArray()))
    }

    @Test
    fun `a changed byte anywhere does not open`() {
        val sealed = seal("a value long enough to have a body".encodeToByteArray())

        for (index in sealed.indices) {
            val changed = sealed.copyOf()
            changed[index] = (changed[index].toInt() xor 1).toByte()
            assertNull(open(changed), "byte $index")
        }
    }

    @Test
    fun `bytes too short to hold an iv and a tag do not open`() {
        assertNull(open(ByteArray(0)))
        assertNull(open(ByteArray(27)))
    }

    @Test
    fun `another key does not open`() {
        val sealed = seal("v".encodeToByteArray())

        assertNull(open(sealed, from = AesGcmSealer(SoftwareKeys())))
    }

    @Test
    fun `a key that is gone opens nothing and a seal makes a new one`() {
        val sealed = seal("v".encodeToByteArray())
        keys.lose()

        assertNull(open(sealed))
        val fresh = seal("w".encodeToByteArray())
        assertContentEquals("w".encodeToByteArray(), open(fresh))
        assertNull(open(sealed))
    }

    @Test
    fun `a keystore that fails to give the key fails the seal`() {
        val failing = AesGcmSealer(ThrowingKeys(ProviderException("keystore down")))

        val failure = assertIs<Outcome.Failure>(failing.seal(ByteArray(1), aad))

        assertIs<AppError.Storage>(failure.error)
    }

    @Test
    fun `a keystore that fails to give the key fails the open instead of reading absent`() {
        val sealed = seal("v".encodeToByteArray())
        val failing = AesGcmSealer(ThrowingKeys(ProviderException("keystore down")))

        val failure = assertIs<Outcome.Failure>(failing.open(sealed, aad))

        assertIs<AppError.Storage>(failure.error)
    }

    @Test
    fun `a cancellation is never turned into a failure`() {
        val cancelling = AesGcmSealer(ThrowingKeys(CancellationException("cancelled")))

        assertFailsWith<CancellationException> { cancelling.seal(ByteArray(1), aad) }
        assertFailsWith<CancellationException> { cancelling.open(ByteArray(40), aad) }
    }

    private class ThrowingKeys(
        private val error: RuntimeException,
    ) : KeySource {
        override fun existing(): SecretKey? = throw error

        override fun obtain(): SecretKey = throw error
    }
}
