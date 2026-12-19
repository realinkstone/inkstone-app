package moe.boundless.kmp.ui.images

import android.graphics.Canvas
import coil3.Image
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class DiskEvictingDecoderTest {
    private object FakeImage : Image {
        override val size: Long = 4L
        override val width: Int = 1
        override val height: Int = 1
        override val shareable: Boolean = true

        override fun draw(canvas: Canvas) = Unit
    }

    private class FakeDecoder(
        private val outcome: () -> DecodeResult?,
    ) : Decoder {
        override suspend fun decode(): DecodeResult? = outcome()
    }

    private val evicted = mutableListOf<String>()

    private fun decoder(
        key: String? = "img1|mangadex|https://cdn.example.com/a.jpg|p",
        evict: (String) -> Unit = { evicted += it },
        outcome: () -> DecodeResult?,
    ) = DiskEvictingDecoder(FakeDecoder(outcome), key, evict)

    @Test
    fun `a picture that decodes keeps its entry`() =
        runTest {
            val result = DecodeResult(FakeImage, isSampled = true)
            assertSame(result, decoder { result }.decode())
            assertTrue(evicted.isEmpty(), "evicted $evicted")
        }

    @Test
    fun `a decoder that has nothing to say keeps the entry too`() =
        runTest {
            assertNull(decoder { null }.decode())
            assertTrue(evicted.isEmpty(), "evicted $evicted")
        }

    @Test
    fun `bytes that fail to decode are evicted and the failure still reaches the caller`() =
        runTest {
            val failure = assertFailsWith<IllegalStateException> { decoder { error("BitmapFactory failed to decode") }.decode() }
            assertEquals("BitmapFactory failed to decode", failure.message)
            assertEquals(listOf("img1|mangadex|https://cdn.example.com/a.jpg|p"), evicted)
        }

    @Test
    fun `a read error while decoding is evicted too`() =
        runTest {
            assertFailsWith<IOException> { decoder { throw IOException("truncated") }.decode() }
            assertEquals(1, evicted.size)
        }

    @Test
    fun `a decode that is cancelled is not a failure`() =
        runTest {
            assertFailsWith<CancellationException> { decoder { throw CancellationException("scrolled away") }.decode() }
            assertTrue(evicted.isEmpty(), "evicted $evicted")
        }

    @Test
    fun `with no disk key there is nothing to evict`() =
        runTest {
            assertFailsWith<IllegalStateException> { decoder(key = null) { error("bad") }.decode() }
            assertTrue(evicted.isEmpty(), "evicted $evicted")
        }

    @Test
    fun `a cache that cannot drop the entry does not hide the decode failure`() =
        runTest {
            val broken = decoder(evict = { throw IOException("disk gone") }) { error("bad bytes") }
            val failure = assertFailsWith<IllegalStateException> { broken.decode() }
            assertEquals("bad bytes", failure.message)
        }
}
