package moe.boundless.feature.reader.translation

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.translation.NovelDisplay
import moe.boundless.core.model.translation.TranslationSettings
import moe.boundless.data.reader.NovelMarkDraft
import moe.boundless.data.testing.testManga
import moe.boundless.data.translation.ChapterStatus
import moe.boundless.feature.reader.MANGA
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderFixture
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.SERIES
import moe.boundless.feature.reader.runReaderTest
import moe.boundless.feature.reader.session.chapters.novelText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NovelTranslationControllerTest {
    private val story = "Il était une fois un roi.\n\nIl avait trois fils."

    private fun runNovel(block: suspend ReaderFixture.() -> Unit) =
        runReaderTest(
            details = testManga(MANGA, medium = SourceMedium.Novel),
            configure = { pagesHandler = { _, _, _ -> Outcome.Success(novelText(story)) } },
            block = block,
        )

    private fun ReaderFixture.paragraphs(): List<String> = (state.body as ReaderBody.Novel).text.paragraphs

    @Test
    fun `a novel on a device that can translate offers the feature`() =
        runNovel {
            translation = makeTranslation(Engine())
            settle()
            assertTrue(state.translation.available)
            assertFalse(state.translation.novel.on)
            assertEquals(listOf("Il était une fois un roi.", "Il avait trois fils."), paragraphs())
        }

    @Test
    fun `turning translation on swaps the paragraphs for the translation`() =
        runNovel {
            translation = makeTranslation(Engine())
            settle()
            send(ReaderEvent.SetNovelTranslation(true))
            settle()
            assertEquals(listOf("[en]Il était une fois un roi.", "[en]Il avait trois fils."), paragraphs())
            assertEquals(ChapterStatus.Ready, state.translation.novel.status)
            assertTrue(state.translation.novel.ready)
        }

    private fun ReaderFixture.shownMarks() = (state.body as ReaderBody.Novel).text.marks

    private suspend fun ReaderFixture.addMark(quote: String) =
        marks.add(SERIES, NovelMarkDraft((state.body as ReaderBody.Novel).text.chapterId, quote, paragraph = 0))

    @Test
    fun `marks are not drawn on translated text and the original gets the stored ones back`() =
        runNovel {
            translation = makeTranslation(Engine())
            settle()
            addMark("roi")
            settle()
            assertEquals(1, shownMarks().size)
            send(ReaderEvent.SetNovelTranslation(true))
            settle()
            assertTrue(shownMarks().isEmpty())
            // A mark added while the translation is shown must not land on its paragraphs either.
            addMark("fils")
            settle()
            assertTrue(shownMarks().isEmpty())
            send(ReaderEvent.ToggleNovelOriginal)
            settle()
            assertEquals(2, shownMarks().size)
            send(ReaderEvent.ToggleNovelOriginal)
            settle()
            assertTrue(shownMarks().isEmpty())
        }

    @Test
    fun `a mark added on the original shows after translation is turned off`() =
        runNovel {
            translation = makeTranslation(Engine())
            settle()
            send(ReaderEvent.SetNovelTranslation(true))
            settle()
            addMark("roi")
            settle()
            send(ReaderEvent.SetNovelTranslation(false))
            settle()
            assertEquals(1, shownMarks().size)
        }

    @Test
    fun `the original can be peeked at and comes back`() =
        runNovel {
            translation = makeTranslation(Engine())
            settle()
            send(ReaderEvent.SetNovelTranslation(true))
            settle()
            send(ReaderEvent.ToggleNovelOriginal)
            settle()
            assertEquals(listOf("Il était une fois un roi.", "Il avait trois fils."), paragraphs())
            send(ReaderEvent.ToggleNovelOriginal)
            settle()
            assertEquals("[en]Il était une fois un roi.", paragraphs().first())
        }

    @Test
    fun `the original stays on screen when the sheet opens`() =
        runNovel {
            translation = makeTranslation(Engine())
            settle()
            send(ReaderEvent.SetNovelTranslation(true))
            settle()
            send(ReaderEvent.ToggleNovelOriginal)
            settle()
            send(ReaderEvent.OpenNovelTranslation)
            settle()
            assertTrue(state.translation.novel.showsOriginal)
            assertEquals("Il était une fois un roi.", paragraphs().first())
            send(ReaderEvent.ToggleNovelOriginal)
            settle()
            assertEquals("[en]Il était une fois un roi.", paragraphs().first())
        }

    @Test
    fun `a chapter that is being translated is not started over by the sheet or a display change`() =
        runNovel {
            val engine = Engine()
            engine.gate = CompletableDeferred()
            translation = makeTranslation(engine)
            settle()
            send(ReaderEvent.SetNovelTranslation(true))
            settle()
            send(ReaderEvent.OpenNovelTranslation)
            settle()
            send(ReaderEvent.SetNovelDisplay(NovelDisplay.Bilingual))
            settle()
            engine.gate?.complete(Unit)
            settle()
            assertEquals(1, engine.translateCalls)
            assertEquals(
                listOf("Il était une fois un roi.", "[en]Il était une fois un roi.", "Il avait trois fils.", "[en]Il avait trois fils."),
                paragraphs(),
            )
        }

    @Test
    fun `bilingual shows the original above each translated paragraph`() =
        runNovel {
            translation = makeTranslation(Engine())
            settle()
            send(ReaderEvent.SetNovelTranslation(true))
            settle()
            send(ReaderEvent.SetNovelDisplay(NovelDisplay.Bilingual))
            settle()
            assertEquals(
                listOf("Il était une fois un roi.", "[en]Il était une fois un roi.", "Il avait trois fils.", "[en]Il avait trois fils."),
                paragraphs(),
            )
        }

    @Test
    fun `turning translation off puts the original back and closes the sheet`() =
        runNovel {
            translation = makeTranslation(Engine())
            settle()
            send(ReaderEvent.SetNovelTranslation(true))
            settle()
            send(ReaderEvent.OpenNovelTranslation)
            settle()
            assertIs<ReaderSheet.NovelTranslation>(state.sheet)
            send(ReaderEvent.SetNovelTranslation(false))
            settle()
            assertNull(state.sheet)
            assertFalse(state.translation.novel.on)
            assertEquals("Il était une fois un roi.", paragraphs().first())
        }

    @Test
    fun `a title can open translated every time`() =
        runNovel {
            translation = makeTranslation(Engine())
            settle()
            send(ReaderEvent.SetNovelAutoTranslate(true))
            settle()
            assertTrue(state.translation.novel.autoTranslated)
            val saved = translation!!.preferences.current()
            assertTrue(TranslationSettings.novelKey("src", MANGA) in saved.novelAutoTitles)
        }

    @Test
    fun `a missing pack is offered`() =
        runNovel {
            val engine = Engine()
            translation = makeTranslation(engine)
            engine.missing = setOf("fr")
            settle()
            send(ReaderEvent.SetNovelTranslation(true))
            settle()
            assertEquals(ChapterStatus.NeedsPacks, state.translation.novel.status)
            assertIs<TranslationPrompt.Download>(state.translation.prompt)
        }
}
