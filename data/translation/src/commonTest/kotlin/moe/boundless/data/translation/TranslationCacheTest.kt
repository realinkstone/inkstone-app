package moe.boundless.data.translation

import kotlinx.coroutines.test.runTest
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.translation.Bubble
import moe.boundless.core.model.translation.ChapterTranslation
import moe.boundless.core.model.translation.OcrScript
import moe.boundless.core.model.translation.PageTranslation
import moe.boundless.core.model.translation.TextRect
import okio.FileSystem
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TranslationCacheTest {
    private val directory = tempDirectory()
    private val cache = TranslationCache(FileSystem.SYSTEM, directory)

    @AfterTest
    fun cleanUp() {
        FileSystem.SYSTEM.deleteRecursively(directory)
    }

    @Test
    fun `a page key follows the address and the source`() {
        val a = TranslationCache.pageKey(ImageRef("https://x/1.jpg", sourceId = "s"))
        assertEquals(a, TranslationCache.pageKey(ImageRef("https://x/1.jpg", sourceId = "s")))
        assertNotEquals(a, TranslationCache.pageKey(ImageRef("https://x/2.jpg", sourceId = "s")))
        assertNotEquals(a, TranslationCache.pageKey(ImageRef("https://x/1.jpg", sourceId = "t")))
        assertEquals(24, a.length)
    }

    @Test
    fun `a chapter key changes with any paragraph`() {
        val a = TranslationCache.textKey(listOf("one", "two"))
        assertEquals(a, TranslationCache.textKey(listOf("one", "two")))
        assertNotEquals(a, TranslationCache.textKey(listOf("one", "three")))
        assertEquals(12, TranslationCache.paragraphHash("one").length)
    }

    @Test
    fun `a recognition round trips`() =
        runTest {
            val page = latinPage("Hello", "World")
            cache.writeRecognition("k", page)
            assertEquals(page, cache.readRecognition("k", OcrScript.Latin))
            assertNull(cache.readRecognition("k", OcrScript.Japanese))
            assertNull(cache.readRecognition("other", OcrScript.Latin))
        }

    @Test
    fun `a page translation round trips and is kept per target and source`() =
        runTest {
            val bubble =
                Bubble(
                    "Bonjour",
                    TextRect(0.1, 0.1, 0.4, 0.2),
                    0.02,
                    vertical = false,
                    background = 0xFFFFFFFF.toInt(),
                    flat = true,
                    room = TextRect(0.05, 0.05, 0.5, 0.3),
                )
            val translation = PageTranslation("fr", "en", 0.66, listOf(bubble), listOf("Hello"), 1000, 1500)
            cache.writeTranslation("k", translation, "auto")
            assertEquals(translation, cache.readTranslation("k", "en", "auto"))
            assertNull(cache.readTranslation("k", "de", "auto"))
            assertNull(cache.readTranslation("k", "en", "fr"))
        }

    @Test
    fun `a partial chapter round trips with its holes`() =
        runTest {
            val chapter = ChapterTranslation("fr", "en", listOf("a", "b"), listOf("One", null))
            cache.writeChapter("k", chapter, "auto")
            val read = cache.readChapter("k", "en", "auto")!!
            assertEquals(chapter, read)
            assertEquals(1, read.doneCount)
            assertTrue(!read.isComplete)
        }

    @Test
    fun `hints are remembered per series and per kind`() =
        runTest {
            cache.writeHint("s:1", OcrScript.Latin, language = "fr")
            cache.writeHint("s:2", OcrScript.Japanese)
            cache.writeLanguageHint("s:1", "de")
            assertEquals(SeriesHint(OcrScript.Latin, "fr"), cache.readHint("s:1"))
            assertEquals(SeriesHint(OcrScript.Japanese, null), cache.readHint("s:2"))
            assertEquals("de", cache.readLanguageHint("s:1"))
            assertNull(cache.readLanguageHint("s:2"))
        }

    @Test
    fun `clear empties the cache and the size counts the files`() =
        runTest {
            cache.writeRecognition("k", latinPage("Hello"))
            assertTrue(cache.sizeBytes() > 0)
            cache.clear()
            assertEquals(0L, cache.sizeBytes())
        }

    @Test
    fun `pruning removes the oldest files once the budget is passed`() =
        runTest {
            val small = TranslationCache(FileSystem.SYSTEM, directory, maxBytes = 600, maxTextBytes = 600)
            repeat(10) { small.writeRecognition("key$it", latinPage("Hello world number $it")) }
            small.prune()
            assertTrue(small.sizeBytes() <= 600, "size ${small.sizeBytes()}")
        }
}
