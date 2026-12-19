package moe.boundless.kmp.reader.wiring

import moe.boundless.feature.reader.ReaderChapter
import moe.boundless.feature.reader.ReaderLanding
import moe.boundless.feature.reader.ReaderProgress
import moe.boundless.feature.reader.ReaderUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Where a renderer made again over an open reader lands: the place the reader last reported, by page or by share. */
class ResumeLandingTest {
    private val chapter =
        ReaderChapter("c7", "Chapter 7", 7.0, 6, 20, hasPrevious = true, hasNext = true, nextLabel = null, previousLabel = null)

    @Test
    fun `a strip or a novel goes back to its share of the chapter`() {
        val state = ReaderUiState(chapter = chapter, progress = ReaderProgress(fraction = 0.62))

        assertEquals(ReaderLanding(ResumeLanding.ID, "c7", page = null, fraction = 0.62), ResumeLanding.of(state))
    }

    @Test
    fun `a paged comic goes back to its page`() {
        val state = ReaderUiState(chapter = chapter, progress = ReaderProgress(fraction = 0.5, page = 9, pageCount = 19, cellCount = 19))

        assertEquals(ReaderLanding(ResumeLanding.ID, "c7", page = 9, fraction = null), ResumeLanding.of(state))
    }

    @Test
    fun `a reader with no chapter yet has nowhere to go back to`() {
        assertNull(ResumeLanding.of(ReaderUiState()))
    }
}
