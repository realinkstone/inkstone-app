package moe.boundless.kmp.reader.platform

import android.content.ContextWrapper
import coil3.request.CachePolicy
import coil3.request.ErrorResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.reader.PerformanceTier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CoilPageWarmerTest {
    private val made = mutableListOf<FakeImageLoader>()
    private val loaders = ReaderLoaders({ PerformanceTier.Standard }) { FakeImageLoader().also { made += it } }
    private val warmer = CoilPageWarmer(loaders, ContextWrapper(null))
    private val window = ReaderWindowSize(1080, 2412)
    private val page = ImageRef(url = "https://cdn.example.com/p1.jpg", sourceId = "mangadex")

    @Test
    fun `it warms on the loader of the reader that is open`() =
        runTest {
            val lease = loaders.acquire(window, sharper = false)

            val outcome = warmer.warm(page, 1080)

            assertEquals(Outcome.Success(Unit), outcome)
            val request = made.single().requests.single()
            assertEquals(page, request.data)
            lease.close()
        }

    @Test
    fun `the request leaves the memory cache alone both ways and asks for one pixel`() =
        runTest {
            loaders.acquire(window, sharper = false)

            warmer.warm(page, 1080)

            val request = made.single().requests.single()
            assertEquals(CachePolicy.DISABLED, request.memoryCachePolicy)
            assertEquals(CachePolicy.ENABLED, request.diskCachePolicy)
            assertEquals(0L, made.single().memoryCache.size)
        }

    @Test
    fun `with no reader open it does nothing and builds nothing`() =
        runTest {
            val outcome = warmer.warm(page, 1080)

            assertEquals(Outcome.Success(Unit), outcome)
            assertTrue(made.isEmpty())
            assertNull(loaders.current)
        }

    @Test
    fun `after the last reader closed it does nothing again`() =
        runTest {
            val lease = loaders.acquire(window, sharper = false)
            lease.close()

            assertEquals(Outcome.Success(Unit), warmer.warm(page, 1080))
            assertTrue(made.single().requests.isEmpty())
        }

    @Test
    fun `a scrambled reference is skipped because its path writes nothing to disk`() =
        runTest {
            loaders.acquire(window, sharper = false)

            val outcome = warmer.warm(page.copy(scrambled = true), 1080)

            assertEquals(Outcome.Success(Unit), outcome)
            assertTrue(made.single().requests.isEmpty())
        }

    @Test
    fun `a failed fetch is a failure and never a throw`() =
        runTest {
            loaders.acquire(window, sharper = false)
            made.single().answer = { request -> ErrorResult(null, request, IllegalStateException("reset")) }

            val outcome = warmer.warm(page, 1080)

            val failure = assertIs<Outcome.Failure>(outcome)
            assertEquals(AppError.Network("reset"), failure.error)
        }

    @Test
    fun `a loader that throws is a failure`() =
        runTest {
            loaders.acquire(window, sharper = false)
            made.single().answer = { throw IllegalArgumentException("Only http and https pictures are loaded.") }

            assertIs<Outcome.Failure>(warmer.warm(page, 1080))
        }

    @Test
    fun `cancellation is rethrown`() =
        runTest {
            loaders.acquire(window, sharper = false)
            made.single().answer = { throw CancellationException("scrolled away") }

            assertFailsWith<CancellationException> { warmer.warm(page, 1080) }
        }
}
