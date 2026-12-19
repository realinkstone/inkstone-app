package moe.boundless.kmp.reader.common

import moe.boundless.feature.reader.NovelText
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderPhase
import moe.boundless.feature.reader.ReaderUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChapterPopTest {
    private fun novel(id: String) = ReaderBody.Novel(NovelText(id, "Title", listOf("text"), landing = null, marks = emptyList()))

    @Test
    fun `a novel chapter is the token while the reader is ready`() {
        val state = ReaderUiState(phase = ReaderPhase.Ready, body = novel("c2"))
        assertEquals("c2", ChapterPop.token(state))
    }

    @Test
    fun `a state screen has no token so the next chapter pops in after it`() {
        assertNull(ChapterPop.token(ReaderUiState(phase = ReaderPhase.Opening, body = novel("c2"))))
        assertNull(ChapterPop.token(ReaderUiState(phase = ReaderPhase.Ready, body = ReaderBody.Loading)))
    }

    @Test
    fun `the pop starts a little small`() {
        assertTrue(ChapterPop.SCALE in 0.85f..0.99f)
    }
}
