package moe.boundless.kmp.reader.wiring

import androidx.lifecycle.SavedStateHandle
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import kotlin.test.Test
import kotlin.test.assertEquals

class ReaderSavedChapterTest {
    private val route = ChapterRef(SeriesRef("mangadex", "m42"), "c1")

    // A fresh entry holds the route's own arguments in its handle, so this is what a first open looks like.
    private val handle = SavedStateHandle(mapOf(ReaderSavedChapter.KEY to "c1"))
    private val saved = ReaderSavedChapter(handle)

    @Test
    fun `a first open uses the chapter of the route`() {
        assertEquals(route, saved.chapterToOpen(route))
    }

    @Test
    fun `a handle with nothing in it also uses the chapter of the route`() {
        assertEquals(route, ReaderSavedChapter(SavedStateHandle()).chapterToOpen(route))
    }

    @Test
    fun `the saved chapter wins over the route's on restore`() {
        val restored = ReaderSavedChapter(SavedStateHandle(mapOf(ReaderSavedChapter.KEY to "c9")))

        assertEquals(ChapterRef(route.series, "c9"), restored.chapterToOpen(route))
    }

    @Test
    fun `an empty saved id is not a chapter`() {
        val restored = ReaderSavedChapter(SavedStateHandle(mapOf(ReaderSavedChapter.KEY to "")))

        assertEquals(route, restored.chapterToOpen(route))
    }

    @Test
    fun `stepping to another chapter keeps it`() {
        saved.remember(route, "c2")

        assertEquals("c2", handle.get<String>(ReaderSavedChapter.KEY))
        assertEquals(ChapterRef(route.series, "c2"), saved.chapterToOpen(route))
    }

    @Test
    fun `stepping back to the route's chapter keeps that one again`() {
        saved.remember(route, "c2")

        saved.remember(route, "c1")

        assertEquals(route, saved.chapterToOpen(route))
    }

    @Test
    fun `the chapter the route opened on writes nothing`() {
        saved.remember(route, "c1")

        assertEquals("c1", handle.get<String>(ReaderSavedChapter.KEY))
    }

    @Test
    fun `before a chapter is on screen nothing is kept`() {
        val empty = SavedStateHandle()

        ReaderSavedChapter(empty).remember(route, null)
        ReaderSavedChapter(empty).remember(route, "")

        assertEquals(null, empty.get<String>(ReaderSavedChapter.KEY))
    }

    @Test
    fun `the key is the route's own argument name`() {
        assertEquals("chapterId", ReaderSavedChapter.KEY)
    }
}
