package moe.boundless.kmp.ui.images

import kotlin.test.Test
import kotlin.test.assertEquals

class ImageCacheBudgetTest {
    private val mb = 1024L * 1024

    @Test
    fun `memory is 15 percent of the memory class`() {
        assertEquals((256 * mb * 0.15).toLong(), ImageCacheBudget.memoryBytes(256))
        assertEquals((128 * mb * 0.15).toLong(), ImageCacheBudget.memoryBytes(128))
    }

    @Test
    fun `memory is capped at 96 MB`() {
        assertEquals(96 * mb, ImageCacheBudget.memoryBytes(640))
        assertEquals(96 * mb, ImageCacheBudget.memoryBytes(1024))
    }

    @Test
    fun `a memory class that is not positive gives no memory cache`() {
        assertEquals(0L, ImageCacheBudget.memoryBytes(0))
        assertEquals(0L, ImageCacheBudget.memoryBytes(-64))
    }

    @Test
    fun `the disk cache is 128 MB in the images directory`() {
        assertEquals(128 * mb, ImageCacheBudget.DISK_BYTES)
        assertEquals("images", ImageCacheBudget.DISK_DIRECTORY)
    }
}
