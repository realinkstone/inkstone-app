package moe.boundless.kmp.reader.platform

import moe.boundless.core.model.reader.PerformanceTier
import moe.boundless.core.model.reader.ReaderBudgets
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

class ReaderLoadersTest {
    private val specs = mutableListOf<ReaderCacheSpec>()
    private val made = mutableListOf<FakeImageLoader>()
    private var tier = PerformanceTier.Standard
    private val loaders =
        ReaderLoaders({ tier }) { spec ->
            specs += spec
            FakeImageLoader().also { made += it }
        }
    private val phone = ReaderWindowSize(1080, 2412)
    private val tablet = ReaderWindowSize(2560, 1600)

    @Test
    fun `nothing is open before the first lease`() {
        assertNull(loaders.current)
    }

    @Test
    fun `the first lease builds a loader with the budget of its window`() {
        val lease = loaders.acquire(phone, sharper = false)

        val expected = ReaderBudgets.Standard.imageCache(1080, 2412, sharper = false).bytes
        assertEquals(listOf(ReaderCacheSpec(expected, ReaderBudgets.READING_CACHE_DEFAULT_BYTES)), specs)
        assertSame(lease.loader, loaders.current)
        assertSame(made.single(), lease.loader)
    }

    @Test
    fun `sharper pages and the light tier change the budget`() {
        loaders.acquire(phone, sharper = true).close()
        tier = PerformanceTier.Light
        loaders.acquire(phone, sharper = false).close()

        assertEquals(ReaderBudgets.Standard.imageCache(1080, 2412, sharper = true).bytes, specs[0].memoryBytes)
        assertEquals(ReaderBudgets.Light.imageCache(1080, 2412, sharper = false).bytes, specs[1].memoryBytes)
    }

    @Test
    fun `the disk half is the readers own and sized for chapters`() {
        loaders.acquire(phone, sharper = false)

        assertEquals(1_000_000_000L, specs.single().diskBytes)
        assertEquals("reader_pages", ReaderCacheSpec.DISK_DIRECTORY)
    }

    @Test
    fun `a second window shares the loader so memory stays at one budget`() {
        val first = loaders.acquire(phone, sharper = false)
        val second = loaders.acquire(tablet, sharper = true)

        assertSame(first.loader, second.loader)
        assertEquals(1, made.size)
        assertEquals(1, specs.size)
    }

    @Test
    fun `closing one lease keeps the loader and its pictures`() {
        val first = loaders.acquire(phone, sharper = false)
        val second = loaders.acquire(phone, sharper = false)
        made.single().cachePicture("page-1")

        first.close()

        assertSame(second.loader, loaders.current)
        assertEquals(0, made.single().shutdowns)
        assertEquals(4L, made.single().memoryCache.size)
    }

    @Test
    fun `the last close empties the memory cache shuts the loader down and forgets it`() {
        val first = loaders.acquire(phone, sharper = false)
        val second = loaders.acquire(phone, sharper = false)
        val loader = made.single()
        loader.cachePicture("page-1")

        first.close()
        second.close()

        assertEquals(0L, loader.memoryCache.size)
        assertEquals(1, loader.shutdowns)
        assertNull(loaders.current)
    }

    @Test
    fun `a lease closed twice releases once`() {
        val first = loaders.acquire(phone, sharper = false)
        val second = loaders.acquire(phone, sharper = false)

        first.close()
        first.close()

        assertNotNull(loaders.current)
        assertEquals(0, made.single().shutdowns)
        second.close()
        assertNull(loaders.current)
    }

    @Test
    fun `a reader opened after the last one closed gets a fresh loader`() {
        loaders.acquire(phone, sharper = false).close()
        val again = loaders.acquire(phone, sharper = false)

        assertEquals(2, made.size)
        assertSame(made.last(), again.loader)
        assertEquals(1, made.first().shutdowns)
        assertEquals(0, made.last().shutdowns)
    }
}
