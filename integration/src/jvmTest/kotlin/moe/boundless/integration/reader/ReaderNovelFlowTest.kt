package moe.boundless.integration.reader

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.reader.MarkColor
import moe.boundless.core.model.reader.MarkStyle
import moe.boundless.core.model.reader.NovelReadingMode
import moe.boundless.core.model.reader.novel.MarkAnchors
import moe.boundless.core.model.reader.novel.MarkKind
import moe.boundless.core.model.reader.novel.NovelMark
import moe.boundless.core.model.reader.novel.ProseAnchor
import moe.boundless.core.model.reader.novel.ProseDocument
import moe.boundless.core.model.reader.novel.ProsePagination
import moe.boundless.core.preferences.reader.updateNovels
import moe.boundless.data.reader.NovelMarkDraft
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.settings.ReadingSettingsEvent
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.integration.eventually
import moe.boundless.integration.ok
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * The novel reader over the real stores and a real source: the text arrives as paragraphs, a test plays the renderer with a fake
 * measurer and the shared pagination (the platform's text engine is the only thing left out), a highlight lands in the real
 * marks table, a change of size reflows the pages while the mark and the reader's place stay on the same character, and the
 * chapter comes back at the share of characters it was left at. Ports `prose_reader_history_test.dart` and
 * `prose_marks_reader_test.dart`.
 */
class ReaderNovelFlowTest {
    private val series = SeriesRef(ReaderSource.ID, "tale")
    private val chapter = ChapterRef(series, "c1")
    private val text =
        List(
            60,
        ) { "Paragraph $it of the tale. " + "The fox ran over the hill and back again. ".repeat(5) }.joinToString("\n\n")
    private val tale =
        SiteTitle(
            "tale",
            "A Tale",
            listOf(SiteChapter("c1", 1, pages = 0, text = text), SiteChapter("c2", 2, pages = 0, text = text)),
            "novel",
        )

    private suspend fun ReaderGraph.paged() =
        preferences.updateNovels {
            it.copy(readingMode = NovelReadingMode.PagedLtr, showActionsOnLongTap = true)
        }

    private suspend fun ReaderGraph.marksOfChapter(): List<NovelMark> = marks.observeChapter(chapter).first()

    @Test
    fun `a highlight reflows with the pages and the reader comes back at the character it was left at`() =
        readerTest { graph ->
            graph.install(tale)
            graph.paged()
            val reader = graph.reader("tale", "c1")
            val paragraphs = reader.awaitNovel().novel.paragraphs
            val pages = paginate(paragraphs)
            assertTrue(pages.size > 8, "the fake measurer makes a chapter of ${pages.size} pages")
            reader.started()
            reader.send(pagedReport(paragraphs, pages, 4))
            reader.await("the page") { it.progress.page == 4 && it.progress.pageCount == pages.size }

            val top = pages[4].first()
            reader.send(ReaderEvent.Selection(top.paragraph, top.startOffset, top.startOffset + 12))
            reader.send(ReaderEvent.AddHighlight)

            eventually("the mark in the table") { graph.marksOfChapter().size == 1 }
            val mark = graph.marksOfChapter().single()
            assertEquals(MarkKind.Highlight, mark.kind)
            assertEquals(top.paragraph, mark.paragraph)
            assertEquals(
                mark,
                reader
                    .await("the mark in the text") { it.novel.marks.size == 1 }
                    .novel.marks
                    .single(),
            )
            val before = MarkAnchors.place(paragraphs, listOf(mark)).single().span
            assertNotNull(before)
            assertEquals(4, ProsePagination.pageOf(pages, ProseAnchor(before.paragraph, before.start)))

            repeat(3) {
                reader.send(ReaderEvent.StepFontSize(increase = true))
                reader.landed()
            }
            eventually("the size to be stored") {
                graph.preferences.settings
                    .first()
                    .novels.fontSize > 100.0
            }
            val percent =
                graph.preferences.settings
                    .first()
                    .novels.fontSize
            val wide = paginate(paragraphs, percent)
            assertTrue(wide.size > pages.size, "a larger type makes more pages")

            val landing = assertNotNull(reader.await("the landing") { it.novel.landing != null }.novel.landing)
            assertEquals(pagedReport(paragraphs, pages, 4).fraction, landing.fraction)
            val place = ProseDocument(paragraphs).anchorAt(assertNotNull(landing.fraction))
            val kept = ProsePagination.pageOf(wide, place)
            assertEquals(ProsePagination.reflowedPageIndex(pages, 4, wide), kept)
            val after = assertNotNull(MarkAnchors.place(paragraphs, graph.marksOfChapter()).single().span)
            val markPage = ProsePagination.pageOf(wide, ProseAnchor(after.paragraph, after.start))
            assertTrue(showsPlace(wide, markPage, ProseAnchor(after.paragraph, after.start)), "the mark is on a page of the new layout")
            assertEquals(kept, markPage, "the mark and the reader's place follow the same character")
            assertNotEquals(4, markPage)

            reader.landed()
            val report = pagedReport(paragraphs, wide, markPage)
            reader.send(report)
            reader.await("the new page") { it.progress.page == markPage }
            reader.send(ReaderEvent.Close)
            eventually("the share to be written") {
                graph.base.history
                    .recordsFor(series)
                    .singleOrNull { it.chapterId == "c1" }
                    ?.progressFraction ==
                    report.fraction
            }
            reader.leave()

            val reopened = graph.reader("tale", "c1")
            assertEquals(
                report.fraction,
                reopened
                    .awaitNovel()
                    .novel.landing
                    ?.fraction,
            )
            // The marks go into the text with the first layout, which is the renderer's first report.
            reopened.send(report)
            assertEquals(listOf(mark), reopened.await("the marks of the chapter") { it.novel.marks.isNotEmpty() }.novel.marks)
            assertTrue(
                graph.base.history
                    .recordsFor(series)
                    .single()
                    .isNovel,
            )
        }

    @Test
    fun `a note a bookmark and an edit reach the marks table and leave it again`() =
        readerTest { graph ->
            graph.install(tale)
            graph.paged()
            val reader = graph.reader("tale", "c1")
            val paragraphs = reader.awaitNovel().novel.paragraphs
            val pages = paginate(paragraphs)
            reader.started()
            reader.send(pagedReport(paragraphs, pages, 2))
            reader.await("the page") { it.progress.page == 2 }
            val top = pages[2].first()

            reader.send(ReaderEvent.Selection(top.paragraph, top.startOffset, top.startOffset + 10))
            reader.send(ReaderEvent.AddNote("remember this"))
            eventually("the note") { graph.marksOfChapter().singleOrNull()?.kind == MarkKind.Note }
            val note = graph.marksOfChapter().single()
            assertEquals("remember this", note.note)

            reader.send(ReaderEvent.ToggleBookmark)
            eventually("the bookmark") { graph.marksOfChapter().any { it.kind == MarkKind.Bookmark } }
            reader.send(ReaderEvent.ToggleBookmark)
            eventually("the bookmark to go") { graph.marksOfChapter().none { it.kind == MarkKind.Bookmark } }

            reader.send(ReaderEvent.EditMark(note.id, color = MarkColor.Blue))
            eventually("the colour") { graph.marksOfChapter().single().color == MarkColor.Blue }
            assertEquals(MarkKind.Note, graph.marksOfChapter().single().kind)

            reader.send(ReaderEvent.RemoveMark(note.id))
            eventually("the mark to go") { graph.marksOfChapter().isEmpty() }
            assertTrue(
                graph.marks
                    .observeTitle(series)
                    .first()
                    .isEmpty(),
            )
        }

    @Test
    fun `leaving a novel chapter by Next records it as finished and opens the next`() =
        readerTest { graph ->
            graph.install(tale)
            val reader = graph.reader("tale", "c1")
            reader.awaitNovel()
            reader.started()
            reader.scrolled(fraction = 0.3)
            reader.await("the report") { it.progress.fraction == 0.3 }

            reader.send(ReaderEvent.NextChapter)

            reader.await("the next chapter") { it.chapter?.id == "c2" && it.body is ReaderBody.Novel }
            assertEquals(
                setOf("c1"),
                graph.base.readMarks
                    .observe(series)
                    .first()
                    .readChapterIds,
            )
            assertEquals(
                1.0,
                graph.base.history
                    .recordsFor(series)
                    .single { it.chapterId == "c1" }
                    .progressFraction,
            )
            eventually("the row of the next chapter") {
                graph.base.history
                    .recordsFor(series)
                    .any { it.chapterId == "c2" }
            }
        }

    @Test
    fun `the position of a novel is saved on a timer while reading`() =
        readerTest { graph ->
            graph.install(tale)
            val reader = graph.reader("tale", "c1")
            reader.awaitNovel()
            reader.started()
            eventually("the history row") {
                graph.base.history
                    .recordsFor(series)
                    .isNotEmpty()
            }

            reader.scrolled(fraction = 0.4)
            reader.await("the report") { it.progress.fraction == 0.4 }

            delay(1.seconds)
            assertEquals(
                0.0,
                graph.base.history
                    .recordsFor(series)
                    .single()
                    .progressFraction,
                "the write waits for its delay",
            )
            eventually("the position to be written", timeout = 10.seconds) {
                graph.base.history
                    .recordsFor(series)
                    .single()
                    .progressFraction == 0.4
            }
        }

    @Test
    fun `the look of a new highlight is the one chosen on the Reading screen`() =
        readerTest { graph ->
            graph.install(tale)
            graph.paged()
            val page = graph.settingsPage(ReadingSettingsKind.Novels)
            page.await("the rows") { it.isLoaded }
            page.send(ReadingSettingsEvent.SetChoice("markColor", "blue"))
            page.send(ReadingSettingsEvent.SetChoice("markStyle", "underline"))
            // Both choices, each a write of its own: waiting for the colour alone let the reader open before the style was stored.
            eventually("the look to be stored") {
                val novels =
                    graph.preferences.settings
                        .first()
                        .novels
                novels.markColor == MarkColor.Blue && novels.markStyle == MarkStyle.Underline
            }
            val reader = graph.reader("tale", "c1")
            val paragraphs = reader.awaitNovel().novel.paragraphs
            val pages = paginate(paragraphs)
            reader.started()
            reader.send(pagedReport(paragraphs, pages, 1))
            reader.await("the page") { it.progress.page == 1 }
            val top = pages[1].first()

            reader.send(ReaderEvent.Selection(top.paragraph, top.startOffset, top.startOffset + 8))
            reader.send(ReaderEvent.AddHighlight)

            eventually("the mark") { graph.marksOfChapter().size == 1 }
            val mark = graph.marksOfChapter().single()
            assertEquals(MarkColor.Blue, mark.color)
            assertEquals(MarkStyle.Underline, mark.style)
        }

    @Test
    fun `only the marks of this chapter of this title are in the text and a mark whose text is gone is kept`() =
        readerTest { graph ->
            graph.install(tale)
            val other = SeriesRef(ReaderSource.ID, "other")
            graph.marks.add(series, NovelMarkDraft(chapterId = "c2", quote = "Paragraph 3 of the tale.", paragraph = 3)).ok()
            graph.marks.add(other, NovelMarkDraft(chapterId = "c1", quote = "Paragraph 3 of the tale.", paragraph = 3)).ok()
            val gone =
                graph.marks
                    .add(
                        series,
                        NovelMarkDraft(chapterId = "c1", quote = "A sentence the source took out.", paragraph = 2),
                    ).ok()
            val reader = graph.reader("tale", "c1")
            val paragraphs = reader.awaitNovel().novel.paragraphs

            reader.scrolled(fraction = 0.0)
            val shown = reader.await("the marks of the chapter") { it.novel.marks.isNotEmpty() }.novel.marks

            assertEquals(listOf(gone), shown)
            assertFalse(MarkAnchors.place(paragraphs, shown).single().isLocated, "the text is gone, so nothing is painted")
            assertEquals(listOf(gone), graph.marksOfChapter(), "and the mark is kept")
        }

    @Test
    fun `a position left at a share in the scroll layout comes back as the same share`() =
        readerTest { graph ->
            graph.install(tale)
            val reader = graph.reader("tale", "c1")
            reader.awaitNovel()
            reader.started()

            reader.scrolled(fraction = 0.6)
            reader.send(ReaderEvent.Close)
            eventually("the share to be written", timeout = 10.seconds) {
                graph.base.history
                    .recordsFor(series)
                    .singleOrNull()
                    ?.progressFraction == 0.6
            }
            reader.leave()

            val landing =
                assertNotNull(
                    graph
                        .reader("tale", "c1")
                        .awaitNovel()
                        .novel.landing,
                )
            assertEquals(0.6, landing.fraction)
        }
}
