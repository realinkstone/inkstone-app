package moe.boundless.core.model.downloads

import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DownloadPathsTest {
    @Test
    fun `a safe short id stays as it is`() {
        assertEquals("asura-scans_v2.1", DownloadPaths.sanitizeSegment("asura-scans_v2.1"))
        assertEquals("hello", DownloadPaths.sanitizeSegment("hello"))
    }

    @Test
    fun `an id with an unsafe character gets a hash suffix`() {
        assertEquals("a_b-10a3f9f2", DownloadPaths.sanitizeSegment("a b"))
        assertEquals("a_b-3a8e75c1", DownloadPaths.sanitizeSegment("a/b"))
    }

    @Test
    fun `an empty id becomes id with the hash of nothing`() {
        assertEquals("id-811c9dc5", DownloadPaths.sanitizeSegment(""))
    }

    @Test
    fun `an id of only dots is hashed so a folder never names itself or its parent`() {
        for (id in listOf(".", "..", "...")) {
            val segment = DownloadPaths.sanitizeSegment(id)

            assertTrue(segment.startsWith("$id-") && segment.length == id.length + 9, segment)
        }
        val folder = DownloadPaths.relativeFolder(ChapterRef(SeriesRef("..", ".."), ".."))

        assertTrue(folder.split("/").none { it == "." || it == ".." }, folder)
    }

    @Test
    fun `non latin letters are replaced one for one and the hash keeps the ids apart`() {
        assertEquals("__-5ffcbea4", DownloadPaths.sanitizeSegment("日本"))
    }

    @Test
    fun `a long id is cut to sixty characters and hashed`() {
        val segment = DownloadPaths.sanitizeSegment("x".repeat(61))

        assertEquals("x".repeat(60) + "-2b4be337", segment)
    }

    @Test
    fun `a chapter folder is source then title then chapter`() {
        val chapter = ChapterRef(SeriesRef("ext", "manga 1"), "c1")

        assertEquals("ext/manga_1-3a10d3d0/c1", DownloadPaths.relativeFolder(chapter))
    }

    @Test
    fun `pages are numbered from zero with the img extension`() {
        assertEquals("0.img", DownloadPaths.pageFileName(0))
        assertEquals("12.img", DownloadPaths.pageFileName(12))
    }
}
