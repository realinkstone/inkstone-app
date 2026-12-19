package moe.boundless.kmp.reader.wiring

import android.content.ContextWrapper
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.reader.PerformanceTier
import moe.boundless.kmp.reader.platform.CoilPageWarmer
import moe.boundless.kmp.reader.platform.FakeImageLoader
import moe.boundless.kmp.reader.platform.ReaderLoaders
import moe.boundless.kmp.reader.platform.ReaderWindowSize
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ReaderLeaseKeeperTest {
    private val made = mutableListOf<FakeImageLoader>()
    private val loaders = ReaderLoaders({ PerformanceTier.Standard }) { FakeImageLoader().also { made += it } }
    private val warmer = CoilPageWarmer(loaders, ContextWrapper(null))
    private val keeper = ReaderLeaseKeeper(loaders)
    private val window = ReaderWindowSize(1080, 2412)
    private val page = ImageRef(url = "https://cdn.example.com/p1.jpg", sourceId = "mangadex")

    @Test
    fun `nothing is leased before the first claim`() {
        assertNull(loaders.current)
        assertTrue(made.isEmpty())
    }

    @Test
    fun `the claim hands out the loader of the holder`() {
        val loader = keeper.acquire(window, sharper = false)

        assertNotNull(loader)
        assertSame(loaders.current, loader)
    }

    @Test
    fun `a second claim of the same route shares the lease`() {
        val first = keeper.acquire(window, sharper = false)
        val second = keeper.acquire(window, sharper = true)

        assertSame(first, second)
        assertEquals(1, made.size)
    }

    @Test
    fun `while the lease is open the page warmer sees the route's loader`() =
        runTest {
            val loader = keeper.acquire(window, sharper = false)

            val outcome = warmer.warm(page, 1080)

            assertEquals(Outcome.Success(Unit), outcome)
            assertSame(loader, made.single())
            assertEquals(1, made.single().requests.size)
        }

    @Test
    fun `when the route leaves the lease is closed and the warmer has no loader`() =
        runTest {
            keeper.acquire(window, sharper = false)

            keeper.release()

            assertNull(loaders.current)
            assertEquals(1, made.single().shutdowns)
            assertEquals(Outcome.Success(Unit), warmer.warm(page, 1080))
            assertTrue(made.single().requests.isEmpty())
        }

    @Test
    fun `the memory cache is emptied when the last reader leaves`() {
        keeper.acquire(window, sharper = false)
        made.single().cachePicture("p1")

        keeper.release()

        assertEquals(0L, made.single().memoryCache.size)
    }

    @Test
    fun `a claim after the route has left is refused and builds nothing`() {
        keeper.release()

        assertNull(keeper.acquire(window, sharper = false))
        assertTrue(made.isEmpty())
        assertNull(loaders.current)
    }

    @Test
    fun `a release with no claim is harmless and a second release closes once`() {
        keeper.release()
        keeper.release()
        val other = ReaderLeaseKeeper(loaders)
        other.acquire(window, sharper = false)

        other.release()
        other.release()

        assertEquals(1, made.single().shutdowns)
    }

    @Test
    fun `another reader keeps the loader open when this route leaves`() {
        val second = ReaderLeaseKeeper(loaders)
        keeper.acquire(window, sharper = false)
        second.acquire(window, sharper = false)

        keeper.release()

        assertNotNull(loaders.current)
        assertEquals(0, made.single().shutdowns)
        second.release()
        assertNull(loaders.current)
    }
}
