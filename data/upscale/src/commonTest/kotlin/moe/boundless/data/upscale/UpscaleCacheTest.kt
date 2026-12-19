package moe.boundless.data.upscale

import kotlinx.coroutines.test.runTest
import okio.FileSystem
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpscaleCacheTest {
    private val root = tempDirectory()
    private var now = 1_000L

    private fun cache(max: Long = UpscaleCache.DEFAULT_MAX_BYTES) = UpscaleCache(FileSystem.SYSTEM, root, { now }, max)

    @AfterTest
    fun cleanUp() {
        FileSystem.SYSTEM.deleteRecursively(root)
    }

    @Test
    fun `a copy is found by its address once the folder is read`() =
        runTest {
            val cache = cache()
            assertNull(cache.lookup("https://x/a.jpg"))
            cache.ensureLoaded()
            assertNull(cache.lookup("https://x/a.jpg"))

            val file = assertNotNull(cache.write("https://x/a.jpg", byteArrayOf(1, 2, 3)))
            assertEquals(file, cache.lookup("https://x/a.jpg"))
            assertContentEquals(byteArrayOf(1, 2, 3), FileSystem.SYSTEM.read(file) { readByteArray() })
            assertNull(cache.lookup("https://x/b.jpg"))
        }

    @Test
    fun `a new session finds what an earlier one kept`() =
        runTest {
            cache().write("https://x/a.jpg", byteArrayOf(9))
            cache().recordSource("https://x/a.jpg", UpscaleSourceInfo(600, 900, null))

            val later = cache()
            later.ensureLoaded()
            assertNotNull(later.lookup("https://x/a.jpg"))
            assertEquals(UpscaleSourceInfo(600, 900, null), later.sourceInfo("https://x/a.jpg"))
        }

    @Test
    fun `a key follows the address and the model version`() {
        assertEquals(UpscaleCache.keyFor("https://x/a.jpg"), UpscaleCache.keyFor("https://x/a.jpg"))
        assertNotEquals(UpscaleCache.keyFor("https://x/a.jpg"), UpscaleCache.keyFor("https://x/b.jpg"))
        assertEquals(40, UpscaleCache.keyFor("x").length)
    }

    @Test
    fun `past the limit the least recently used copies go first`() =
        runTest {
            val cache = cache(max = 100)
            now = 1
            cache.write("a", ByteArray(40))
            now = 2
            cache.write("b", ByteArray(40))
            now = 3
            cache.lookup("a")
            now = 4
            cache.write("c", ByteArray(40))

            assertNotNull(cache.lookup("a"))
            assertNull(cache.lookup("b"))
            assertNotNull(cache.lookup("c"))
            assertTrue(cache.sizeBytes() <= 100)
        }

    @Test
    fun `removing one copy and clearing all`() =
        runTest {
            val cache = cache()
            cache.write("a", ByteArray(5))
            cache.write("b", ByteArray(7))
            cache.recordSource("a", UpscaleSourceInfo(1, 2, UpscaleSkip.LargeEnough))
            assertEquals(12L, cache.sizeBytes())

            cache.remove("a")
            assertNull(cache.lookup("a"))
            assertEquals(7L, cache.sizeBytes())

            cache.clear()
            assertEquals(0L, cache.sizeBytes())
            assertNull(cache.sourceInfo("a"))
            assertNull(cache.lookup("b"))
        }

    @Test
    fun `an unfinished write leaves nothing behind`() =
        runTest {
            val cache = cache()
            cache.ensureLoaded()
            val dir = root / "upscaled"
            FileSystem.SYSTEM.write(dir / "abc.tmp") { writeUtf8("half") }
            val later = cache()
            later.ensureLoaded()
            assertTrue(FileSystem.SYSTEM.list(dir).none { it.name.endsWith(".tmp") })
        }
}
