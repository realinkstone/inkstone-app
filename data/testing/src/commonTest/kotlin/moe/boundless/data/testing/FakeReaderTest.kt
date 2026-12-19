package moe.boundless.data.testing

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.PageThumbAspect
import moe.boundless.core.model.reader.PageThumbSize
import moe.boundless.core.model.reader.novel.MarkKind
import moe.boundless.core.preferences.reader.updateComics
import moe.boundless.data.reader.NovelMarkChange
import moe.boundless.data.reader.NovelMarkDraft
import kotlin.test.Test
import kotlin.test.assertEquals

/** The reader fakes behave like the real stores in the few ways the holders rely on. */
class FakeReaderTest {
    private val series = SeriesRef("s", "m")

    @Test
    fun `reader preferences publish a change and count a real write only`() =
        runTest {
            val preferences = FakeReaderPreferences()

            preferences.update { it }
            preferences.updateComics { it.copy(readingMode = ComicReadingMode.PagedLtr) }

            assertEquals(1, preferences.writes)
            assertEquals(
                ComicReadingMode.PagedLtr,
                preferences.settings
                    .first()
                    .comics.readingMode,
            )
        }

    @Test
    fun `the fake chapter list preferences keep the thumbnail options beside hide read`() =
        runTest {
            val preferences = FakeChapterListPreferences()

            preferences.setHideRead(true)
            preferences.setPageThumbSize(PageThumbSize.Large)
            preferences.setPageThumbAspect(PageThumbAspect.Tall)
            val saved = preferences.settings.first()

            assertEquals(true, saved.hideRead)
            assertEquals(PageThumbSize.Large, saved.pageThumbSize)
            assertEquals(PageThumbAspect.Tall, saved.pageThumbAspect)
        }

    @Test
    fun `novel marks follow the kind rules and keep chapters apart`() =
        runTest {
            val marks = FakeNovelMarks()
            val plain = (marks.add(series, NovelMarkDraft("c1", "q")) as Outcome.Success).value
            val noted = (marks.add(series, NovelMarkDraft("c2", "q", note = "n")) as Outcome.Success).value
            val cleared = (marks.edit(noted.id, NovelMarkChange(note = "")) as Outcome.Success).value!!

            assertEquals(MarkKind.Highlight, plain.kind)
            assertEquals(MarkKind.Note, noted.kind)
            assertEquals(MarkKind.Highlight, cleared.kind)
            assertEquals(
                listOf(plain.id),
                marks
                    .observeChapter(
                        moe.boundless.core.model
                            .ChapterRef(series, "c1"),
                    ).first()
                    .map { it.id },
            )
            assertEquals(true, (marks.remove(plain.id) as Outcome.Success).value)
            assertEquals(listOf(series), marks.titlesWithMarks())
        }
}
