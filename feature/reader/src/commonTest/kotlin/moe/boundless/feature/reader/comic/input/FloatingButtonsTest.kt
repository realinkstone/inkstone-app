package moe.boundless.feature.reader.comic.input

import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.ReaderFloatingButton
import moe.boundless.feature.reader.ComicBook
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Which pinned buttons the chrome draws and the comic input accepts (the context of `_buildControlButtons`). */
class FloatingButtonsTest {
    private val everything =
        listOf(
            ReaderFloatingButton.RotateScreen,
            ReaderFloatingButton.AutoScroll,
            ReaderFloatingButton.SharePage,
            ReaderFloatingButton.DownloadChapter,
        )

    private fun state(
        settings: ComicReaderSettings,
        body: ReaderBody = ReaderBody.Comic(ComicBook(emptyList(), landing = null)),
    ) = ReaderUiState(comicSettings = settings, body = body)

    @Test
    fun `none are drawn until the pages are on screen`() {
        val settings = ComicReaderSettings(floatingButtons = everything)

        assertEquals(emptyList(), FloatingButtons.visible(state(settings, ReaderBody.Loading), TestDevice()))
        assertEquals(emptyList(), FloatingButtons.visible(state(settings, ReaderBody.Empty), TestDevice()))
    }

    @Test
    fun `picks keep their order and an unavailable one is dropped`() {
        val picks =
            listOf(
                ReaderFloatingButton.ReaderSettings,
                ReaderFloatingButton.JumpToPage,
                ReaderFloatingButton.AutoScroll,
                ReaderFloatingButton.SharePage,
            )

        val strip = ComicReaderSettings(floatingButtons = picks)
        assertEquals(
            listOf(ReaderFloatingButton.ReaderSettings, ReaderFloatingButton.AutoScroll, ReaderFloatingButton.SharePage),
            FloatingButtons.visible(state(strip), TestDevice()),
        )

        val pagedNoTimer = ComicReaderSettings(readingMode = ComicReadingMode.PagedLtr, floatingButtons = picks)
        assertEquals(
            listOf(ReaderFloatingButton.ReaderSettings, ReaderFloatingButton.JumpToPage, ReaderFloatingButton.SharePage),
            FloatingButtons.visible(state(pagedNoTimer), TestDevice()),
        )
    }

    @Test
    fun `Auto Scroll appears in a paged comic once an interval is set`() {
        val paged = ComicReaderSettings(readingMode = ComicReadingMode.PagedLtr, floatingButtons = listOf(ReaderFloatingButton.AutoScroll))

        assertEquals(emptyList(), FloatingButtons.visible(state(paged), TestDevice()))
        assertEquals(
            listOf(ReaderFloatingButton.AutoScroll),
            FloatingButtons.visible(state(paged.copy(autoPageTurnSeconds = 5)), TestDevice()),
        )
    }

    @Test
    fun `Rotate Screen is dropped where the rotation lock means nothing`() {
        val settings = ComicReaderSettings(floatingButtons = listOf(ReaderFloatingButton.RotateScreen))

        assertEquals(listOf(ReaderFloatingButton.RotateScreen), FloatingButtons.visible(state(settings), TestDevice()))
        assertEquals(emptyList(), FloatingButtons.visible(state(settings), MacDevice))
    }

    @Test
    fun `Download Chapter is dropped for a title that cannot be downloaded`() {
        val settings = ComicReaderSettings(floatingButtons = listOf(ReaderFloatingButton.DownloadChapter))

        assertEquals(1, FloatingButtons.visible(state(settings), TestDevice()).size)
        assertEquals(emptyList(), FloatingButtons.visible(state(settings), TestDevice(), canDownload = false))
    }

    @Test
    fun `a button is available on the same terms whether pinned or not`() {
        val strip = state(ComicReaderSettings())

        assertTrue(FloatingButtons.isAvailable(ReaderFloatingButton.AutoScroll, strip, TestDevice()))
        assertFalse(FloatingButtons.isAvailable(ReaderFloatingButton.JumpToPage, strip, TestDevice()))
        assertFalse(
            FloatingButtons.isAvailable(ReaderFloatingButton.AutoScroll, state(ComicReaderSettings(), ReaderBody.Loading), TestDevice()),
        )
    }
}
