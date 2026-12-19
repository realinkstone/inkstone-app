package moe.boundless.feature.reader.sheets

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.library.ReadOrigin
import moe.boundless.data.testing.FakeReadMarks
import moe.boundless.data.testing.testChapter
import moe.boundless.feature.reader.FAILURE
import moe.boundless.feature.reader.SERIES
import moe.boundless.feature.reader.session.chapters.RecordingAccount
import moe.boundless.feature.reader.sheets.chapters.MarkReadUpTo
import kotlin.test.Test
import kotlin.test.assertEquals

/** A store that keeps the origin of each write, which the fake does not. */
private class OriginMarks(
    private val inner: FakeReadMarks = FakeReadMarks(),
) : ReadMarks by inner {
    val origins = mutableListOf<ReadOrigin>()

    override suspend fun markRead(
        series: SeriesRef,
        chapterIds: Collection<String>,
        origin: ReadOrigin,
    ): Outcome<Int> {
        origins += origin
        return inner.markRead(series, chapterIds, origin)
    }
}

/** The marking of Mark Read Up To Here on its own, over a store that records who marked. */
class MarkReadUpToTest {
    private val chapters = List(4) { testChapter(id = "c${it + 1}", name = "Chapter ${it + 1}", number = (it + 1).toDouble()) }

    private class Said(
        val text: String,
        val isError: Boolean,
    )

    private fun markUpTo(
        marks: ReadMarks,
        account: RecordingAccount = RecordingAccount(),
        id: String = "c3",
    ): Said? {
        var said: Said? = null
        runTest {
            MarkReadUpTo(SERIES, marks, account) { text, isError -> said = Said(text, isError) }.run(chapters, id)
        }
        return said
    }

    @Test
    fun `the chapters are marked by hand and not by reading`() {
        val marks = OriginMarks()

        markUpTo(marks)

        assertEquals(listOf(ReadOrigin.Manual), marks.origins)
    }

    @Test
    fun `the count comes from the store`() {
        val said = markUpTo(OriginMarks())

        assertEquals("Marked 3 chapters read.", said?.text)
        assertEquals(false, said?.isError)
    }

    @Test
    fun `nothing is written when every chapter is read already`() {
        val inner = FakeReadMarks()
        val marks = OriginMarks(inner)
        runTest { inner.markRead(SERIES, listOf("c1", "c2"), ReadOrigin.Reader) }
        marks.origins.clear()

        val said = markUpTo(marks, id = "c2")

        assertEquals(emptyList(), marks.origins)
        assertEquals(MarkReadUpTo.ALREADY_READ, said?.text)
    }

    @Test
    fun `a refusal is an error in the store's words and tells the account nothing`() {
        val inner = FakeReadMarks().also { it.failWith = FAILURE }
        val account = RecordingAccount()

        val said = markUpTo(OriginMarks(inner), account)

        assertEquals(FAILURE.message, said?.text)
        assertEquals(true, said?.isError)
        assertEquals(emptyList(), account.finished)
    }

    @Test
    fun `the account hears of the new chapters in reading order`() {
        val account = RecordingAccount()

        markUpTo(OriginMarks(), account, id = "c2")

        assertEquals(listOf(ChapterRef(SERIES, "c1"), ChapterRef(SERIES, "c2")), account.finished)
    }
}
