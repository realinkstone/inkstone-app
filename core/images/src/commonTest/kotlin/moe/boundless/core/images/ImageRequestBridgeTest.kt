package moe.boundless.core.images

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.Outcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ImageRequestBridgeTest {
    private class Dispatchers(
        dispatcher: CoroutineDispatcher,
    ) : DispatcherProvider {
        override val io = dispatcher
        override val default = dispatcher
        override val main = dispatcher
    }

    private class GateDescrambler(
        private val result: suspend (ByteArray) -> Outcome<ByteArray>,
    ) : ImageDescrambleGateway {
        override suspend fun descramble(
            bytes: ByteArray,
            headers: Map<String, String>,
            recipe: String?,
        ): Outcome<ByteArray> = result(bytes)
    }

    private fun TestScope.bridge(
        resolver: ImageRequestResolver = PlainImageRequestResolver,
        descrambler: ImageDescrambleGateway = GateDescrambler { Outcome.Success(it) },
    ) = ImageRequestBridge(resolver, descrambler, Dispatchers(StandardTestDispatcher(testScheduler)))

    @Test
    fun `a resolved request reaches the callback`() =
        runTest {
            val received = mutableListOf<ImageRequest>()

            bridge().resolve(ImageRef("https://cdn.example.com/a.jpg", "s")) { received += it }
            advanceUntilIdle()

            assertEquals(listOf("https://cdn.example.com/a.jpg"), received.map { it.url })
        }

    @Test
    fun `cancelling a resolve means the callback is never called`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val slow =
                object : ImageRequestResolver {
                    override suspend fun resolve(ref: ImageRef): ImageRequest {
                        gate.await()
                        return PlainImageRequestResolver.resolve(ref)
                    }
                }
            var called = false

            val handle = bridge(resolver = slow).resolve(ImageRef("https://cdn.example.com/a.jpg")) { called = true }
            advanceUntilIdle()
            handle.cancel()
            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(false, called)
        }

    @Test
    fun `a resolver that throws falls back to the declared headers and not a crash`() =
        runTest {
            val broken =
                object : ImageRequestResolver {
                    override suspend fun resolve(ref: ImageRef): ImageRequest = error("store exploded")
                }
            val ref = ImageRef("https://cdn.example.com/a.jpg", "s", mapOf("Referer" to "https://site.example/"), scrambled = true)
            val received = mutableListOf<ImageRequest>()

            bridge(resolver = broken).resolve(ref) { received += it }
            advanceUntilIdle()

            assertEquals(1, received.size)
            assertEquals(ref.url, received.single().url)
            assertEquals(mapOf("Referer" to "https://site.example/"), received.single().headers)
            assertTrue(received.single().descramble)
            assertEquals(ImageCacheKey.of(ref), received.single().cacheKey)
        }

    @Test
    fun `descrambled bytes reach the callback`() =
        runTest {
            var bytes: ByteArray? = null
            var message: String? = "unset"

            bridge(descrambler = GateDescrambler { Outcome.Success(byteArrayOf(9, 8)) })
                .descramble(byteArrayOf(1), emptyMap(), null) { b, m ->
                    bytes = b
                    message = m
                }
            advanceUntilIdle()

            assertEquals(listOf<Byte>(9, 8), bytes?.toList())
            assertNull(message)
        }

    @Test
    fun `a failed descramble reports its message and no bytes`() =
        runTest {
            var bytes: ByteArray? = byteArrayOf(0)
            var message: String? = null

            bridge(descrambler = GateDescrambler { Outcome.Failure(AppError.Parse("Image too small.")) })
                .descramble(byteArrayOf(1), emptyMap(), null) { b, m ->
                    bytes = b
                    message = m
                }
            advanceUntilIdle()

            assertNull(bytes)
            assertEquals("Image too small.", message)
        }

    @Test
    fun `a gateway that throws becomes a failure and not a crash`() =
        runTest {
            var message: String? = null

            bridge(descrambler = GateDescrambler { error("codec exploded") })
                .descramble(byteArrayOf(1), emptyMap(), null) { _, m -> message = m }
            advanceUntilIdle()

            assertTrue(message?.contains("codec exploded") == true)
        }
}
